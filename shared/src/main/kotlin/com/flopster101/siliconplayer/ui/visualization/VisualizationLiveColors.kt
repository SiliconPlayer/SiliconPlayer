package com.flopster101.siliconplayer.ui.visualization

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.flopster101.siliconplayer.VisualizationChannelScopeBackgroundMode
import com.flopster101.siliconplayer.VisualizationChannelScopeTextColorMode
import com.flopster101.siliconplayer.VisualizationOscColorMode
import com.flopster101.siliconplayer.ui.screens.ChannelScopePrefs
import com.flopster101.siliconplayer.ui.visualization.channel.GlChannelScopeTextPalette

/** Live palette the per-mode resolvers below derive natives colors from. */
data class VisualizationLivePalette(
    val primary: Color,
    val tertiary: Color,
    val surface: Color,
    val surfaceDim: Color,
    val surfaceBright: Color,
    val isLight: Boolean,
    val artworkColor: Color? = null,
    val artworkAccent: Color? = null
)

/** Scope solid background: custom/black verbatim, auto tinted accent on dim/bright. */
internal fun resolveChannelScopeBackground(
    scope: ChannelScopePrefs,
    palette: VisualizationLivePalette
): Int {
    val accent = palette.artworkAccent ?: palette.primary.copy(alpha = 1f)
    return when (scope.backgroundMode) {
        VisualizationChannelScopeBackgroundMode.Custom -> scope.customBackgroundColorArgb
        VisualizationChannelScopeBackgroundMode.Black -> Color.Black.toArgb()
        VisualizationChannelScopeBackgroundMode.AutoDarkAccent -> {
            if (palette.isLight) {
                lerp(palette.surfaceBright, lerp(accent, Color.White, 0.62f), 0.70f).copy(alpha = 1f).toArgb()
            } else {
                lerp(palette.surfaceDim, lerp(accent, Color.Black, 0.62f), 0.70f).copy(alpha = 1f).toArgb()
            }
        }
    }
}

internal fun resolveOscColor(
    hasArtwork: Boolean,
    noArtworkMode: VisualizationOscColorMode,
    withArtworkMode: VisualizationOscColorMode,
    artworkColor: Color,
    monetColor: Color,
    customColor: Color
): Color {
    val mode = if (hasArtwork) withArtworkMode else noArtworkMode
    return when (mode) {
        VisualizationOscColorMode.Artwork -> artworkColor
        VisualizationOscColorMode.Monet -> monetColor
        VisualizationOscColorMode.White -> Color.White.copy(alpha = monetColor.alpha)
        VisualizationOscColorMode.Custom -> customColor
    }
}

internal fun resolveChannelScopeTextPalette(
    mode: VisualizationChannelScopeTextColorMode,
    monetColor: Color,
    customColor: Color
): GlChannelScopeTextPalette {
    val uniform = when (mode) {
        VisualizationChannelScopeTextColorMode.Monet -> monetColor.copy(alpha = 0.93f)
        VisualizationChannelScopeTextColorMode.White -> Color.White
        VisualizationChannelScopeTextColorMode.Custom -> customColor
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
    // Inspired by OpenMPT pattern syntax-highlight groups (dark schemes).
    return GlChannelScopeTextPalette(
        channelArgb = Color(0xFFBABDB6).toArgb(),
        noteArgb = Color(0xFF729FCF).toArgb(),
        volumeArgb = Color(0xFF8AE234).toArgb(),
        effectArgb = Color(0xFFFCAF3E).toArgb(),
        instrumentOrSampleArgb = Color.White.toArgb(),
        separatorArgb = Color.White.copy(alpha = 0.78f).toArgb()
    )
}

internal fun resolveChannelScopeVuColor(
    mode: VisualizationChannelScopeTextColorMode,
    monetColor: Color,
    customColor: Color
): Color = when (mode) {
    VisualizationChannelScopeTextColorMode.Monet -> monetColor.copy(alpha = 0.92f)
    VisualizationChannelScopeTextColorMode.OpenMptInspired -> Color(0xFF8AE234)
    VisualizationChannelScopeTextColorMode.White -> Color.White
    VisualizationChannelScopeTextColorMode.Custom -> customColor
}

internal fun deriveVuTrackColor(accent: Color): Color {
    val neutral = if (accent.luminance() > 0.56f) Color.Black else Color.White
    // Tonal track variant: tied to accent with contrast-aware neutral shift.
    return lerp(accent, neutral, 0.72f).copy(alpha = 0.62f)
}

internal fun deriveVuLabelColor(accent: Color): Color = accent
