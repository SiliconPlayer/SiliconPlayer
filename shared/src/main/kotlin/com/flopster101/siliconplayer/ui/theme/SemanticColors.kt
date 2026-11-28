package com.flopster101.siliconplayer.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

/** A container color and the content color paired with it. */
data class SemanticColor(val container: Color, val content: Color)

object SemanticColors {
    fun source(colors: ColorScheme) = SemanticColor(
        container = colors.surfaceContainerHighest,
        content = colors.onSurface
    )

    fun neutral(colors: ColorScheme) = SemanticColor(
        container = colors.surfaceContainerHighest,
        content = colors.onSurfaceVariant
    )

    fun decoder(colors: ColorScheme) = SemanticColor(
        container = colors.secondaryContainer,
        content = colors.onSecondaryContainer
    )

    fun resampler(colors: ColorScheme) = SemanticColor(
        container = colors.tertiaryContainer,
        content = colors.onTertiaryContainer
    )

    fun spatializer(colors: ColorScheme) = SemanticColor(
        container = colors.primary.copy(alpha = 0.18f),
        content = colors.primary
    )

    fun effects(colors: ColorScheme) = SemanticColor(
        container = colors.surfaceContainerHighest,
        content = colors.primary
    )

    fun output(colors: ColorScheme, active: Boolean = false) = if (active) {
        SemanticColor(container = colors.primary, content = colors.onPrimary)
    } else {
        SemanticColor(container = colors.primaryContainer, content = colors.onPrimaryContainer)
    }
}
