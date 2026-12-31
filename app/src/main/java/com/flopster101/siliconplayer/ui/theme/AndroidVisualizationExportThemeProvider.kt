package com.flopster101.siliconplayer.ui.theme

import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.platform.AppPreferences
import com.flopster101.siliconplayer.ui.visualization.StaticVisualizationExportThemeProvider
import com.flopster101.siliconplayer.ui.visualization.VisualizationExportTheme
import com.flopster101.siliconplayer.ui.visualization.VisualizationExportThemeProvider

class AndroidVisualizationExportThemeProvider(
    private val prefs: AppPreferences
) : VisualizationExportThemeProvider {
    private val fallback by lazy { StaticVisualizationExportThemeProvider(prefs) }

    override fun currentTheme(): VisualizationExportTheme =
        cachedTheme() ?: fallback.currentTheme()

    // Exports run in the :export process; the UI process caches the resolved
    // scheme in prefs for it.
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
