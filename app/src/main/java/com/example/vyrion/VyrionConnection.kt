package com.example.vyrion

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.example.files.FileReadResult
import com.example.model.FileNode
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Acceso a los hubs remotos desde FileStorageService (lectura, escritura y árbol). */
interface RemoteHubSource {
    suspend fun read(filename: String): Result<FileReadResult>
    suspend fun write(filename: String, content: String): Result<Unit>
    suspend fun tree(): Result<List<FileNode>>
}

enum class VyrionStatus { DISCONNECTED, CONNECTING, CONNECTED, RECONNECTING, ERROR }

data class VyrionState(
    val status: VyrionStatus = VyrionStatus.DISCONNECTED,
    val savedUrl: String = "",
    val hasSavedToken: Boolean = false,
    val autoPush: Boolean = false,
    val hubs: List<HubMeta> = emptyList(),
    /** hub -> nombres de OTROS editores activos ahora mismo. */
    val otherEditors: Map<String, List<String>> = emptyMap(),
    /** Hasta cuándo dura el modo administrador del IDE (0 = inactivo). */
    val elevatedUntil: Long = 0L,
    val message: String? = null
) {
    val isConnected: Boolean get() = status == VyrionStatus.CONNECTED || status == VyrionStatus.RECONNECTING
}

/** El token de admin se guarda cifrado con una clave del Android Keystore (nunca en claro). */
internal object SecretBox {
    private const val ALIAS = "codex_vyrion_token_key"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(
                ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        val out = c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(out, Base64.NO_WRAP)
    }

    fun decrypt(b64: String): String? = runCatching {
        val raw = Base64.decode(b64, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12))
        String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
    }.getOrNull()
}

class VyrionSettingsStore(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("vyrion_conn", Context.MODE_PRIVATE)

    fun url(): String = sp.getString("url", "") ?: ""
    fun autoPush(): Boolean = sp.getBoolean("auto_push", false)
    fun hasToken(): Boolean = sp.contains("token_enc")
    fun setAutoPush(value: Boolean) = sp.edit().putBoolean("auto_push", value).apply()

    /** Identificador estable de este dispositivo para presencia y para ignorar nuestros propios eventos. */
    fun clientId(): String {
        val existing = sp.getString("client_id", null)
        if (existing != null) return existing
        val fresh = "android-" + UUID.randomUUID().toString().take(8)
        sp.edit().putString("client_id", fresh).apply()
        return fresh
    }

    fun save(url: String, token: String?) {
        val e = sp.edit().putString("url", url)
        if (token != null) e.putString("token_enc", SecretBox.encrypt(token)) else e.remove("token_enc")
        e.apply()
    }

    fun forgetToken() = sp.edit().remove("token_enc").apply()
    fun token(): String? = sp.getString("token_enc", null)?.let { SecretBox.decrypt(it) }
}

/**
 * Conexión viva con el backend: sesión, lista de hubs, presencia y eventos en tiempo real.
 * Implementa [RemoteHubSource] para que el editor trate los hubs como archivos de un proyecto.
 */
class VyrionConnection(
    context: Context,
    private val scope: CoroutineScope
) : RemoteHubSource {

    private val store = VyrionSettingsStore(context)
    private val _state = MutableStateFlow(
        VyrionState(savedUrl = store.url(), hasSavedToken = store.hasToken(), autoPush = store.autoPush())
    )
    val state: StateFlow<VyrionState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<HubEvent>(extraBufferCapacity = 64)
    /** Eventos de cambios hechos por OTROS clientes (para refrescar pestañas abiertas). */
    val events: SharedFlow<HubEvent> = _events.asSharedFlow()

    @Volatile private var client: VyrionHubClient? = null
    private var eventsJob: Job? = null
    private var presenceJob: Job? = null
    private val refreshMutex = Mutex()

    /** Versión del servidor sobre la que está basada la copia local de cada hub (control de conflictos). */
    private val baseVersions = ConcurrentHashMap<String, Long>()

    val clientId: String = store.clientId()
    val autoPush: Boolean get() = _state.value.autoPush

    fun setAutoPush(value: Boolean) {
        store.setAutoPush(value)
        _state.update { it.copy(autoPush = value) }
    }

    /** Reconecta con los datos guardados (si los hay). Se llama en segundo plano al abrir la app. */
    suspend fun autoConnectIfSaved() {
        val (url, token) = withContext(Dispatchers.IO) { store.url() to store.token() }
        if (url.isBlank() || token.isNullOrBlank()) return
        connect(url, token, remember = true)
    }

    suspend fun connect(rawUrl: String, token: String, remember: Boolean): Result<Unit> {
        val url = normalizeVyrionUrl(rawUrl).getOrElse { err ->
            _state.update { it.copy(status = VyrionStatus.ERROR, message = err.message) }
            return Result.failure(err)
        }
        val effectiveToken = token.ifBlank { withContext(Dispatchers.IO) { store.token() }.orEmpty() }
        if (effectiveToken.isBlank()) {
            val err = IllegalArgumentException("Escribe el token de CodeX IDE (VYRION_IDE_TOKEN).")
            _state.update { it.copy(status = VyrionStatus.ERROR, message = err.message) }
            return Result.failure(err)
        }
        disconnectInternal()
        _state.update { it.copy(status = VyrionStatus.CONNECTING, message = null) }
        val c = VyrionHubClient(url, effectiveToken.trim(), clientId)
        return try {
            c.login()
            val hubs = c.listHubs()
            client = c
            withContext(Dispatchers.IO) { store.save(url, if (remember) effectiveToken.trim() else null) }
            _state.update {
                it.copy(
                    status = VyrionStatus.CONNECTED, savedUrl = url, hasSavedToken = remember,
                    hubs = hubs, message = null
                )
            }
            startEvents(c)
            Result.success(Unit)
        } catch (e: Exception) {
            client = null
            _state.update { it.copy(status = VyrionStatus.ERROR, message = e.message ?: "No se pudo conectar.") }
            Result.failure(e)
        }
    }

    /**
     * Publica en el backend: crea el hub o actualiza el existente, y devuelve su URL /raw.
     * Nunca sobrescribe hubs protegidos. Que /raw lo sirva o no depende de VYRION_RAW_MODE en el servidor.
     */
    suspend fun publishHub(filename: String, content: String): String {
        val c = client ?: error("No hay conexión con el servidor Vyrion.")
        val existing = c.listHubs().firstOrNull { it.filename == filename }
        if (existing == null) {
            c.createHub(filename, content)
        } else {
            if (existing.isProtected) error("El hub «$filename» está protegido: no se puede sobrescribir desde una publicación.")
            c.saveHub(filename, content, existing.version, force = false)
        }
        val base = state.value.savedUrl.trimEnd('/')
        return base + "/raw/" + java.net.URLEncoder.encode(filename, "UTF-8").replace("+", "%20")
    }

    /** Sesión IDE del cliente conectado, para el puente MCP (ClaudeBridgeController). */
    suspend fun bridgeBearer(): String =
        (client ?: error("No hay conexión con el servidor Vyrion.")).bearer()

    suspend fun bridgeRenewBearer(): String =
        (client ?: error("No hay conexión con el servidor Vyrion.")).renewBearer()

    fun disconnect(forgetToken: Boolean) {
        disconnectInternal()
        if (forgetToken) store.forgetToken()
        _state.update {
            it.copy(
                status = VyrionStatus.DISCONNECTED, hubs = emptyList(), otherEditors = emptyMap(), elevatedUntil = 0L,
                hasSavedToken = if (forgetToken) false else it.hasSavedToken, message = null
            )
        }
    }

    private fun disconnectInternal() {
        eventsJob?.cancel(); eventsJob = null
        presenceJob?.cancel(); presenceJob = null
        client = null
        baseVersions.clear()
    }

    private fun startEvents(c: VyrionHubClient) {
        eventsJob?.cancel()
        eventsJob = scope.launch(Dispatchers.IO) {
            c.events().collect { ev ->
                when (ev) {
                    HubEvent.Connected -> {
                        _state.update { it.copy(status = VyrionStatus.CONNECTED, message = null) }
                        refreshList()
                    }
                    HubEvent.Disconnected ->
                        _state.update { if (it.isConnected) it.copy(status = VyrionStatus.RECONNECTING) else it }
                    is HubEvent.AuthFailed ->
                        _state.update { it.copy(status = VyrionStatus.ERROR, message = ev.message) }
                    is HubEvent.Updated -> {
                        refreshList()
                        if (ev.clientId != clientId) _events.emit(ev)
                    }
                    is HubEvent.ListChanged -> {
                        refreshList()
                        _events.emit(ev)
                    }
                    is HubEvent.Presence -> {
                        val others = ev.editors.mapValues { (_, list) ->
                            list.filter { it.first != clientId }.map { it.second }
                        }.filterValues { it.isNotEmpty() }
                        _state.update { it.copy(otherEditors = others) }
                    }
                }
            }
        }
    }

    suspend fun refreshList() {
        val c = client ?: return
        refreshMutex.withLock {
            runCatching { c.listHubs() }.onSuccess { hubs -> _state.update { it.copy(hubs = hubs) } }
        }
    }

    /** Marca qué hub se está editando para que los demás editores lo vean (latido cada 8 s). */
    fun setActiveHub(filename: String?) {
        presenceJob?.cancel()
        presenceJob = null
        val c = client ?: return
        if (filename == null) return
        presenceJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                c.sendPresence(filename)
                delay(8_000L)
            }
        }
    }

    // ---- RemoteHubSource -------------------------------------------------------------------

    override suspend fun read(filename: String): Result<FileReadResult> = runCatching {
        val c = client ?: error("Vyrion no está conectado. Conéctalo en Ajustes.")
        val hub = c.viewHub(filename)
        baseVersions[filename] = hub.meta.version
        FileReadResult(content = hub.content, isLargeFile = hub.content.length >= 256 * 1024)
    }

    override suspend fun write(filename: String, content: String): Result<Unit> = runCatching {
        val c = client ?: error("Vyrion no está conectado. Conéctalo en Ajustes.")
        val newVersion = c.saveHub(filename, content, baseVersions[filename], force = false)
        if (newVersion > 0) baseVersions[filename] = newVersion
    }

    // ---- Administración de hubs (publicar / borrar / proteger) ---------------------------------

    private fun requireClient(): VyrionHubClient =
        client ?: error("Vyrion no está conectado. Conéctalo en Ajustes.")

    suspend fun createHub(filename: String, content: String): Result<Unit> = runCatching {
        requireClient().createHub(filename, content)
        refreshList()
    }

    suspend fun deleteHub(filename: String): Result<Unit> = runCatching {
        requireClient().deleteHub(filename)
        baseVersions.remove(filename)
        refreshList()
    }

    suspend fun setProtected(filename: String, protect: Boolean): Result<Unit> = runCatching {
        requireClient().setProtected(filename, protect)
        refreshList()
    }

    suspend fun elevate(adminIdeToken: String): Result<Unit> = runCatching {
        val c = requireClient()
        c.elevate(adminIdeToken.trim())
        _state.update { it.copy(elevatedUntil = c.elevatedUntil) }
    }

    fun leaveElevation() {
        client?.dropElevation()
        _state.update { it.copy(elevatedUntil = 0L) }
    }

    /** Sobrescribe lo que haya en el servidor (tras confirmar un conflicto). */
    suspend fun forceWrite(filename: String, content: String): Result<Unit> = runCatching {
        val c = client ?: error("Vyrion no está conectado. Conéctalo en Ajustes.")
        val newVersion = c.saveHub(filename, content, baseVersions[filename], force = true)
        if (newVersion > 0) baseVersions[filename] = newVersion
    }

    /** Tras aceptar la versión del servidor en un conflicto. */
    fun acceptServerVersion(filename: String, version: Long) {
        if (version > 0) baseVersions[filename] = version
    }

    override suspend fun tree(): Result<List<FileNode>> = runCatching {
        val c = client ?: error("Vyrion no está conectado. Conéctalo en Ajustes.")
        // Normalmente basta la lista en caché (se actualiza sola con los eventos en vivo).
        val hubs = _state.value.hubs.ifEmpty { c.listHubs() }
        hubs.map { h ->
            FileNode(
                name = h.filename,
                pathOrUri = VyrionUri.forHub(h.filename),
                parentPathOrUri = VyrionUri.ROOT,
                isDirectory = false,
                isSafUri = false,
                sizeBytes = h.size,
                lastModified = h.lastModified,
                depth = 0
            )
        }
    }
}
