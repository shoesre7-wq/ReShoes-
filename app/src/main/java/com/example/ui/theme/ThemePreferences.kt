package com.example.ui.theme

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persistent appearance preference for ReShoes Workshop.
 */
enum class AppThemeMode(
    val storageKey: String,
    val labelId: String,
    val shortLabel: String
) {
    SYSTEM("system", "Ikuti Sistem", "Sistem"),
    LIGHT("light", "Mode Terang", "Terang"),
    DARK("dark", "Mode Gelap", "Gelap");

    companion object {
        fun fromKey(raw: String?): AppThemeMode =
            entries.firstOrNull { it.storageKey == raw } ?: SYSTEM
    }
}

/**
 * Immutable theme controller provided through CompositionLocal so any screen
 * (header strip, login gate, profile settings) can inspect or switch themes immediately.
 */
@Immutable
data class ThemeController(
    val mode: AppThemeMode = AppThemeMode.SYSTEM,
    val isDark: Boolean = false,
    val onSelectMode: (AppThemeMode) -> Unit = {},
    val onToggleQuick: () -> Unit = {}
)

val LocalThemeController = staticCompositionLocalOf { ThemeController() }

/**
 * Local SharedPreferences store for theme persistence across app restarts.
 */
class ThemePreferenceManager(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _themeMode = MutableStateFlow(loadMode())
    val themeMode: StateFlow<AppThemeMode> = _themeMode.asStateFlow()

    private fun loadMode(): AppThemeMode =
        AppThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, AppThemeMode.SYSTEM.storageKey))

    fun setThemeMode(mode: AppThemeMode) {
        if (_themeMode.value != mode) {
            _themeMode.value = mode
        }
        prefs.edit().putString(KEY_THEME_MODE, mode.storageKey).apply()
    }

    fun toggleLightDark(currentlyDark: Boolean) {
        val next = if (currentlyDark) AppThemeMode.LIGHT else AppThemeMode.DARK
        setThemeMode(next)
    }

    companion object {
        private const val PREFS_NAME = "reshoes_theme_prefs"
        private const val KEY_THEME_MODE = "app_theme_mode"
    }
}
