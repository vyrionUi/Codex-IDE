package com.example

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.example.discord.DiscordPresenceSettings
import com.example.discord.discordSettings
import com.example.model.IdePreferences
import com.example.preferences.PreferencesRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DiscordPreferencesTest {

    private fun appContext(): Application = ApplicationProvider.getApplicationContext()

    @Test
    fun `defaults are privacy friendly`() {
        val s = IdePreferences().discordSettings()
        assertEquals(DiscordPresenceSettings(), s)
        assertTrue(s.enabled)
        assertTrue(s.showLanguage)
        assertFalse(s.showProjectName)
        assertFalse(s.showFileName)
    }

    @Test
    fun `old saved preferences without discord fields still load with defaults`() {
        val json = Json { ignoreUnknownKeys = true }
        val legacy = json.decodeFromString<IdePreferences>("""{"themeMode":"DARK","tabWidth":2}""")
        assertEquals(2, legacy.tabWidth)
        assertEquals(DiscordPresenceSettings(), legacy.discordSettings())
    }

    @Test
    fun `discord settings survive serialization`() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val original = IdePreferences(
            discordPresenceEnabled = false,
            discordShowProjectName = true,
            discordShowLanguage = false,
            discordShowFileName = true
        )
        val restored = json.decodeFromString<IdePreferences>(json.encodeToString(original))
        assertEquals(original.discordSettings(), restored.discordSettings())
        assertEquals(DiscordPresenceSettings(false, true, false, true), restored.discordSettings())
    }

    @Test
    fun `each discord toggle is persisted locally by the repository`() = runBlocking {
        val repo = PreferencesRepository(appContext())

        repo.updatePreferences { it.copy(discordPresenceEnabled = false) }
        assertFalse(repo.preferencesFlow.first().discordPresenceEnabled)

        repo.updatePreferences { it.copy(discordShowProjectName = true) }
        repo.updatePreferences { it.copy(discordShowFileName = true) }
        repo.updatePreferences { it.copy(discordShowLanguage = false) }

        val saved = repo.preferencesFlow.first()
        assertEquals(DiscordPresenceSettings(false, true, false, true), saved.discordSettings())

        // Vuelve a los valores por defecto para no contaminar otros tests del mismo proceso.
        repo.updatePreferences {
            it.copy(
                discordPresenceEnabled = true,
                discordShowProjectName = false,
                discordShowLanguage = true,
                discordShowFileName = false
            )
        }
    }
}
