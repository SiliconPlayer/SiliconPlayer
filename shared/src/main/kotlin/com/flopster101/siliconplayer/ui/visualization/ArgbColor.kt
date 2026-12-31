package com.flopster101.siliconplayer.ui.visualization

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

internal class Color(
    val red: Float,
    val green: Float,
    val blue: Float,
    val alpha: Float = 1f
) {
    constructor(argb: Int) : this(
        red = ((argb ushr 16) and 0xFF) / 255f,
        green = ((argb ushr 8) and 0xFF) / 255f,
        blue = (argb and 0xFF) / 255f,
        alpha = ((argb ushr 24) and 0xFF) / 255f
    )

    fun copy(
        alpha: Float = this.alpha,
        red: Float = this.red,
        green: Float = this.green,
        blue: Float = this.blue
    ): Color = Color(red, green, blue, alpha)

    fun toArgb(): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255f).roundToInt()
        val r = (red.coerceIn(0f, 1f) * 255f).roundToInt()
        val g = (green.coerceIn(0f, 1f) * 255f).roundToInt()
        val b = (blue.coerceIn(0f, 1f) * 255f).roundToInt()
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    fun luminance(): Float = 0.2126f * linear(red) + 0.7152f * linear(green) + 0.0722f * linear(blue)

    private fun linear(channel: Float): Float {
        val c = channel.coerceIn(0f, 1f)
        return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    }

    companion object {
        val Black = Color(0f, 0f, 0f, 1f)
        val White = Color(1f, 1f, 1f, 1f)
        val Unspecified = Color(0f, 0f, 0f, 0f)
    }
}

internal fun lerp(a: Color, b: Color, fraction: Float): Color = Color(
    red = a.red + (b.red - a.red) * fraction,
    green = a.green + (b.green - a.green) * fraction,
    blue = a.blue + (b.blue - a.blue) * fraction,
    alpha = a.alpha + (b.alpha - a.alpha) * fraction
)
