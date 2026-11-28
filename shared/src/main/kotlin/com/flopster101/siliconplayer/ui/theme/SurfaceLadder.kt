package com.flopster101.siliconplayer.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/** Ordered neutral surfaces: dialog < card < badge. */
object SurfaceLadder {
    fun dialog(colors: ColorScheme): Color = colors.surfaceContainer

    fun card(colors: ColorScheme): Color = colors.surfaceContainerHigh

    fun badge(colors: ColorScheme): Color = colors.surfaceContainerHighest
}
