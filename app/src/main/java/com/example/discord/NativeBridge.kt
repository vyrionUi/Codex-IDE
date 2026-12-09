package com.example.discord

import android.app.Activity
import android.content.Context

/**
 * Frontera hacia el código nativo (C++) que usa el Discord Social SDK.
 * Se separa en interfaz para poder probar el backend sin cargar librerías nativas.
 */
interface NativeBridge {
    val isAvailable: Boolean
    fun init(applicationId: Long): Boolean
    fun update(details: String?, state: String?, startSec: Long): Boolean
    fun runCallbacks()

    /** Eventos pendientes de los callbacks del SDK: "ok" o "err:<mensaje>". */
    fun drainEvents(): List<String>
    fun clearAndDispose()

    // Inicio de sesión con Discord (OAuth). Valores por defecto para que los falsos de las pruebas
    // existentes sigan compilando sin implementarlos.
    fun login(): Boolean = false
    fun loginWithRefresh(refreshToken: String): Boolean = false
    fun logout() {}

    /** Eventos del login: state:*, refresh:<token>, user:<id> 0x1F <nombre> 0x1F <usuario> 0x1F <avatar>, error:<msg>. */
    fun drainAuthEvents(): List<String> = emptyList()
}

/**
 * Implementación JNI. La librería `codexdiscord` solo existe en el APK si al compilar estaba
 * `app/libs/discord_partner_sdk.aar`; si no, [isAvailable] es false y la app funciona igual.
 */
class DiscordNativeBridge : NativeBridge {

    override val isAvailable: Boolean get() = nativeLoaded

    override fun init(applicationId: Long): Boolean = nativeLoaded && nativeInit(applicationId)

    override fun update(details: String?, state: String?, startSec: Long): Boolean =
        nativeLoaded && nativeUpdate(
            details?.toByteArray(Charsets.UTF_8),
            state?.toByteArray(Charsets.UTF_8),
            startSec
        )

    override fun runCallbacks() {
        if (nativeLoaded) nativeRunCallbacks()
    }

    override fun drainEvents(): List<String> =
        if (nativeLoaded) nativeDrainEvents().toList() else emptyList()

    override fun clearAndDispose() {
        if (nativeLoaded) nativeClearAndDispose()
    }

    override fun login(): Boolean {
        if (!nativeLoaded) return false
        nativeLogin()
        return true
    }

    override fun loginWithRefresh(refreshToken: String): Boolean {
        if (!nativeLoaded) return false
        nativeLoginWithRefresh(refreshToken.toByteArray(Charsets.UTF_8))
        return true
    }

    override fun logout() {
        if (nativeLoaded) nativeLogout()
    }

    override fun drainAuthEvents(): List<String> =
        if (nativeLoaded) nativeDrainAuthEvents().map { String(it, Charsets.UTF_8) } else emptyList()

    private external fun nativeInit(applicationId: Long): Boolean
    private external fun nativeUpdate(details: ByteArray?, state: ByteArray?, startSec: Long): Boolean
    private external fun nativeRunCallbacks()
    private external fun nativeDrainEvents(): Array<String>
    private external fun nativeClearAndDispose()
    private external fun nativeLogin()
    private external fun nativeLoginWithRefresh(refreshToken: ByteArray)
    private external fun nativeLogout()
    private external fun nativeDrainAuthEvents(): Array<ByteArray>

    companion object {
        private val nativeLoaded: Boolean by lazy {
            try {
                System.loadLibrary("codexdiscord")
                true
            } catch (e: UnsatisfiedLinkError) {
                false
            } catch (e: Throwable) {
                false
            }
        }
    }
}

/** Utilidades de Android para el SDK (todas seguras si el SDK no está presente). */
object DiscordSdkBootstrap {

    /**
     * La guía oficial de Android pide llamar a `DiscordSocialSdkInit.setEngineActivity(activity)`
     * en onCreate. La clase vive en el AAR de Discord, que puede no estar presente al compilar,
     * así que se invoca por reflexión y cualquier fallo se ignora.
     */
    fun attachActivity(activity: Activity) {
        runCatching {
            val cls = Class.forName("com.discord.socialsdk.DiscordSocialSdkInit")
            val method = cls.methods.firstOrNull {
                it.name == "setEngineActivity" &&
                    it.parameterTypes.size == 1 &&
                    it.parameterTypes[0].isAssignableFrom(activity.javaClass)
            }
            method?.invoke(null, activity)
        }
    }

    /** Informativo: solo se usa para explicar un fallo, nunca para bloquear el intento. */
    fun isDiscordInstalled(context: Context): Boolean =
        runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(DISCORD_PACKAGE, 0)
            true
        }.getOrDefault(false)

    private const val DISCORD_PACKAGE = "com.discord"
}
