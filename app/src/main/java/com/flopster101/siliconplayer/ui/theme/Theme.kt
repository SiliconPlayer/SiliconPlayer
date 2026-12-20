package com.flopster101.siliconplayer.ui.theme

import com.flopster101.siliconplayer.platform.corePreferences

import android.app.Activity
import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.flopster101.siliconplayer.AppPreferenceKeys

private const val LEGACY_SYSTEM_BAR_DARK = 0xFF202020.toInt()

@Composable
fun SiliconPlayerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic color is available on Android 12+
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val useDynamicColor = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    var colorRevision by remember { mutableStateOf(0) }

    DisposableEffect(context, lifecycleOwner, useDynamicColor) {
        if (!useDynamicColor) {
            onDispose { }
        } else {
            val wallpaperManager = WallpaperManager.getInstance(context)
            val handler = Handler(Looper.getMainLooper())
            var active = true
            val colorsListener = WallpaperManager.OnColorsChangedListener { _, _ ->
                if (active) colorRevision++
            }
            wallpaperManager.addOnColorsChangedListener(colorsListener, handler)
            val lifecycleObserver = LifecycleEventObserver { _, event ->
                if (active && event == Lifecycle.Event.ON_RESUME) colorRevision++
            }
            lifecycleOwner.lifecycle.addObserver(lifecycleObserver)
            onDispose {
                active = false
                wallpaperManager.removeOnColorsChangedListener(colorsListener)
                lifecycleOwner.lifecycle.removeObserver(lifecycleObserver)
            }
        }
    }

    val colorScheme = remember(colorRevision, useDynamicColor, darkTheme, context) {
        when {
            useDynamicColor -> if (darkTheme) {
                dynamicDarkColorScheme(context)
            } else {
                dynamicLightColorScheme(context)
            }
            darkTheme -> IconDarkColorScheme
            else -> IconLightColorScheme
        }
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(colorScheme) {
            MonetThemeColors.update(colorScheme)
            context.corePreferences(AppPreferenceKeys.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(AppPreferenceKeys.THEME_EXPORT_CACHE_PRIMARY, colorScheme.primary.toArgb())
                .putInt(
                    AppPreferenceKeys.THEME_EXPORT_CACHE_TERTIARY,
                    colorScheme.tertiary.toArgb()
                )
                .putInt(AppPreferenceKeys.THEME_EXPORT_CACHE_SURFACE, colorScheme.surface.toArgb())
                .putInt(
                    AppPreferenceKeys.THEME_EXPORT_CACHE_SURFACE_DIM,
                    colorScheme.surfaceDim.toArgb()
                )
                .putInt(
                    AppPreferenceKeys.THEME_EXPORT_CACHE_SURFACE_BRIGHT,
                    colorScheme.surfaceBright.toArgb()
                )
                .putBoolean(
                    AppPreferenceKeys.THEME_EXPORT_CACHE_IS_LIGHT,
                    colorScheme.surface.luminance() > 0.5f
                )
                .apply()
        }
        SideEffect {
            val window = (view.context as Activity).window
            val supportsDarkStatusIcons = Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
            val supportsDarkNavIcons = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
            val statusBarColor = if (!darkTheme && !supportsDarkStatusIcons) {
                LEGACY_SYSTEM_BAR_DARK
            } else {
                colorScheme.background.toArgb()
            }
            val navigationBarColor = if (!darkTheme && !supportsDarkNavIcons) {
                LEGACY_SYSTEM_BAR_DARK
            } else {
                colorScheme.surface.toArgb()
            }
            window.statusBarColor = statusBarColor
            window.navigationBarColor = navigationBarColor
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme && supportsDarkStatusIcons
                isAppearanceLightNavigationBars = !darkTheme && supportsDarkNavIcons
            }
        }
    }

    SiliconPlayerBaseTheme(
        darkTheme = darkTheme,
        colorScheme = colorScheme,
        typography = ExpressiveTypography
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            com.flopster101.siliconplayer.LocalSectionLabelStyle provides ExpressiveSectionLabelStyle,
            com.flopster101.siliconplayer.LocalSectionHeaderStyle provides ExpressiveSectionHeaderStyle,
            com.flopster101.siliconplayer.ui.dialogs.LocalDialogSectionLabelStyle provides ExpressiveSectionLabelStyle
        ) {
            com.flopster101.siliconplayer.platform.ProvideAndroidPlatformAdapters(content = content)
        }
    }
}
