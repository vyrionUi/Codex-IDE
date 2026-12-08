package com.example.discord

/**
 * Preferencias del usuario para Discord Rich Presence (se guardan en IdePreferences).
 */
data class DiscordPresenceSettings(
    val enabled: Boolean = true,
    val showProjectName: Boolean = false,
    val showLanguage: Boolean = true,
    val showFileName: Boolean = false
)

/**
 * Datos MÍNIMOS del editor que pueden llegar a Discord. A propósito no existe ningún campo
 * para rutas completas ni para el contenido del código.
 */
data class EditorSnapshot(
    val projectName: String? = null,
    val fileName: String? = null,
    val languageName: String? = null
) {
    val hasOpenFile: Boolean get() = fileName != null
}

/** Actividad ya filtrada por privacidad, lista para enviar. */
data class PresenceActivity(
    val details: String?,
    val state: String?,
    val startTimestampSec: Long
)

enum class FailureKind {
    NOT_CONFIGURED,        // no hay Application ID
    SDK_UNAVAILABLE,       // el SDK nativo de Discord no está empaquetado en este APK
    DISCORD_NOT_INSTALLED, // la app de Discord no está instalada
    DISCONNECTED,          // Discord no responde / sin sesión
    CONNECTION_ERROR,      // el SDK devolvió un error
    UNKNOWN
}

sealed interface PresenceResult {
    data object Success : PresenceResult
    data class Failure(val kind: FailureKind, val message: String) : PresenceResult
}

sealed interface DiscordPresenceStatus {
    data object Disabled : DiscordPresenceStatus
    data object NotConfigured : DiscordPresenceStatus
    data object SdkUnavailable : DiscordPresenceStatus
    data object Paused : DiscordPresenceStatus            // app en segundo plano
    data object Connecting : DiscordPresenceStatus
    data object Connected : DiscordPresenceStatus
    data object DiscordNotInstalled : DiscordPresenceStatus
    data class Disconnected(val message: String) : DiscordPresenceStatus
    data class Error(val message: String) : DiscordPresenceStatus
}

/**
 * Abstracción del transporte hacia Discord. La implementación real usa el Discord Social SDK
 * nativo; los tests usan un falso. Todas las llamadas se hacen fuera del hilo principal.
 */
interface PresenceBackend {
    /** Prepara el cliente. Puede devolver SDK_UNAVAILABLE si el SDK no está en el APK. */
    suspend fun initialize(applicationId: Long): PresenceResult
    suspend fun publish(activity: PresenceActivity): PresenceResult
    /** Retira la presencia y libera el cliente; hay que volver a llamar a initialize. */
    suspend fun clear()
    fun shutdown()
}
