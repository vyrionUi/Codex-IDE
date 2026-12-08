package com.example.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.IdePreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.io.IOException

private val Context.codexDataStore: DataStore<Preferences> by preferencesDataStore(name = "codex_ide_prefs")

class PreferencesRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val prefsKey = stringPreferencesKey("ide_preferences_json")

    val preferencesFlow: Flow<IdePreferences> = context.codexDataStore.data
        .catch { e ->
            if (e is IOException) emit(androidx.datastore.preferences.core.emptyPreferences())
            else throw e
        }
        .map { prefs ->
            val raw = prefs[prefsKey]
            if (raw.isNullOrBlank()) {
                IdePreferences()
            } else {
                runCatching { json.decodeFromString<IdePreferences>(raw) }
                    .getOrDefault(IdePreferences())
            }
        }
        // El JSON puede incluir borradores grandes: se decodifica fuera del hilo principal.
        .flowOn(Dispatchers.Default)

    suspend fun updatePreferences(transform: (IdePreferences) -> IdePreferences) {
        context.codexDataStore.edit { prefs ->
            val current = prefs[prefsKey]?.let {
                runCatching { json.decodeFromString<IdePreferences>(it) }.getOrNull()
            } ?: IdePreferences()
            val updated = transform(current)
            prefs[prefsKey] = json.encodeToString(IdePreferences.serializer(), updated)
        }
    }
}
