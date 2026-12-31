package com.flopster101.siliconplayer.ui.theme

import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Pulls a custom accent's hue toward the theme primary. */
object AccentHarmony {
    fun harmonize(colorArgb: Int, primaryArgb: Int, strength: Float = 0.35f): Int {
        if (strength <= 0f) return colorArgb
        val source = colorArgb.asHsv()
        val target = primaryArgb.asHsv()
        var delta = target.hue - source.hue
        delta -= floor(delta + 0.5f)
        val hue = ((source.hue + delta * strength) % 1f + 1f) % 1f
        val saturation = (
            source.saturation + (target.saturation - source.saturation) * strength * 0.4f
            ).coerceIn(0f, 1f)
        return argbFromHsv(hue, saturation, source.value, ((colorArgb ushr 24) and 0xFF) / 255f)
    }

    private data class Hsv(val hue: Float, val saturation: Float, val value: Float)

    private fun Int.asHsv(): Hsv {
        val r = ((this ushr 16) and 0xFF) / 255f
        val g = ((this ushr 8) and 0xFF) / 255f
        val b = (this and 0xFF) / 255f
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

    internal fun argbFromHsv(hue: Float, saturation: Float, value: Float, alpha: Float = 1f): Int {
        val safeHue = ((hue % 360f) + 360f) % 360f
        val sat = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * sat
        val hPrime = safeHue / 60f
        val x = c * (1f - kotlin.math.abs((hPrime % 2f) - 1f))
        val m = v - c
        val (r1, g1, b1) = when {
            hPrime < 1f -> Triple(c, x, 0f)
            hPrime < 2f -> Triple(x, c, 0f)
            hPrime < 3f -> Triple(0f, c, x)
            hPrime < 4f -> Triple(0f, x, c)
            hPrime < 5f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}
