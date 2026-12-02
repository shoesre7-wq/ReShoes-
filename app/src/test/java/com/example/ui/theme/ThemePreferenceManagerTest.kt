package com.example.ui.theme

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ThemePreferenceManagerTest {
    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Before
    fun clearStoredTheme() {
        context.getSharedPreferences("reshoes_theme_prefs", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .commit()
    }

    @Test
    fun selectingThemeUpdatesStateAndPersistsAcrossManagerInstances() {
        val preferences = ThemePreferenceManager(context)

        assertEquals(AppThemeMode.SYSTEM, preferences.themeMode.value)

        preferences.setThemeMode(AppThemeMode.DARK)

        assertEquals(AppThemeMode.DARK, preferences.themeMode.value)
        assertEquals(AppThemeMode.DARK, ThemePreferenceManager(context).themeMode.value)
    }

    @Test
    fun quickToggleSelectsTheOppositeAppearance() {
        val preferences = ThemePreferenceManager(context)

        preferences.toggleLightDark(currentlyDark = false)
        assertEquals(AppThemeMode.DARK, preferences.themeMode.value)

        preferences.toggleLightDark(currentlyDark = true)
        assertEquals(AppThemeMode.LIGHT, preferences.themeMode.value)
    }
}
