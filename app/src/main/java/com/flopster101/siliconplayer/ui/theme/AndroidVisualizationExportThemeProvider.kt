package com.flopster101.siliconplayer.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.flopster101.siliconplayer.AppPreferenceKeys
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
            isLight = scheme.surface.luminance() > 0.5f,
            surfaceDimArgb = scheme.surfaceDim.toArgb(),
            surfaceBrightArgb = scheme.surfaceBright.toArgb()
        )
    }

    fun current(): VisualizationExportTheme? = snapshot
}

class AndroidVisualizationExportThemeProvider(
    private val prefs: AppPreferences
) : VisualizationExportThemeProvider {
    private val fallback by lazy { StaticVisualizationExportThemeProvider(prefs) }

    override fun currentTheme(): VisualizationExportTheme =
        MonetThemeColors.current() ?: cachedTheme() ?: fallback.currentTheme()

    // Exports run in the :export process, where the in-process Monet holder is
    // empty; the UI process caches the resolved scheme in prefs for it.
    private fun cachedTheme(): VisualizationExportTheme? {
        if (!prefs.contains(AppPreferenceKeys.THEME_EXPORT_CACHE_PRIMARY)) return null
        return VisualizationExportTheme(
            primaryArgb = prefs.getInt(AppPreferenceKeys.THEME_EXPORT_CACHE_PRIMARY, 0),
            tertiaryArgb = prefs.getInt(AppPreferenceKeys.THEME_EXPORT_CACHE_TERTIARY, 0),
            surfaceArgb = prefs.getInt(AppPreferenceKeys.THEME_EXPORT_CACHE_SURFACE, 0),
            isLight = prefs.getBoolean(AppPreferenceKeys.THEME_EXPORT_CACHE_IS_LIGHT, false),
            surfaceDimArgb = prefs.getInt(AppPreferenceKeys.THEME_EXPORT_CACHE_SURFACE_DIM, 0)
                .takeIf { prefs.contains(AppPreferenceKeys.THEME_EXPORT_CACHE_SURFACE_DIM) },
            surfaceBrightArgb = prefs.getInt(AppPreferenceKeys.THEME_EXPORT_CACHE_SURFACE_BRIGHT, 0)
                .takeIf { prefs.contains(AppPreferenceKeys.THEME_EXPORT_CACHE_SURFACE_BRIGHT) }
        )
    }
}
