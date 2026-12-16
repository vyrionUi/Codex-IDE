package com.example.vyrion

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/** Esquema interno para los hubs remotos: `vyrion://hubs/<archivo.lua>`. */
object VyrionUri {
    const val ROOT = "vyrion://hubs"
    private const val PREFIX = "vyrion://hubs/"

    fun isRemote(pathOrUri: String?): Boolean =
        pathOrUri != null && (pathOrUri == ROOT || pathOrUri.startsWith(PREFIX))

    fun forHub(filename: String): String = PREFIX + filename
    fun hubName(pathOrUri: String): String = pathOrUri.removePrefix(PREFIX)
}

data class HubMeta(
    val filename: String,
    val size: Long,
    val lines: Int,
    val lastModified: Long,
    val version: Long,
    val isProtected: Boolean
)

data class HubContent(val content: String, val meta: HubMeta)

sealed interface HubEvent {
    data object Connected : HubEvent
    data object Disconnected : HubEvent
    data class AuthFailed(val message: String) : HubEvent
    data class Updated(
        val filename: String,
        val version: Long,
        val clientId: String?,
        val updatedBy: String?
    ) : HubEvent
    data class ListChanged(val filename: String?) : HubEvent
    /** archivo -> nombres de otros editores activos en ese hub. */
    data class Presence(val editors: Map<String, List<Pair<String, String>>>) : HubEvent
}

class VyrionAuthException(message: String) : Exception(message)

/** La operación (borrar / proteger) necesita el modo administrador del IDE. */
class VyrionElevationRequiredException(message: String) : Exception(message)

class VyrionConflictException(
    val filename: String,
    val serverVersion: Long,
    val serverContent: String,
    message: String
) : Exception(message)

private val parser = Json { ignoreUnknownKeys = true }

private fun JsonElement?.obj(): JsonObject? = this as? JsonObject
private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
private fun JsonObject.num(key: String): Long? = (this[key] as? JsonPrimitive)?.doubleOrNull?.toLong()
private fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

private fun parseMeta(o: JsonObject?): HubMeta? {
    if (o == null) return null
    val filename = o.str("filename") ?: return null
    return HubMeta(
        filename = filename,
        size = o.num("size") ?: 0L,
        lines = (o.num("lines") ?: 0L).toInt(),
        lastModified = o.num("lastModified") ?: 0L,
        version = o.num("version") ?: 1L,
        isProtected = o.bool("isProtected") ?: false
    )
}

private fun parseObject(text: String): JsonObject? =
    runCatching { parser.parseToJsonElement(text) }.getOrNull().obj()

/**
 * Cliente HTTP del backend Vyrion (sin dependencias nuevas: HttpURLConnection).
 * Autenticación: el token de CodeX IDE (VYRION_IDE_TOKEN del backend, NO el de admin) se cambia en
 * /api/ide/login por una sesión Bearer de vida corta con permisos limitados que se renueva sola.
 */
class VyrionHubClient(
    private val baseUrl: String,
    private val adminToken: String,
    val clientId: String,
    private val clientName: String = "CodeX IDE (Android)"
) {
    @Volatile private var sessionToken: String? = null
    private val loginMutex = Mutex()

    /** Token de elevación (modo administrador del IDE): solo en memoria, nunca se guarda. */
    @Volatile private var elevatedToken: String? = null
    @Volatile var elevatedUntil: Long = 0L
        private set

    val isElevated: Boolean get() = elevatedToken != null && System.currentTimeMillis() < elevatedUntil

    private data class Raw(val code: Int, val body: String, val setCookies: List<String> = emptyList())

    private fun rawRequest(
        method: String,
        path: String,
        body: String?,
        bearer: String?,
        extraHeaders: Map<String, String> = emptyMap()
    ): Raw {
        val conn = URL(baseUrl + path).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 10_000
            conn.readTimeout = 25_000
            conn.setRequestProperty("Accept", "application/json")
            if (bearer != null) conn.setRequestProperty("Authorization", "Bearer $bearer")
            for ((k, v) in extraHeaders) conn.setRequestProperty(k, v)
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            val cookies = conn.headerFields.entries
                .filter { it.key != null && it.key.equals("Set-Cookie", ignoreCase = true) }
                .flatMap { it.value.orEmpty() }
            return Raw(code, text, cookies)
        } finally {
            conn.disconnect()
        }
    }

    suspend fun login() {
        withContext(Dispatchers.IO) { doLogin() }
    }

    private fun doLogin() {
        val payload = buildJsonObject { put("token", adminToken) }.toString()
        val r = rawRequest("POST", "/api/ide/login", payload, null)
        val json = parseObject(r.body)
        val serverMsg = json?.str("error")
        when {
            r.code == 200 && json?.bool("success") == true -> {
                elevatedToken = null // la elevación va ligada a la sesión anterior
                sessionToken = json.str("sessionToken")
                    ?: throw VyrionAuthException(
                        "El servidor aceptó el token pero no devolvió sesión. " +
                            "¿Está desplegada la versión del backend con acceso para CodeX IDE?"
                    )
            }
            r.code == 401 || r.code == 429 || r.code == 503 ->
                throw VyrionAuthException(serverMsg ?: "No autorizado (HTTP ${r.code}).")
            r.code == 404 ->
                throw VyrionAuthException("El backend no tiene /api/ide/login: despliega la versión con acceso para CodeX IDE.")
            else -> throw IOException(serverMsg ?: "Login falló (HTTP ${r.code}).")
        }
    }

    private suspend fun ensureSession() {
        if (sessionToken == null) loginMutex.withLock { if (sessionToken == null) login() }
    }

    /** Bearer de sesión IDE vigente (lo usa el puente MCP). */
    suspend fun bearer(): String {
        ensureSession()
        return sessionToken ?: throw IOException("Sin sesión IDE.")
    }

    /** Fuerza un login nuevo (el puente lo pide tras un 401). */
    suspend fun renewBearer(): String {
        loginMutex.withLock { login() }
        return sessionToken ?: throw IOException("Sin sesión IDE.")
    }

    private suspend fun call(method: String, path: String, body: String? = null, elevated: Boolean = false): Raw {
        if (elevated && !isElevated) throw VyrionElevationRequiredException("Esta operación requiere el modo administrador.")
        ensureSession()
        val used = sessionToken
        fun headers(): Map<String, String> =
            if (elevated) mapOf("X-Vyrion-Elevated" to (elevatedToken ?: "")) else emptyMap()
        var r = withContext(Dispatchers.IO) { rawRequest(method, path, body, used, headers()) }
        if (r.code == 401) {
            loginMutex.withLock { if (sessionToken == used) login() }
            val renewed = sessionToken
            // La elevación está ligada a la sesión anterior: tras renovarla hay que pedirla de nuevo.
            if (elevated) {
                elevatedToken = null
                throw VyrionElevationRequiredException("La sesión se renovó: vuelve a activar el modo administrador.")
            }
            r = withContext(Dispatchers.IO) { rawRequest(method, path, body, renewed, headers()) }
        }
        if (elevated && r.code == 403 && parseObject(r.body)?.str("code") == "elevation_required") {
            elevatedToken = null
            throw VyrionElevationRequiredException("El modo administrador caducó: vuelve a activarlo.")
        }
        return r
    }

    fun dropElevation() {
        elevatedToken = null
        elevatedUntil = 0L
    }

    /** Activa el modo administrador del IDE (VYRION_IDE_ADMIN_TOKEN). Dura unos minutos. */
    suspend fun elevate(adminIdeToken: String) {
        val payload = buildJsonObject { put("token", adminIdeToken) }.toString()
        val r = call("POST", "/api/ide/elevate", payload)
        val json = parseObject(r.body)
        when {
            r.code == 200 && json?.bool("success") == true -> {
                elevatedToken = json.str("elevatedToken") ?: throw IOException("El servidor no devolvió token de elevación.")
                elevatedUntil = json.num("expiresAt") ?: (System.currentTimeMillis() + 5 * 60_000L)
            }
            r.code == 401 || r.code == 429 || r.code == 503 ->
                throw VyrionAuthException(json?.str("error") ?: "No autorizado (HTTP ${r.code}).")
            r.code == 404 || r.code == 403 ->
                throw VyrionAuthException("El backend no admite el modo administrador del IDE: despliega la versión nueva.")
            else -> throw failure(r)
        }
    }

    /** Publica un hub nuevo. Falla si el nombre ya existe o es de solo lectura. */
    suspend fun createHub(filename: String, content: String): HubMeta? {
        val payload = buildJsonObject {
            put("filename", filename)
            put("content", content)
            put("clientId", clientId)
            put("clientName", clientName)
        }.toString()
        val r = call("POST", "/api/hubs/create", payload)
        val json = parseObject(r.body)
        if (r.code != 200 || json?.bool("success") != true) {
            throw IOException(json?.str("message") ?: json?.str("error") ?: "HTTP ${r.code}")
        }
        return parseMeta(json["meta"].obj())
    }

    /** Elimina un hub de forma DEFINITIVA (también en Firestore). Requiere modo administrador. */
    suspend fun deleteHub(filename: String) {
        val r = call("POST", "/api/hubs/delete", buildJsonObject { put("filename", filename) }.toString(), elevated = true)
        val json = parseObject(r.body)
        if (r.code != 200 || json?.bool("success") != true) {
            throw IOException(json?.str("message") ?: json?.str("error") ?: "HTTP ${r.code}")
        }
    }

    /** Activa o quita la protección de un hub. Requiere modo administrador. */
    suspend fun setProtected(filename: String, protect: Boolean) {
        val path = if (protect) "/api/hubs/protect" else "/api/hubs/unprotect"
        val r = call("POST", path, buildJsonObject { put("filename", filename) }.toString(), elevated = true)
        val json = parseObject(r.body)
        if (r.code != 200 || json?.bool("success") != true) {
            throw IOException(json?.str("message") ?: json?.str("error") ?: "HTTP ${r.code}")
        }
    }

    private fun failure(r: Raw): IOException {
        val msg = parseObject(r.body)?.str("error") ?: r.body.take(200)
        return IOException("HTTP ${r.code}: $msg")
    }

    suspend fun listHubs(): List<HubMeta> {
        val r = call("GET", "/api/hubs")
        if (r.code != 200) throw failure(r)
        val arr = parseObject(r.body)?.get("hubs") as? JsonArray ?: return emptyList()
        return arr.mapNotNull { parseMeta(it.obj()) }.sortedBy { it.filename.lowercase() }
    }

    suspend fun viewHub(filename: String): HubContent {
        val enc = URLEncoder.encode(filename, "UTF-8")
        val r = call("GET", "/api/hubs/view?file=$enc")
        if (r.code != 200) throw failure(r)
        val hub = parseObject(r.body)?.get("hub").obj() ?: throw IOException("Respuesta inválida del servidor.")
        val meta = parseMeta(hub["meta"].obj()) ?: throw IOException("Metadatos inválidos.")
        val content = (hub["content"] as? JsonPrimitive)?.contentOrNull ?: ""
        return HubContent(content, meta)
    }

    /** Devuelve la nueva versión. Lanza [VyrionConflictException] si otro editor guardó antes. */
    suspend fun saveHub(filename: String, content: String, baseVersion: Long?, force: Boolean): Long {
        val payload = buildJsonObject {
            put("filename", filename)
            put("content", content)
            if (baseVersion != null) put("baseVersion", baseVersion)
            put("clientId", clientId)
            put("clientName", clientName)
            put("force", force)
        }.toString()
        val r = call("POST", "/api/hubs/save", payload)
        val json = parseObject(r.body)
        if (r.code == 409 && json != null) {
            throw VyrionConflictException(
                filename = filename,
                serverVersion = json.num("currentVersion") ?: 0L,
                serverContent = json.str("currentContent") ?: "",
                message = json.str("message") ?: "El hub cambió en el servidor."
            )
        }
        if (r.code != 200 || json?.bool("success") != true) throw failure(r)
        return json.num("currentVersion") ?: parseMeta(json["meta"].obj())?.version ?: 0L
    }

    suspend fun sendPresence(filename: String) {
        val payload = buildJsonObject {
            put("clientId", clientId)
            put("clientName", clientName)
            put("filename", filename)
        }.toString()
        runCatching { call("POST", "/api/hubs/presence", payload) }
    }

    /** Flujo SSE con reconexión automática (el servidor envía latido cada 10 s). */
    fun events(): Flow<HubEvent> = callbackFlow {
        val current = AtomicReference<HttpURLConnection?>(null)
        val job = launch(Dispatchers.IO) {
            var backoff = 2_000L
            while (isActive) {
                try {
                    ensureSession()
                    val c = URL("$baseUrl/api/hubs/stream").openConnection() as HttpURLConnection
                    current.set(c)
                    c.connectTimeout = 10_000
                    c.readTimeout = 45_000
                    c.setRequestProperty("Accept", "text/event-stream")
                    c.setRequestProperty("Authorization", "Bearer $sessionToken")
                    val code = c.responseCode
                    if (code == 401) {
                        sessionToken = null
                        throw IOException("Sesión expirada")
                    }
                    if (code !in 200..299) throw IOException("SSE HTTP $code")
                    backoff = 2_000L
                    trySend(HubEvent.Connected)
                    c.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                        var line = reader.readLine()
                        while (line != null && isActive) {
                            if (line.startsWith("data:")) parseEvent(line.substring(5).trim())?.let { trySend(it) }
                            line = reader.readLine()
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: VyrionAuthException) {
                    trySend(HubEvent.AuthFailed(e.message ?: "No autorizado"))
                    return@launch
                } catch (_: Exception) {
                    // red caída / timeout: se reintenta abajo
                }
                trySend(HubEvent.Disconnected)
                runCatching { current.get()?.disconnect() }
                delay(backoff)
                backoff = (backoff * 2).coerceAtMost(30_000L)
            }
        }
        awaitClose {
            job.cancel()
            runCatching { current.get()?.disconnect() }
        }
    }

    private fun parseEvent(raw: String): HubEvent? {
        val msg = parseObject(raw) ?: return null
        val data = msg["data"].obj()
        return when (msg.str("type")) {
            "hub_updated" -> data?.let {
                HubEvent.Updated(
                    filename = it.str("filename") ?: return null,
                    version = it.num("version") ?: 0L,
                    clientId = it.str("clientId"),
                    updatedBy = it.str("updatedBy")
                )
            }
            "hub_created", "hub_deleted", "hub_renamed" -> HubEvent.ListChanged(data?.str("filename"))
            "presence_updated" -> {
                // El primer mensaje trae activePerHub en la raíz; los siguientes dentro de "data".
                val per = (data ?: msg)["activePerHub"].obj() ?: return null
                val out = HashMap<String, List<Pair<String, String>>>()
                for ((file, value) in per) {
                    val editors = (value as? JsonArray)?.mapNotNull { e ->
                        val o = e.obj() ?: return@mapNotNull null
                        val id = o.str("clientId") ?: return@mapNotNull null
                        id to (o.str("clientName") ?: "Editor")
                    } ?: emptyList()
                    out[file] = editors
                }
                HubEvent.Presence(out)
            }
            else -> null
        }
    }
}

/** Valida y normaliza la URL. Solo HTTPS: el token de acceso no debe viajar en claro. */
fun normalizeVyrionUrl(raw: String): Result<String> = runCatching {
    var url = raw.trim().trimEnd('/')
    require(url.isNotEmpty()) { "Escribe la URL del backend." }
    if (!url.contains("://")) url = "https://$url"
    require(url.startsWith("https://", ignoreCase = true)) {
        "Solo se permite HTTPS (el token de acceso no debe enviarse sin cifrar)."
    }
    val parsed = URL(url)
    require(!parsed.host.isNullOrBlank()) { "URL no válida." }
    url
}
