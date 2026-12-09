package com.example.discord

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.KeyStore
import java.util.concurrent.Executors
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class DiscordUserProfile(
    val id: String,
    val displayName: String,
    val username: String,
    val avatarUrl: String?
)

sealed interface DiscordAccountState {
    data object SignedOut : DiscordAccountState
    data class SigningIn(val step: String) : DiscordAccountState
    data class SignedIn(val profile: DiscordUserProfile) : DiscordAccountState
    data class Error(val message: String) : DiscordAccountState
}

/** Guarda el refresh token de Discord cifrado con el Android Keystore (nunca en claro). */
class DiscordTokenStore(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("discord_account", Context.MODE_PRIVATE)

    fun has(): Boolean = sp.contains("refresh_enc")

    fun save(token: String) {
        runCatching { sp.edit().putString("refresh_enc", encrypt(token)).apply() }
            .onFailure { Log.w("CodeXDiscord", "No se pudo guardar la sesión de Discord", it) }
    }

    fun load(): String? = sp.getString("refresh_enc", null)?.let { decrypt(it) }

    fun clear() = sp.edit().remove("refresh_enc").apply()

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.ENCRYPT_MODE, key())
        return Base64.encodeToString(c.iv + c.doFinal(plain.toByteArray(Charsets.UTF_8)), Base64.NO_WRAP)
    }

    private fun decrypt(b64: String): String? = runCatching {
        val raw = Base64.decode(b64, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12))
        String(c.doFinal(raw, 12, raw.size - 12), Charsets.UTF_8)
    }.getOrNull()

    private companion object {
        const val ALIAS = "codex_discord_token_key"
    }
}

/**
 * Inicio de sesión con Discord (OAuth2 + PKCE, cliente público) y perfil del usuario.
 * Todas las llamadas al SDK nativo van por un único hilo propio; el SDK solo avanza cuando se
 * llama a runCallbacks, por eso hay un bucle de bombeo mientras haya login en curso o sesión activa.
 */
class DiscordAccountManager(
    context: Context,
    private val scope: CoroutineScope,
    private val bridge: NativeBridge = DiscordNativeBridge(),
    private val tokens: DiscordTokenStore = DiscordTokenStore(context),
    private val applicationId: Long? = DiscordPresenceFactory.configuredApplicationId()
) {
    private val _state = MutableStateFlow<DiscordAccountState>(DiscordAccountState.SignedOut)
    val state: StateFlow<DiscordAccountState> = _state.asStateFlow()

    private val dispatcher = Executors.newSingleThreadExecutor { r ->
        Thread(r, "codex-discord-auth").apply { isDaemon = true }
    }.asCoroutineDispatcher()

    private var pumpJob: Job? = null

    /** Al abrir la app: si hay una sesión guardada, la restaura sin abrir el navegador. */
    fun restore() {
        if (!tokens.has()) return
        // No interrumpir un login en curso ni repetir si ya hay sesión.
        val current = _state.value
        if (current is DiscordAccountState.SigningIn || current is DiscordAccountState.SignedIn) return
        begin("Restaurando sesión…") {
            val saved = tokens.load()
            if (saved == null) {
                tokens.clear()
                false
            } else {
                bridge.loginWithRefresh(saved)
            }
        }
    }

    fun signIn() {
        begin("Abriendo Discord…") { bridge.login() }
    }

    fun signOut() {
        pumpJob?.cancel()
        pumpJob = null
        tokens.clear()
        _state.value = DiscordAccountState.SignedOut
        scope.launch(dispatcher) { runCatching { bridge.logout() } }
    }

    private fun begin(step: String, action: () -> Boolean) {
        _state.value = DiscordAccountState.SigningIn(step)
        pumpJob?.cancel()
        pumpJob = scope.launch(dispatcher) {
            val appId = applicationId
            if (appId == null) {
                _state.value = DiscordAccountState.Error("Falta DISCORD_APPLICATION_ID en esta compilación.")
                return@launch
            }
            // Comprobar el SDK aquí (hilo propio): cargar la librería nativa es lento.
            if (!bridge.isAvailable) {
                _state.value = DiscordAccountState.Error("Esta compilación no incluye el Discord Social SDK.")
                return@launch
            }
            if (!bridge.init(appId)) {
                _state.value = DiscordAccountState.Error("No se pudo iniciar el cliente de Discord.")
                return@launch
            }
            if (!action()) {
                if (_state.value is DiscordAccountState.SigningIn) {
                    _state.value = DiscordAccountState.SignedOut
                }
                return@launch
            }
            val deadline = System.currentTimeMillis() + LOGIN_TIMEOUT_MS
            while (isActive) {
                bridge.runCallbacks()
                for (event in bridge.drainAuthEvents()) handle(event)
                val current = _state.value
                if (current is DiscordAccountState.SignedOut || current is DiscordAccountState.Error) break
                if (current is DiscordAccountState.SigningIn && System.currentTimeMillis() > deadline) {
                    _state.value = DiscordAccountState.Error("Se agotó el tiempo esperando a Discord.")
                    break
                }
                // Con sesión ya iniciada basta con mirar cada medio segundo (menos batería).
                delay(if (current is DiscordAccountState.SignedIn) IDLE_PUMP_INTERVAL_MS else PUMP_INTERVAL_MS)
            }
        }
    }

    private fun handle(event: String) {
        when {
            event == "state:authorizing" -> setStep("Esperando tu autorización en Discord…")
            event == "state:exchanging" -> setStep("Verificando con Discord…")
            event == "state:connecting" -> setStep("Conectando…")
            event == "state:ready" -> Unit // el perfil llega en el evento "user:"
            event.startsWith("refresh:") -> tokens.save(event.removePrefix("refresh:"))
            event.startsWith("user:") -> parseUser(event.removePrefix("user:"))?.let {
                _state.value = DiscordAccountState.SignedIn(it)
            }
            event.startsWith("error:refresh:invalid:") -> {
                tokens.clear()
                _state.value = DiscordAccountState.Error("La sesión de Discord caducó o fue revocada. Inicia sesión de nuevo.")
            }
            event.startsWith("error:refresh:transient:") -> {
                // Se conserva el token: se reintentará al volver a abrir la app.
                _state.value = DiscordAccountState.Error(
                    "No se pudo restaurar la sesión de Discord (" + event.removePrefix("error:refresh:transient:") + "). Se reintentará."
                )
            }
            event.startsWith("error:") -> {
                // Un fallo de red con la sesión ya iniciada no debe cerrarla.
                if (_state.value is DiscordAccountState.SigningIn) {
                    _state.value = DiscordAccountState.Error(event.removePrefix("error:").ifBlank { "Error desconocido" })
                }
            }
        }
    }

    private fun setStep(step: String) {
        if (_state.value is DiscordAccountState.SigningIn) _state.value = DiscordAccountState.SigningIn(step)
    }

    private fun parseUser(payload: String): DiscordUserProfile? {
        val parts = payload.split('\u001f')
        if (parts.size < 4) return null
        return DiscordUserProfile(
            id = parts[0],
            displayName = parts[1].ifBlank { parts[2] },
            username = parts[2],
            avatarUrl = parts[3].ifBlank { null }
        )
    }

    private companion object {
        const val PUMP_INTERVAL_MS = 100L
        const val IDLE_PUMP_INTERVAL_MS = 500L
        const val LOGIN_TIMEOUT_MS = 5 * 60 * 1000L
    }
}
