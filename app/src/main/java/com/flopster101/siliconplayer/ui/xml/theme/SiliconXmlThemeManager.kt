package com.flopster101.siliconplayer.ui.xml.theme

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.view.WindowCompat
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.R
import com.flopster101.siliconplayer.ThemeMode
import com.flopster101.siliconplayer.platform.corePreferences
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions
import com.google.android.material.color.MaterialColors

object SiliconXmlThemeManager {

    private const val LEGACY_SYSTEM_BAR_DARK = 0xFF202020.toInt()
    private const val KEY_PRIMARY = "theme_export_cache_primary"
    private const val KEY_SECONDARY = "theme_export_cache_secondary"
    private const val KEY_TERTIARY = "theme_export_cache_tertiary"
    private const val KEY_SURFACE = "theme_export_cache_surface"
    private const val KEY_ON_SURFACE = "theme_export_cache_on_surface"
    private const val KEY_SURFACE_VARIANT = "theme_export_cache_surface_variant"

    fun applyBeforeSuperOnCreate(
        activity: Activity,
        themeMode: ThemeMode,
        useMonet: Boolean,
        amoledDark: Boolean = false
    ) {
        val nightMode = when (themeMode) {
            ThemeMode.Auto -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            ThemeMode.Light -> AppCompatDelegate.MODE_NIGHT_NO
            ThemeMode.Dark -> AppCompatDelegate.MODE_NIGHT_YES
        }
        AppCompatDelegate.setDefaultNightMode(nightMode)

        if (useMonet && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val options = DynamicColorsOptions.Builder()
                .setThemeOverlay(com.google.android.material.R.style.ThemeOverlay_Material3_DynamicColors_DayNight)
                .build()
            DynamicColors.applyToActivityIfAvailable(activity, options)
        }
        if (amoledDark) {
            activity.theme.applyStyle(R.style.ThemeOverlay_SiliconPlayer_Amoled, true)
        }
    }

    @Suppress("DEPRECATION")
    fun applySystemBars(activity: Activity) {
        val uiNight = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val supportsDarkStatusIcons = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
        val supportsDarkNavIcons = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
        val background = MaterialColors.getColor(activity, android.R.attr.colorBackground, 0)
        val surface = MaterialColors.getColor(activity, com.google.android.material.R.attr.colorSurface, background)
        val window = activity.window
        window.statusBarColor = if (!uiNight && !supportsDarkStatusIcons) LEGACY_SYSTEM_BAR_DARK else background
        window.navigationBarColor = if (!uiNight && !supportsDarkNavIcons) LEGACY_SYSTEM_BAR_DARK else surface
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !uiNight && supportsDarkStatusIcons
            isAppearanceLightNavigationBars = !uiNight && supportsDarkNavIcons
        }
    }

    fun persistResolvedPaletteForExport(context: Context) {
        val primary = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, 0)
        val secondary = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSecondary, 0)
        val tertiary = MaterialColors.getColor(context, com.google.android.material.R.attr.colorTertiary, 0)
        val surface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurface, 0)
        val onSurface = MaterialColors.getColor(context, com.google.android.material.R.attr.colorOnSurface, 0)
        val surfaceVariant = MaterialColors.getColor(context, com.google.android.material.R.attr.colorSurfaceVariant, 0)

        context.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_PRIMARY, primary)
            .putInt(KEY_SECONDARY, secondary)
            .putInt(KEY_TERTIARY, tertiary)
            .putInt(KEY_SURFACE, surface)
            .putInt(KEY_ON_SURFACE, onSurface)
            .putInt(KEY_SURFACE_VARIANT, surfaceVariant)
            .apply()
    }
}
