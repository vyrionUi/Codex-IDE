package com.example.discord

import android.content.Context
import com.example.BuildConfig
import com.example.model.IdePreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors

fun IdePreferences.discordSettings() = DiscordPresenceSettings(
    enabled = discordPresenceEnabled,
    showProjectName = discordShowProjectName,
    showLanguage = discordShowLanguage,
    showFileName = discordShowFileName
)

object DiscordPresenceFactory {

    /** El Application ID es público (no es un secreto); el Client Secret NUNCA va en el APK. */
    fun configuredApplicationId(): Long? =
        BuildConfig.DISCORD_APPLICATION_ID.toLongOrNull()?.takeIf { it > 0 }

    fun create(context: Context, scope: CoroutineScope): DiscordPresenceManager {
        val appContext = context.applicationContext
        // Un solo hilo propio: serializa las llamadas al SDK y nunca toca el hilo principal.
        // El hilo se crea de forma perezosa, solo cuando hay algo que publicar.
        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "codex-discord-presence").apply { isDaemon = true }
        }
        return DiscordPresenceManager(
            scope = scope,
            backend = NativePresenceBackend(DiscordNativeBridge()),
            workDispatcher = executor.asCoroutineDispatcher(),
            applicationId = configuredApplicationId(),
            isDiscordInstalled = { DiscordSdkBootstrap.isDiscordInstalled(appContext) },
            onClosed = { executor.shutdown() }
        )
    }
}
