package dev.phonecloud.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "phone_cloud_settings")

class SettingsStore(private val context: Context) {
    private val keyBindLan = booleanPreferencesKey("bind_lan")
    private val keySessionMinutes = intPreferencesKey("session_minutes")

    val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            bindLan = prefs[keyBindLan] ?: false,
            sessionMinutes = (prefs[keySessionMinutes] ?: 30).coerceIn(5, 240)
        )
    }

    suspend fun setBindLan(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[keyBindLan] = enabled
        }
    }

    suspend fun setSessionMinutes(minutes: Int) {
        context.settingsDataStore.edit { prefs ->
            prefs[keySessionMinutes] = minutes.coerceIn(5, 240)
        }
    }
}
