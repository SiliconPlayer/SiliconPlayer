package com.flopster101.siliconplayer.ui.visualization

import kotlin.math.cbrt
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

internal fun lerpOklab(from: Color, to: Color, fraction: Float): Color {
    val start = from.toOklab()
    val end = to.toOklab()
    return Oklab(
        lightness = start.lightness + (end.lightness - start.lightness) * fraction,
        a = start.a + (end.a - start.a) * fraction,
        b = start.b + (end.b - start.b) * fraction
    ).toSrgb(from.alpha + (to.alpha - from.alpha) * fraction)
}

private data class Oklab(val lightness: Float, val a: Float, val b: Float) {
    fun toSrgb(alpha: Float): Color {
        val l = cube(lightness + 0.39633778f * a + 0.21580376f * b)
        val m = cube(lightness - 0.10556135f * a - 0.06385417f * b)
        val s = cube(lightness - 0.08948418f * a - 1.29148555f * b)
        return Color(
            red = encodeSrgb(4.07674166f * l - 3.30771159f * m + 0.23096993f * s),
            green = encodeSrgb(-1.268438f * l + 2.6097574f * m - 0.3413194f * s),
            blue = encodeSrgb(-0.00419609f * l - 0.70341861f * m + 1.70761470f * s),
            alpha = alpha
        )
    }
}

private fun Color.toOklab(): Oklab {
    val r = linear(red)
    val g = linear(green)
    val b = linear(blue)
    val l = cbrt(0.41222147f * r + 0.53633254f * g + 0.05144599f * b)
    val m = cbrt(0.21190350f * r + 0.68069955f * g + 0.10739696f * b)
    val s = cbrt(0.08830246f * r + 0.28171884f * g + 0.62997870f * b)
    return Oklab(
        lightness = 0.21045426f * l + 0.79361779f * m - 0.00407205f * s,
        a = 1.97799850f * l - 2.42859221f * m + 0.45059371f * s,
        b = 0.02590404f * l + 0.78277177f * m - 0.80867577f * s
    )
}

private fun cube(value: Float): Float = value * value * value

private fun linear(channel: Float): Float {
    val c = channel.coerceIn(0f, 1f)
    return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
}

private fun encodeSrgb(channel: Float): Float {
    val c = channel.coerceIn(0f, 1f)
    return if (c <= 0.0031308f) 12.92f * c else 1.055f * c.pow(1f / 2.4f) - 0.055f
}
