package com.flopster101.siliconplayer

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import com.flopster101.siliconplayer.platform.AppPreferences
import com.flopster101.siliconplayer.ui.theme.IconDarkColorScheme
import com.flopster101.siliconplayer.ui.theme.IconLightColorScheme
import com.flopster101.siliconplayer.ui.visualization.StaticVisualizationExportThemeProvider
import com.flopster101.siliconplayer.ui.visualization.VisualizationConfigSnapshot
import com.flopster101.siliconplayer.ui.visualization.VisualizationExportTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VisualizationExportThemeTest {
    private class ThemeTestPrefs : AppPreferences {
        private val values = HashMap<String, Any>()
        private inner class FakeEditor : AppPreferences.Editor {
            override fun putString(key: String, value: String?) = apply {
                if (value == null) values.remove(key) else values[key] = value
            }
            override fun putInt(key: String, value: Int) = apply { values[key] = value }
            override fun putBoolean(key: String, value: Boolean) = apply { values[key] = value }
            override fun putFloat(key: String, value: Float) = apply { values[key] = value }
            override fun putLong(key: String, value: Long) = apply { values[key] = value }
            override fun putStringSet(key: String, value: Set<String>?) = apply {
                if (value == null) values.remove(key) else values[key] = value
            }
            override fun remove(key: String) = apply { values.remove(key) }
            override fun clear() = apply { values.clear() }
            override fun apply() {}
            override fun commit() = true
        }

        override fun getString(key: String, defValue: String?) = values[key] as? String ?: defValue
        override fun getInt(key: String, defValue: Int) = values[key] as? Int ?: defValue
        override fun getBoolean(key: String, defValue: Boolean) = values[key] as? Boolean ?: defValue
        override fun getFloat(key: String, defValue: Float) = values[key] as? Float ?: defValue
        override fun getLong(key: String, defValue: Long) = values[key] as? Long ?: defValue
        override fun getStringSet(key: String, defValues: Set<String>?) = values[key] as? Set<String> ?: defValues
        override fun contains(key: String) = values.containsKey(key)
        override fun allKeys(): Set<String> = values.keys
        override fun edit(): AppPreferences.Editor = FakeEditor()
        override fun addListener(listener: AppPreferences.OnChangeListener) {}
        override fun removeListener(listener: AppPreferences.OnChangeListener) {}
    }

    @Test
    fun testStaticProviderUsesStoredThemeMode() {
        val darkPrefs = ThemeTestPrefs().also {
            it.edit().putString(AppPreferenceKeys.THEME_MODE, ThemeMode.Dark.storageValue).apply()
        }
        val darkTheme = StaticVisualizationExportThemeProvider(darkPrefs).currentTheme()
        assertEquals(IconDarkColorScheme.primary.toArgb(), darkTheme.primaryArgb)
        assertEquals(IconDarkColorScheme.surface.toArgb(), darkTheme.surfaceArgb)
        assertFalse(darkTheme.isLight)

        val lightPrefs = ThemeTestPrefs().also {
            it.edit().putString(AppPreferenceKeys.THEME_MODE, ThemeMode.Light.storageValue).apply()
        }
        val lightTheme = StaticVisualizationExportThemeProvider(lightPrefs).currentTheme()
        assertEquals(IconLightColorScheme.primary.toArgb(), lightTheme.primaryArgb)
        assertEquals(IconLightColorScheme.surface.toArgb(), lightTheme.surfaceArgb)
        assertTrue(lightTheme.isLight)

        val autoPrefs = ThemeTestPrefs().also {
            it.edit().putString(AppPreferenceKeys.THEME_MODE, ThemeMode.Auto.storageValue).apply()
        }
        val autoTheme = StaticVisualizationExportThemeProvider(autoPrefs).currentTheme()
        assertEquals(IconDarkColorScheme.primary.toArgb(), autoTheme.primaryArgb)
        assertFalse(autoTheme.isLight)
    }

    @Test
    fun testSnapshotUsesInjectedTheme() {
        val theme = VisualizationExportTheme(
            primaryArgb = 0xFF112233.toInt(),
            tertiaryArgb = 0xFF445566.toInt(),
            surfaceArgb = 0xFF778899.toInt(),
            isLight = true
        )
        val snapshot = VisualizationConfigSnapshot.fromPrefs(
            mode = VisualizationMode.Oscilloscope,
            prefs = ThemeTestPrefs(),
            density = 1f,
            lineDensity = 1f,
            theme = theme
        )
        assertEquals(theme.primaryArgb, snapshot.primaryColorArgb)
        assertEquals(theme.surfaceArgb, snapshot.surfaceColorArgb)
        assertEquals(Color(theme.primaryArgb).copy(alpha = 0.92f).toArgb(), snapshot.oscWaveColorArgb)
        assertEquals(0xFFFFFFFF.toInt(), snapshot.contrastScrimColorArgb)
    }
}
