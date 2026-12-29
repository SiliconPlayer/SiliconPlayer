package com.flopster101.siliconplayer.ui.visualization

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp as composeLerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.flopster101.siliconplayer.AppDefaults
import com.flopster101.siliconplayer.AppPreferenceKeys
import com.flopster101.siliconplayer.VisualizationChannelScopeBackgroundMode
import com.flopster101.siliconplayer.VisualizationChannelScopeTextColorMode
import com.flopster101.siliconplayer.VisualizationMode
import com.flopster101.siliconplayer.VisualizationOscColorMode
import com.flopster101.siliconplayer.VisualizationOscTriggerMode
import com.flopster101.siliconplayer.VisualizationVuAnchor
import com.flopster101.siliconplayer.platform.AppPreferences
import com.flopster101.siliconplayer.ui.screens.ChannelScopePrefs
import com.flopster101.siliconplayer.ui.screens.ChannelScopePrefsSupport
import com.flopster101.siliconplayer.ui.screens.StarfieldPrefsSupport
import com.flopster101.siliconplayer.ui.theme.AccentHarmony
import com.flopster101.siliconplayer.ui.visualization.channel.GlChannelScopeTextPalette

/** Theme colors used when an export cannot read the live Compose palette. */
data class VisualizationExportTheme(
    val primaryArgb: Int,
    val tertiaryArgb: Int,
    val surfaceArgb: Int,
    val isLight: Boolean = false,
    val surfaceDimArgb: Int? = null,
    val surfaceBrightArgb: Int? = null,
    val surfaceVariantArgb: Int? = null
)

/**
 * Offline copy of the native visualizer configuration. Uses the same pref
 * keys and color resolution as the live GL frame so export and playback
 * converge on one applier.
 */
data class VisualizationConfigSnapshot(
    override val mode: Int,
    override val showArtworkBackground: Boolean = true,
    override val monochromeBackdrop: Boolean = false,
    override val visualAlpha: Float = 1f,
    override val primaryColorArgb: Int = 0xFFFFFFFF.toInt(),
    override val surfaceColorArgb: Int = 0xFF121212.toInt(),
    override val placeholderIconType: Int = 1,
    override val contrastMode: Int = 0,
    override val contrastScrimColorArgb: Int = 0xFF000000.toInt(),
    override val channelLayout: Int = 0,
    override val textAnchor: Int = 0,
    override val vuAnchor: Int = 0,
    override val vuEnabled: Boolean = true,
    override val textSizeSp: Int = 8,
    override val paddingPx: Float = 6f,
    override val gridColorArgb: Int = 0x66FFFFFF,
    override val gridWidthPx: Float = 1f,
    override val lineColorArgb: Int = 0xFF80D8FF.toInt(),
    override val lineWidthPx: Float = 1.5f,
    override val vuColorArgb: Int = 0xFF76FF03.toInt(),
    override val textPalette: GlChannelScopeTextPalette = GlChannelScopeTextPalette(),
    override val shadowEnabled: Boolean = true,
    override val hideWhenOverflow: Boolean = false,
    override val channelScopeWindowMs: Int = 30,
    override val channelScopeGainPercent: Int = 100,
    override val channelScopeDcRemovalEnabled: Boolean = true,
    override val channelScopeWaveformClippingEnabled: Boolean = true,
    override val channelScopeTriggerMode: Int = 0,
    override val channelScopeTriggerAlgorithm: Int = 0,
    override val channelScopeWaveRenderMode: Int = 1,
    override val channelScopeAntialiasMethod: Int = 0,
    override val oscStereo: Boolean = false,
    override val oscWindowMs: Int = 30,
    override val oscTriggerMode: Int = 0,
    override val oscWaveColorArgb: Int = 0xFF80D8FF.toInt(),
    override val oscLineWidthPx: Float = 2f,
    override val oscGridColorArgb: Int = 0x40FFFFFF,
    override val oscGridWidthPx: Float = 1f,
    override val oscShowCenterLine: Boolean = true,
    override val oscShowGrid: Boolean = true,
    override val barCount: Int = 32,
    override val barSmoothingPercent: Int = 50,
    override val barStartColorArgb: Int = 0xFF80D8FF.toInt(),
    override val barEndColorArgb: Int = 0xFF40C4FF.toInt(),
    override val barCornerRadiusPx: Float = 4f,
    override val barShowFrequencyGuide: Boolean = false,
    override val barGuideColorArgb: Int = 0x40FFFFFF,
    override val vuStereo: Boolean = true,
    override val vuMetersAnchor: Int = 2,
    override val vuSmoothingPercent: Int = 50,
    override val vuFillColorArgb: Int = 0xFF76FF03.toInt(),
    override val vuTrackColorArgb: Int = 0x40FFFFFF,
    override val vuLabelColorArgb: Int = 0xFFCCCCCC.toInt(),
    override val starfieldStarCount: Int = 350,
    override val starfieldSpeed: Float = 0.30f,
    override val starfieldFov: Float = 1.0f,
    override val starfieldNearPlane: Float = 0.06f,
    override val starfieldStarColorArgb: Int = 0xFFFFFFFF.toInt(),
    override val starfieldBaseSizePx: Float = 6.0f,
    override val starfieldSizeGrowth: Float = 1.2f,
    override val starfieldFarDim: Float = 0.6f,
    override val starfieldSoftness: Float = 0.25f,
    override val starfieldBeatGlow: Float = 0.0f,
    override val starfieldGlowSize: Float = 3.0f,
    override val starfieldTrailPersistence: Float = 0.55f,
    override val starfieldStreaks: Boolean = false,
    override val starfieldStreakLength: Float = 1.0f,
    override val starfieldCenterX: Float = 0f,
    override val starfieldCenterY: Float = 0f,
    override val starfieldAutoDrift: Boolean = false,
    override val starfieldBeatFollow: Boolean = false,
    override val starfieldReactSpeed: Float = 0.6f,
    override val starfieldFlash: Float = 0.1f,
    override val starfieldSquarePixels: Boolean = false
) : VisualizationConfigValues {
    companion object {
        fun nativeMode(mode: VisualizationMode): Int = when (mode) {
            VisualizationMode.Bars -> 1
            VisualizationMode.Oscilloscope -> 2
            VisualizationMode.VuMeters -> 3
            VisualizationMode.ChannelScope -> 4
            VisualizationMode.Starfield -> 5
            VisualizationMode.ProjectM -> 100
            VisualizationMode.Off -> error("Cannot render visualization mode Off.")
        }

        fun fromPrefs(
            mode: VisualizationMode,
            prefs: AppPreferences,
            density: Float,
            lineDensity: Float,
            theme: VisualizationExportTheme,
            artworkAccentArgb: Int? = null,
            artworkVisualizationColorArgb: Int? = null,
            channelCount: Int = 2
        ): VisualizationConfigSnapshot {
            val nativeMode = nativeMode(mode)
            val primary = Color(theme.primaryArgb)
            val tertiary = Color(theme.tertiaryArgb)
            val scope = ChannelScopePrefsSupport.from(prefs)
            val common = commonValues(
                mode = mode,
                prefs = prefs,
                scope = scope,
                density = density,
                theme = theme,
                artworkAccentArgb = artworkAccentArgb,
                hasArtwork = artworkVisualizationColorArgb != null,
                channelCount = channelCount
            )
            return when (mode) {
                VisualizationMode.Bars -> fromBarsPrefs(
                    nativeMode, prefs, theme, density, common, artworkVisualizationColorArgb
                )
                VisualizationMode.Oscilloscope -> fromOscilloscopePrefs(
                    nativeMode, prefs, primary, lineDensity, common, artworkVisualizationColorArgb, channelCount
                )
                VisualizationMode.VuMeters -> fromVuPrefs(
                    nativeMode, prefs, primary, tertiary, common, artworkVisualizationColorArgb, channelCount
                )
                VisualizationMode.ChannelScope -> fromChannelScopePrefs(
                    nativeMode, scope, density, lineDensity, primary, common,
                    artworkVisualizationColorArgb
                )
                VisualizationMode.Starfield -> fromStarfieldPrefs(nativeMode, prefs, common)
                VisualizationMode.ProjectM -> copyCommon(nativeMode, common)
                VisualizationMode.Off -> error("Cannot render visualization mode Off.")
            }
        }

        private fun commonValues(
            mode: VisualizationMode,
            prefs: AppPreferences,
            scope: ChannelScopePrefs,
            density: Float,
            theme: VisualizationExportTheme,
            artworkAccentArgb: Int?,
            hasArtwork: Boolean,
            channelCount: Int
        ): VisualizationConfigSnapshot {
            val star = if (mode == VisualizationMode.Starfield) StarfieldPrefsSupport.from(prefs) else null
            val isStereo = channelCount > 1
            val contrastMode = when (mode) {
                VisualizationMode.Bars -> if (prefs.getBoolean(
                    AppPreferenceKeys.VISUALIZATION_BAR_CONTRAST_BACKDROP_ENABLED,
                    AppDefaults.Visualization.Bars.contrastBackdropEnabled
                )) 1 else 0
                VisualizationMode.Oscilloscope -> {
                    if (!prefs.getBoolean(
                        AppPreferenceKeys.VISUALIZATION_OSC_CONTRAST_BACKDROP_ENABLED,
                        AppDefaults.Visualization.Oscilloscope.contrastBackdropEnabled
                    )) 0 else if (isStereo && prefs.getBoolean(
                        AppPreferenceKeys.VISUALIZATION_OSC_STEREO, AppDefaults.Visualization.Oscilloscope.stereo
                    )) 3 else 2
                }
                VisualizationMode.VuMeters -> {
                    if (!prefs.getBoolean(
                        AppPreferenceKeys.VISUALIZATION_VU_CONTRAST_BACKDROP_ENABLED,
                        AppDefaults.Visualization.Vu.contrastBackdropEnabled
                    )) 0 else if (prefs.getString(
                        AppPreferenceKeys.VISUALIZATION_VU_ANCHOR, AppDefaults.Visualization.Vu.anchor.storageValue
                    ) == VisualizationVuAnchor.Top.storageValue) 4 else 5
                }
                VisualizationMode.ChannelScope -> if (scope.contrastBackdropEnabled) 6 else 0
                VisualizationMode.Starfield -> if (star?.contrastBackdropEnabled == true) 7 else 0
                else -> 0
            }
            val showArtwork = when (mode) {
                VisualizationMode.Bars -> prefs.getBoolean(
                    AppPreferenceKeys.VISUALIZATION_BAR_OVERLAY_ARTWORK, AppDefaults.Visualization.Bars.overlayArtwork
                )
                VisualizationMode.ChannelScope -> scope.showArtworkBackground
                VisualizationMode.ProjectM -> false
                else -> true
            }
            val surfaceVariant = theme.surfaceVariantArgb ?: theme.surfaceArgb
            val surface = when {
                mode == VisualizationMode.ChannelScope ->
                    channelScopeSurface(scope, theme, artworkAccentArgb)
                mode == VisualizationMode.Bars ->
                    if (showArtwork) surfaceVariant else Color(theme.surfaceArgb).copy(alpha = 0.82f).toArgb()
                else -> surfaceVariant
            }
            val visUsesArtworkColor = when (mode) {
                VisualizationMode.Bars -> VisualizationOscColorMode.fromStorage(
                    prefs.getString(AppPreferenceKeys.VISUALIZATION_BAR_COLOR_MODE_WITH_ARTWORK, null),
                    AppDefaults.Visualization.Bars.colorModeWithArtwork
                ) == VisualizationOscColorMode.Artwork
                VisualizationMode.Oscilloscope -> VisualizationOscColorMode.fromStorage(
                    prefs.getString(AppPreferenceKeys.VISUALIZATION_OSC_LINE_COLOR_MODE_WITH_ARTWORK, null),
                    AppDefaults.Visualization.Oscilloscope.lineColorModeWithArtwork
                ) == VisualizationOscColorMode.Artwork
                VisualizationMode.VuMeters -> VisualizationOscColorMode.fromStorage(
                    prefs.getString(AppPreferenceKeys.VISUALIZATION_VU_COLOR_MODE_WITH_ARTWORK, null),
                    AppDefaults.Visualization.Vu.colorModeWithArtwork
                ) == VisualizationOscColorMode.Artwork
                VisualizationMode.ChannelScope ->
                    scope.lineColorModeWithArtwork == VisualizationOscColorMode.Artwork
                else -> false
            }
            val scrim = if (hasArtwork && visUsesArtworkColor) {
                0xFF000000.toInt()
            } else if (theme.isLight) {
                0xFFFFFFFF.toInt()
            } else {
                0xFF000000.toInt()
            }
            return VisualizationConfigSnapshot(
                mode = nativeMode(mode),
                primaryColorArgb = theme.primaryArgb,
                surfaceColorArgb = surface,
                contrastMode = contrastMode,
                contrastScrimColorArgb = scrim,
                showArtworkBackground = showArtwork,
                monochromeBackdrop = star?.monochromeBackdrop == true,
                channelScopeAntialiasMethod = scope.antialiasMethod.nativeValue,
                paddingPx = scope.textPaddingDp * density
            )
        }

        private fun copyCommon(mode: Int, common: VisualizationConfigSnapshot) = common.copy(mode = mode)

        private fun channelScopeSurface(
            scope: ChannelScopePrefs,
            theme: VisualizationExportTheme,
            artworkAccentArgb: Int?
        ): Int = when (scope.backgroundMode) {
            VisualizationChannelScopeBackgroundMode.Custom -> scope.customBackgroundColorArgb
            VisualizationChannelScopeBackgroundMode.Black -> Color.Black.toArgb()
            VisualizationChannelScopeBackgroundMode.AutoDarkAccent -> {
                val dim = theme.surfaceDimArgb
                val bright = theme.surfaceBrightArgb
                if (dim == null || bright == null) {
                    theme.surfaceArgb
                } else {
                    val accent = artworkAccentArgb?.let(::Color) ?: Color(theme.primaryArgb)
                    if (theme.isLight) {
                        composeLerp(
                            Color(bright), composeLerp(accent, Color.White, 0.62f), 0.70f
                        ).toArgb()
                    } else {
                        composeLerp(
                            Color(dim), composeLerp(accent, Color.Black, 0.62f), 0.70f
                        ).toArgb()
                    }
                }
            }
        }

        private fun resolveColor(
            mode: VisualizationOscColorMode,
            custom: Color,
            fallback: Color,
            artwork: Color? = null
        ): Int = when (mode) {
            VisualizationOscColorMode.Artwork -> (artwork ?: fallback).toArgb()
            VisualizationOscColorMode.Custom -> custom.toArgb()
            VisualizationOscColorMode.White -> Color.White.copy(alpha = fallback.alpha).toArgb()
            else -> fallback.toArgb()
        }

        private fun colorModePreference(
            prefs: AppPreferences,
            hasArtwork: Boolean,
            noArtworkKey: String,
            noArtworkDefault: VisualizationOscColorMode,
            withArtworkKey: String,
            withArtworkDefault: VisualizationOscColorMode
        ): VisualizationOscColorMode = VisualizationOscColorMode.fromStorage(
            prefs.getString(if (hasArtwork) withArtworkKey else noArtworkKey, null),
            if (hasArtwork) withArtworkDefault else noArtworkDefault
        )

        private fun harmonize(argb: Int, primary: Color): Color =
            AccentHarmony.harmonize(Color(argb), primary)

        private fun fromBarsPrefs(
            nativeMode: Int,
            prefs: AppPreferences,
            theme: VisualizationExportTheme,
            density: Float,
            common: VisualizationConfigSnapshot,
            artworkVisualizationColorArgb: Int?
        ): VisualizationConfigSnapshot {
            val d = AppDefaults.Visualization.Bars
            val primary = Color(theme.primaryArgb)
            val monet = Color(theme.primaryArgb).copy(alpha = 0.85f)
            val custom = harmonize(prefs.getInt(
                AppPreferenceKeys.VISUALIZATION_BAR_CUSTOM_COLOR_ARGB, d.customColorArgb
            ), primary).copy(alpha = monet.alpha)
            val accent = if (prefs.getBoolean(
                AppPreferenceKeys.VISUALIZATION_BAR_USE_THEME_COLOR, d.useThemeColor
            )) {
                monet
            } else {
                Color(theme.tertiaryArgb).copy(alpha = monet.alpha)
            }
            val color = resolveColor(
                colorModePreference(
                    prefs = prefs,
                    hasArtwork = artworkVisualizationColorArgb != null,
                    noArtworkKey = AppPreferenceKeys.VISUALIZATION_BAR_COLOR_MODE_NO_ARTWORK,
                    noArtworkDefault = d.colorModeNoArtwork,
                    withArtworkKey = AppPreferenceKeys.VISUALIZATION_BAR_COLOR_MODE_WITH_ARTWORK,
                    withArtworkDefault = d.colorModeWithArtwork
                ),
                custom,
                accent,
                artworkVisualizationColorArgb?.let { Color(it).copy(alpha = monet.alpha) }
            )
            return common.copy(
                mode = nativeMode,
                barCount = prefs.getInt(AppPreferenceKeys.VISUALIZATION_BAR_COUNT, d.count),
                barSmoothingPercent = prefs.getInt(
                    AppPreferenceKeys.VISUALIZATION_BAR_SMOOTHING_PERCENT, d.smoothingPercent
                ),
                barStartColorArgb = color,
                barEndColorArgb = color,
                barCornerRadiusPx = prefs.getInt(
                    AppPreferenceKeys.VISUALIZATION_BAR_ROUNDNESS_DP, d.roundnessDp
                ).toFloat() * density,
                barShowFrequencyGuide = prefs.getBoolean(
                    AppPreferenceKeys.VISUALIZATION_BAR_FREQUENCY_GRID_ENABLED, d.frequencyGridEnabled
                ),
                barGuideColorArgb = Color(color).copy(alpha = 0.25f).toArgb()
            )
        }

        private fun fromOscilloscopePrefs(
            nativeMode: Int,
            prefs: AppPreferences,
            primary: Color,
            density: Float,
            common: VisualizationConfigSnapshot,
            artworkVisualizationColorArgb: Int?,
            channelCount: Int
        ): VisualizationConfigSnapshot {
            val d = AppDefaults.Visualization.Oscilloscope
            val lineAlpha = 0.92f
            val gridAlpha = 0.34f
            val hasArtwork = artworkVisualizationColorArgb != null
            val artworkColor = artworkVisualizationColorArgb?.let(::Color)
            val line = resolveColor(
                colorModePreference(
                    prefs = prefs,
                    hasArtwork = hasArtwork,
                    noArtworkKey = AppPreferenceKeys.VISUALIZATION_OSC_LINE_COLOR_MODE_NO_ARTWORK,
                    noArtworkDefault = d.lineColorModeNoArtwork,
                    withArtworkKey = AppPreferenceKeys.VISUALIZATION_OSC_LINE_COLOR_MODE_WITH_ARTWORK,
                    withArtworkDefault = d.lineColorModeWithArtwork
                ),
                harmonize(prefs.getInt(
                    AppPreferenceKeys.VISUALIZATION_OSC_CUSTOM_LINE_COLOR_ARGB, d.customLineColorArgb
                ), primary),
                primary.copy(alpha = lineAlpha),
                artworkColor
            )
            val grid = resolveColor(
                colorModePreference(
                    prefs = prefs,
                    hasArtwork = hasArtwork,
                    noArtworkKey = AppPreferenceKeys.VISUALIZATION_OSC_GRID_COLOR_MODE_NO_ARTWORK,
                    noArtworkDefault = d.gridColorModeNoArtwork,
                    withArtworkKey = AppPreferenceKeys.VISUALIZATION_OSC_GRID_COLOR_MODE_WITH_ARTWORK,
                    withArtworkDefault = d.gridColorModeWithArtwork
                ),
                harmonize(prefs.getInt(
                    AppPreferenceKeys.VISUALIZATION_OSC_CUSTOM_GRID_COLOR_ARGB, d.customGridColorArgb
                ), primary),
                primary.copy(alpha = gridAlpha),
                artworkColor?.copy(alpha = gridAlpha)
            )
            return common.copy(
                mode = nativeMode,
                oscStereo = prefs.getBoolean(AppPreferenceKeys.VISUALIZATION_OSC_STEREO, d.stereo) && channelCount > 1,
                oscWindowMs = prefs.getInt(AppPreferenceKeys.VISUALIZATION_OSC_WINDOW_MS, d.windowMs),
                oscTriggerMode = prefs.getString(
                    AppPreferenceKeys.VISUALIZATION_OSC_TRIGGER_MODE, null
                )?.let { VisualizationOscTriggerMode.fromStorage(it).nativeValue }
                    ?: d.triggerMode.nativeValue,
                oscWaveColorArgb = line,
                oscLineWidthPx = (prefs.getInt(
                    AppPreferenceKeys.VISUALIZATION_OSC_LINE_WIDTH_DP, d.lineWidthDp
                ).toFloat() * density).coerceAtLeast(1f),
                oscGridColorArgb = grid,
                oscGridWidthPx = (prefs.getInt(
                    AppPreferenceKeys.VISUALIZATION_OSC_GRID_WIDTH_DP, d.gridWidthDp
                ).toFloat() * density).coerceAtLeast(1f),
                oscShowCenterLine = prefs.getBoolean(
                    AppPreferenceKeys.VISUALIZATION_OSC_CENTER_LINE_ENABLED, d.centerLineEnabled
                ),
                oscShowGrid = prefs.getBoolean(
                    AppPreferenceKeys.VISUALIZATION_OSC_VERTICAL_GRID_ENABLED, d.verticalGridEnabled
                )
            )
        }

        private fun fromVuPrefs(
            nativeMode: Int,
            prefs: AppPreferences,
            primary: Color,
            tertiary: Color,
            common: VisualizationConfigSnapshot,
            artworkVisualizationColorArgb: Int?,
            channelCount: Int
        ): VisualizationConfigSnapshot {
            val d = AppDefaults.Visualization.Vu
            val accentAlpha = 0.9f
            val fallback = if (prefs.getBoolean(
                AppPreferenceKeys.VISUALIZATION_VU_USE_THEME_COLOR, d.useThemeColor
            )) primary else tertiary
            val fill = resolveColor(
                colorModePreference(
                    prefs = prefs,
                    hasArtwork = artworkVisualizationColorArgb != null,
                    noArtworkKey = AppPreferenceKeys.VISUALIZATION_VU_COLOR_MODE_NO_ARTWORK,
                    noArtworkDefault = d.colorModeNoArtwork,
                    withArtworkKey = AppPreferenceKeys.VISUALIZATION_VU_COLOR_MODE_WITH_ARTWORK,
                    withArtworkDefault = d.colorModeWithArtwork
                ),
                harmonize(prefs.getInt(AppPreferenceKeys.VISUALIZATION_VU_CUSTOM_COLOR_ARGB, d.customColorArgb), primary)
                    .copy(alpha = accentAlpha),
                fallback.copy(alpha = accentAlpha),
                artworkVisualizationColorArgb?.let { Color(it).copy(alpha = accentAlpha) }
            )
            val fillColor = Color(fill)
            val track = lerp(fillColor, if (fillColor.luminance() > 0.56f) Color.Black else Color.White, 0.72f)
                .copy(alpha = 0.62f)
            return common.copy(
                mode = nativeMode,
                vuStereo = channelCount > 1,
                vuMetersAnchor = when (VisualizationVuAnchor.fromStorage(
                    prefs.getString(AppPreferenceKeys.VISUALIZATION_VU_ANCHOR, d.anchor.storageValue)
                )) {
                    VisualizationVuAnchor.Top -> 0
                    VisualizationVuAnchor.Center -> 1
                    VisualizationVuAnchor.Bottom -> 2
                },
                vuSmoothingPercent = prefs.getInt(
                    AppPreferenceKeys.VISUALIZATION_VU_SMOOTHING_PERCENT, d.smoothingPercent
                ),
                vuFillColorArgb = fill,
                vuTrackColorArgb = track.toArgb(),
                vuLabelColorArgb = fill
            )
        }

        private fun fromChannelScopePrefs(
            nativeMode: Int,
            scope: ChannelScopePrefs,
            density: Float,
            lineDensity: Float,
            primary: Color,
            common: VisualizationConfigSnapshot,
            artworkVisualizationColorArgb: Int?
        ): VisualizationConfigSnapshot {
            val monetLine = primary.copy(alpha = 0.92f)
            val monetGrid = primary.copy(alpha = 0.34f)
            val artworkColor = artworkVisualizationColorArgb?.let(::Color)
            val line = resolveColor(
                if (artworkColor != null) scope.lineColorModeWithArtwork else scope.lineColorModeNoArtwork,
                harmonize(scope.customLineColorArgb, primary),
                monetLine,
                artworkColor
            )
            val grid = resolveColor(
                if (artworkColor != null) scope.gridColorModeWithArtwork else scope.gridColorModeNoArtwork,
                harmonize(scope.customGridColorArgb, primary),
                monetGrid,
                artworkColor?.copy(alpha = monetGrid.alpha)
            )
            val text = scopeTextPalette(scope.textColorMode, primary, harmonize(scope.customTextColorArgb, primary))
            val vu = scopeVuColor(scope.textVuColorMode, primary, harmonize(scope.textVuCustomColorArgb, primary))
            return common.copy(
                mode = nativeMode,
                channelLayout = when (scope.layout) {
                    com.flopster101.siliconplayer.VisualizationChannelScopeLayout.BalancedTwoColumn -> 2
                    com.flopster101.siliconplayer.VisualizationChannelScopeLayout.ColumnFirst -> 0
                },
                textAnchor = when (scope.textAnchor) {
                    com.flopster101.siliconplayer.VisualizationChannelScopeTextAnchor.TopLeft -> 0
                    com.flopster101.siliconplayer.VisualizationChannelScopeTextAnchor.TopCenter -> 1
                    com.flopster101.siliconplayer.VisualizationChannelScopeTextAnchor.TopRight -> 2
                    com.flopster101.siliconplayer.VisualizationChannelScopeTextAnchor.BottomLeft -> 3
                    com.flopster101.siliconplayer.VisualizationChannelScopeTextAnchor.BottomCenter -> 4
                    com.flopster101.siliconplayer.VisualizationChannelScopeTextAnchor.BottomRight -> 5
                },
                vuAnchor = if (scope.textVuAnchor == VisualizationVuAnchor.Top) 0 else 1,
                vuEnabled = scope.textVuEnabled,
                textSizeSp = scope.textSizeSp,
                paddingPx = scope.textPaddingDp * density,
                gridColorArgb = grid,
                gridWidthPx = (scope.gridWidthDp * lineDensity).coerceAtLeast(1f),
                lineColorArgb = line,
                lineWidthPx = (scope.lineWidthDp * lineDensity).coerceAtLeast(1f),
                vuColorArgb = vu,
                textPalette = text,
                shadowEnabled = scope.textShadowEnabled,
                hideWhenOverflow = scope.textHideWhenOverflow,
                channelScopeWindowMs = scope.windowMs,
                channelScopeGainPercent = scope.gainPercent,
                channelScopeDcRemovalEnabled = scope.dcRemovalEnabled,
                channelScopeWaveformClippingEnabled = scope.waveformClippingEnabled,
                channelScopeTriggerMode = scope.triggerModeNative,
                channelScopeTriggerAlgorithm = scope.triggerAlgorithmNative,
                channelScopeWaveRenderMode = scope.waveRenderMode.nativeValue,
                channelScopeAntialiasMethod = scope.antialiasMethod.nativeValue
            )
        }

        private fun scopeTextPalette(
            mode: VisualizationChannelScopeTextColorMode,
            monet: Color,
            custom: Color
        ): GlChannelScopeTextPalette {
            val uniform = when (mode) {
                VisualizationChannelScopeTextColorMode.Monet -> monet.copy(alpha = 0.93f)
                VisualizationChannelScopeTextColorMode.White -> Color.White
                VisualizationChannelScopeTextColorMode.Custom -> custom
                VisualizationChannelScopeTextColorMode.OpenMptInspired -> Color.Unspecified
            }
            if (mode != VisualizationChannelScopeTextColorMode.OpenMptInspired) {
                return GlChannelScopeTextPalette(
                    channelArgb = uniform.toArgb(),
                    noteArgb = uniform.toArgb(),
                    volumeArgb = uniform.toArgb(),
                    effectArgb = uniform.toArgb(),
                    instrumentOrSampleArgb = uniform.toArgb(),
                    separatorArgb = uniform.copy(alpha = 0.86f).toArgb()
                )
            }
            return GlChannelScopeTextPalette(
                channelArgb = 0xFFBABDB6.toInt(),
                noteArgb = 0xFF729FCF.toInt(),
                volumeArgb = 0xFF8AE234.toInt(),
                effectArgb = 0xFFFCAF3E.toInt(),
                instrumentOrSampleArgb = 0xFFFFFFFF.toInt(),
                separatorArgb = Color.White.copy(alpha = 0.78f).toArgb()
            )
        }

        private fun scopeVuColor(
            mode: VisualizationChannelScopeTextColorMode,
            monet: Color,
            custom: Color
        ): Int = when (mode) {
            VisualizationChannelScopeTextColorMode.Monet -> monet.copy(alpha = 0.92f).toArgb()
            VisualizationChannelScopeTextColorMode.OpenMptInspired -> 0xFF8AE234.toInt()
            VisualizationChannelScopeTextColorMode.White -> 0xFFFFFFFF.toInt()
            VisualizationChannelScopeTextColorMode.Custom -> custom.toArgb()
        }

        private fun fromStarfieldPrefs(
            nativeMode: Int,
            prefs: AppPreferences,
            common: VisualizationConfigSnapshot
        ): VisualizationConfigSnapshot {
            val star = StarfieldPrefsSupport.from(prefs)
            return common.copy(
                mode = nativeMode,
                starfieldStarCount = star.starCount,
                starfieldSpeed = star.speed,
                starfieldFov = star.fov,
                starfieldNearPlane = star.nearPlane,
                starfieldStarColorArgb = star.starColorArgb,
                starfieldBaseSizePx = star.baseSizePx,
                starfieldSizeGrowth = star.sizeGrowth,
                starfieldFarDim = star.farDim,
                starfieldSoftness = star.softness,
                starfieldBeatGlow = star.beatGlow,
                starfieldGlowSize = star.glowSize,
                starfieldTrailPersistence = star.trailPersistence,
                starfieldStreaks = star.streaks,
                starfieldStreakLength = star.streakLength,
                starfieldCenterX = star.centerX,
                starfieldCenterY = star.centerY,
                starfieldAutoDrift = star.autoDrift,
                starfieldBeatFollow = star.beatFollow,
                starfieldReactSpeed = star.reactSpeed,
                starfieldFlash = star.flash,
                starfieldSquarePixels = star.square
            )
        }

        private fun lerp(a: Color, b: Color, fraction: Float): Color = Color(
            red = a.red + (b.red - a.red) * fraction,
            green = a.green + (b.green - a.green) * fraction,
            blue = a.blue + (b.blue - a.blue) * fraction,
            alpha = a.alpha + (b.alpha - a.alpha) * fraction
        )
    }
}
