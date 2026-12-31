package com.flopster101.siliconplayer.ui.visualization

import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.ThemeMode
import com.flopster101.siliconplayer.platform.AppPreferences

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
        return if (dark) {
            VisualizationExportTheme(
                primaryArgb = 0xFFBAC4FF.toInt(),
                tertiaryArgb = 0xFFFFB68B.toInt(),
                surfaceArgb = 0xFF22263A.toInt(),
                isLight = false,
                surfaceDimArgb = 0xFF181B2C.toInt(),
                surfaceBrightArgb = 0xFF444A69.toInt()
            )
        } else {
            VisualizationExportTheme(
                primaryArgb = 0xFF4A5FBE.toInt(),
                tertiaryArgb = 0xFF92522E.toInt(),
                surfaceArgb = 0xFFF0F2FF.toInt(),
                isLight = true,
                surfaceDimArgb = 0xFFB9C4EC.toInt(),
                surfaceBrightArgb = 0xFFFFFFFF.toInt()
            )
        }
    }
}
