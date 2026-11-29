package com.flopster101.siliconplayer.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.flopster101.siliconplayer.platform.AppPreferences
import com.flopster101.siliconplayer.ui.visualization.StaticVisualizationExportThemeProvider
import com.flopster101.siliconplayer.ui.visualization.VisualizationExportTheme
import com.flopster101.siliconplayer.ui.visualization.VisualizationExportThemeProvider

object MonetThemeColors {
    @Volatile
    private var snapshot: VisualizationExportTheme? = null

    fun update(scheme: ColorScheme) {
        snapshot = VisualizationExportTheme(
            primaryArgb = scheme.primary.toArgb(),
            tertiaryArgb = scheme.tertiary.toArgb(),
            surfaceArgb = scheme.surface.toArgb(),
            isLight = scheme.surface.luminance() > 0.5f
        )
    }

    fun current(): VisualizationExportTheme? = snapshot
}

class AndroidVisualizationExportThemeProvider(
    private val prefs: AppPreferences
) : VisualizationExportThemeProvider {
    private val fallback by lazy { StaticVisualizationExportThemeProvider(prefs) }

    override fun currentTheme(): VisualizationExportTheme =
        MonetThemeColors.current() ?: fallback.currentTheme()
}
