package com.flopster101.siliconplayer.ui.theme

import androidx.compose.ui.graphics.Color
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/** Pulls a custom accent's hue toward the theme primary. */
object AccentHarmony {
    fun harmonize(color: Color, primary: Color, strength: Float = 0.35f): Color {
        if (color.alpha <= 0f || strength <= 0f) return color
        val source = color.asHsv()
        val target = primary.asHsv()
        var delta = target.hue - source.hue
        delta -= floor(delta + 0.5f)
        val hue = ((source.hue + delta * strength) % 1f + 1f) % 1f
        val saturation = (
            source.saturation + (target.saturation - source.saturation) * strength * 0.4f
            ).coerceIn(0f, 1f)
        return Color.hsv(hue, saturation, source.value, color.alpha)
    }

    private data class Hsv(val hue: Float, val saturation: Float, val value: Float)

    private fun Color.asHsv(): Hsv {
        val r = red
        val g = green
        val b = blue
        val maxChannel = max(max(r, g), b)
        val minChannel = min(min(r, g), b)
        val delta = maxChannel - minChannel
        val hue = when {
            delta <= 0f -> 0f
            maxChannel == r -> ((((g - b) / delta) % 6f) + 6f) % 6f / 6f
            maxChannel == g -> ((b - r) / delta + 2f) / 6f
            else -> ((r - g) / delta + 4f) / 6f
        }
        return Hsv(
            hue = hue,
            saturation = if (maxChannel <= 0f) 0f else delta / maxChannel,
            value = maxChannel
        )
    }
}
