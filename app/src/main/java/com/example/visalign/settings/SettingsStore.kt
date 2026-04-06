/**
 * SettingsStore.kt — Persistent settings manager backed by SharedPreferences.
 *
 * Exposes a [StateFlow] of [AppSettings] so composables can reactively observe
 * changes, and provides [update] / [reset] helpers for the settings UI.
 */
package com.example.visalign.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(loadFromPrefs())

    /** Observable stream of the current settings. */
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    // ─────────────────────────────────────────────────────────────────────
    // Public API
    // ─────────────────────────────────────────────────────────────────────

    /**
     * Atomically update settings via a transform block and persist the result.
     *
     * Example:
     * ```
     * store.update { copy(isDarkMode = false) }
     * ```
     */
    fun update(transform: AppSettings.() -> AppSettings) {
        val new = _settings.value.transform()
        _settings.value = new
        saveToPrefs(new)
    }

    /** Reset to factory defaults. */
    fun reset() {
        val defaults = AppSettings()
        _settings.value = defaults
        saveToPrefs(defaults)
    }

    // ─────────────────────────────────────────────────────────────────────
    // Persistence helpers
    // ─────────────────────────────────────────────────────────────────────

    private fun loadFromPrefs(): AppSettings {
        val modelName = prefs.getString(KEY_MODEL, null)
        val model = modelName?.let {
            runCatching { ModelOption.valueOf(it) }.getOrNull()
        } ?: AppSettings().selectedModel

        return AppSettings(
            isDarkMode    = prefs.getBoolean(KEY_DARK_MODE, true),
            samplingCount = prefs.getInt(KEY_SAMPLING, 2048),
            pointRadius   = prefs.getFloat(KEY_RADIUS, 3f),
            selectedModel = model
        )
    }

    private fun saveToPrefs(s: AppSettings) {
        prefs.edit()
            .putBoolean(KEY_DARK_MODE, s.isDarkMode)
            .putInt(KEY_SAMPLING, s.samplingCount)
            .putFloat(KEY_RADIUS, s.pointRadius)
            .putString(KEY_MODEL, s.selectedModel.name)
            .apply()
    }

    companion object {
        private const val PREFS_NAME    = "visalign_settings"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_SAMPLING  = "sampling_count"
        private const val KEY_RADIUS    = "point_radius"
        private const val KEY_MODEL     = "selected_model"
    }
}
