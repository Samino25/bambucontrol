package com.example.bambucontrol.app

import android.content.Context
import com.example.bambucontrol.core.AppSettings
import com.example.bambucontrol.core.SettingsBackupManager
import com.example.bambucontrol.core.SettingsStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Lokálne ukladanie používateľských nastavení do SharedPreferences v JSON formáte.
 */
class SharedPrefsSettingsStore(
    context: Context
) : SettingsStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadInitial())
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    override suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        replaceSettings(transform(_settings.value))
    }

    override suspend fun replaceSettings(newSettings: AppSettings) = withContext(Dispatchers.IO) {
        prefs.edit()
            .putString(KEY_SETTINGS_JSON, SettingsBackupManager.toJsonString(newSettings))
            .apply()
        _settings.value = newSettings
    }

    private fun loadInitial(): AppSettings {
        val raw = prefs.getString(KEY_SETTINGS_JSON, null) ?: return AppSettings()
        return try {
            SettingsBackupManager.fromJsonString(raw)
        } catch (_: Exception) {
            AppSettings()
        }
    }

    companion object {
        private const val PREFS_NAME = "bambucontrol_app_settings"
        private const val KEY_SETTINGS_JSON = "settings_json"
    }
}
