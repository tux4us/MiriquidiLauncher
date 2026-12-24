// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.tux4us.miriquidilauncher.voice

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.voiceDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "voice_input",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class VoiceSettingsStore(context: Context) {
    private val store = context.applicationContext.voiceDataStore

    val settings: Flow<VoiceSettings> = store.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { p ->
            VoiceSettings(
                showButton = p[SHOW_BUTTON] ?: true,
                engine = VoiceEngine.entries.firstOrNull { it.name == p[ENGINE] } ?: VoiceEngine.SYSTEM,
            )
        }

    suspend fun save(value: VoiceSettings) {
        store.edit {
            it[SHOW_BUTTON] = value.showButton
            it[ENGINE] = value.engine.name
        }
    }

    private companion object {
        val SHOW_BUTTON = booleanPreferencesKey("show_button")
        val ENGINE = stringPreferencesKey("engine")
    }
}
