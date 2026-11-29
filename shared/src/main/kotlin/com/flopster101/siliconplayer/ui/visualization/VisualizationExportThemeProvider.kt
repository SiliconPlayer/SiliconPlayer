package com.flopster101.siliconplayer.ui.visualization

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.ThemeMode
import com.flopster101.siliconplayer.platform.AppPreferences
import com.flopster101.siliconplayer.ui.theme.IconDarkColorScheme
import com.flopster101.siliconplayer.ui.theme.IconLightColorScheme

fun interface VisualizationExportThemeProvider {
    fun currentTheme(): VisualizationExportTheme
}

class StaticVisualizationExportThemeProvider(
    private val prefs: AppPreferences
) : VisualizationExportThemeProvider {
    override fun currentTheme(): VisualizationExportTheme {
        val dark = when (ThemeMode.fromStorage(prefs.getString(AppPreferenceKeys.THEME_MODE, null))) {
            ThemeMode.Light -> false
            ThemeMode.Dark, ThemeMode.Auto -> true
        }
        val scheme = if (dark) IconDarkColorScheme else IconLightColorScheme
        return VisualizationExportTheme(
            primaryArgb = scheme.primary.toArgb(),
            tertiaryArgb = scheme.tertiary.toArgb(),
            surfaceArgb = scheme.surface.toArgb(),
            isLight = scheme.surface.luminance() > 0.5f
        )
    }
}
