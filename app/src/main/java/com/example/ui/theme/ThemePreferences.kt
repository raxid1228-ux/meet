package com.example.ui.theme

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode {
    NIGHT,
    DAY
}

class ThemePreferenceManager(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("zerek_ui_prefs", Context.MODE_PRIVATE)

    private val _themeMode = MutableStateFlow(loadInitialMode())
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    private fun loadInitialMode(): ThemeMode {
        val saved = prefs.getString(KEY_THEME_MODE, ThemeMode.NIGHT.name)
        return ThemeMode.entries.firstOrNull { it.name == saved } ?: ThemeMode.NIGHT
    }

    fun toggleTheme() {
        val next = if (_themeMode.value == ThemeMode.NIGHT) ThemeMode.DAY else ThemeMode.NIGHT
        _themeMode.value = next
        prefs.edit().putString(KEY_THEME_MODE, next.name).apply()
    }

    fun setThemeMode(mode: ThemeMode) {
        _themeMode.value = mode
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
    }

    companion object {
        private const val KEY_THEME_MODE = "theme_mode"
    }
}
