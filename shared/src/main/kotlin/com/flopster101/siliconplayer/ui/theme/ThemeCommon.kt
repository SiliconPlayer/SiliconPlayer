package com.flopster101.siliconplayer.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val IconDarkColorScheme = darkColorScheme(
    primary = Color(0xFFBAC4FF),
    onPrimary = Color(0xFF11267D),
    primaryContainer = IconBlueDark,
    onPrimaryContainer = IconBlueLight,
    secondary = Color(0xFFE1B8F0),
    onSecondary = Color(0xFF45255A),
    secondaryContainer = IconLavenderDark,
    onSecondaryContainer = IconLavenderLight,
    tertiary = Color(0xFFFFB68B),
    onTertiary = Color(0xFF552009),
    tertiaryContainer = IconPeachDark,
    onTertiaryContainer = IconPeachLight,
    surfaceTint = Color(0xFFBAC4FF),
    background = IconNightDeep,
    onBackground = Color(0xFFE7E2F6),
    surface = IconNightSurface,
    onSurface = Color(0xFFE7E2F6),
    surfaceDim = IconNightDeep,
    surfaceBright = Color(0xFF444A69),
    surfaceContainerLowest = Color(0xFF141726),
    surfaceContainerLow = IconNightSurfaceLow,
    surfaceContainer = Color(0xFF2B3048),
    surfaceContainerHigh = IconNightSurfaceHigh,
    surfaceContainerHighest = IconNightSurfaceHighest,
    surfaceVariant = Color(0xFF484D69),
    onSurfaceVariant = Color(0xFFC8C5DD),
    outline = Color(0xFF9491AC),
    outlineVariant = Color(0xFF454A65)
)

val IconLightColorScheme = lightColorScheme(
    primary = Color(0xFF4A5FBE),
    onPrimary = Color.White,
    primaryContainer = IconBlueLight,
    onPrimaryContainer = Color(0xFF08174A),
    secondary = Color(0xFF745089),
    onSecondary = Color.White,
    secondaryContainer = IconLavenderLight,
    onSecondaryContainer = Color(0xFF2D123D),
    tertiary = Color(0xFF92522E),
    onTertiary = Color.White,
    tertiaryContainer = IconPeachLight,
    onTertiaryContainer = Color(0xFF351000),
    surfaceTint = Color(0xFF4A5FBE),
    background = IconDayBackground,
    onBackground = Color(0xFF20233A),
    surface = IconDaySurface,
    onSurface = Color(0xFF20233A),
    surfaceDim = Color(0xFFB9C4EC),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = IconDaySurfaceLow,
    surfaceContainer = Color(0xFFCFD7FC),
    surfaceContainerHigh = IconDaySurfaceHigh,
    surfaceContainerHighest = IconDaySurfaceHighest,
    surfaceVariant = Color(0xFFC1CCF2),
    onSurfaceVariant = Color(0xFF4A5880),
    outline = Color(0xFF6475A8),
    outlineVariant = Color(0xFFA5B3E2)
)

val SiliconPlayerShapes = Shapes(
    extraSmall = Radius.Card,
    small = Radius.Card,
    medium = Radius.Panel,
    large = Radius.Dialog,
    extraLarge = Radius.Sheet
)

@Composable
fun SiliconPlayerBaseTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    colorScheme: ColorScheme = if (darkTheme) IconDarkColorScheme else IconLightColorScheme,
    typography: Typography = BaseTypography,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        shapes = SiliconPlayerShapes,
        content = content
    )
}

@Composable
fun rememberMorphingCornerShape(
    targetCorner: Dp,
    label: String = "morphingCorner"
): Shape {
    val corner by animateDpAsState(
        targetValue = targetCorner,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = label
    )
    return RoundedCornerShape(corner)
}

data class ConnectedButtonGroupItem<T>(
    val value: T,
    val label: String,
    val icon: ImageVector? = null,
    val enabled: Boolean = true
)

@Composable
fun <T> ConnectedButtonGroup(
    items: List<ConnectedButtonGroupItem<T>>,
    selectedValue: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val pillCorner = 20.dp
    val innerCorner = 8.dp
    val pressedCorner = 6.dp
    val cornerSpec = spring<Dp>(dampingRatio = 0.65f, stiffness = 420f)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items.forEachIndexed { index, item ->
            val isSelected = item.value == selectedValue
            val interactionSource = remember { MutableInteractionSource() }
            val isPressed by interactionSource.collectIsPressedAsState()

            val startCorner by animateDpAsState(
                targetValue = when {
                    index == 0 || isSelected -> pillCorner
                    isPressed -> pressedCorner
                    else -> innerCorner
                },
                animationSpec = cornerSpec,
                label = "connectedBtnStart_$index"
            )
            val endCorner by animateDpAsState(
                targetValue = when {
                    index == items.lastIndex || isSelected -> pillCorner
                    isPressed -> pressedCorner
                    else -> innerCorner
                },
                animationSpec = cornerSpec,
                label = "connectedBtnEnd_$index"
            )
            val containerColor by animateColorAsState(
                targetValue = when {
                    !item.enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                    isSelected -> MaterialTheme.colorScheme.secondaryContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerHigh
                },
                label = "connectedBtnBg_$index"
            )
            val contentColor by animateColorAsState(
                targetValue = when {
                    !item.enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                    isSelected -> MaterialTheme.colorScheme.onSecondaryContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                label = "connectedBtnFg_$index"
            )

            Surface(
                onClick = { onSelect(item.value) },
                enabled = item.enabled,
                interactionSource = interactionSource,
                shape = RoundedCornerShape(
                    topStart = startCorner,
                    bottomStart = startCorner,
                    topEnd = endCorner,
                    bottomEnd = endCorner
                ),
                color = containerColor,
                contentColor = contentColor,
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .semantics {
                        role = Role.RadioButton
                        selected = isSelected
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.icon != null) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

internal fun DrawScope.drawTrackSegment(
    startX: Float,
    endX: Float,
    startRadius: Float,
    endRadius: Float,
    color: Color
) {
    val width = endX - startX
    if (width <= 0f) return
    val maxRadius = width / 2f
    val startCorner = CornerRadius(minOf(startRadius, maxRadius), minOf(startRadius, maxRadius))
    val endCorner = CornerRadius(minOf(endRadius, maxRadius), minOf(endRadius, maxRadius))
    val path = Path().apply {
        addRoundRect(
            RoundRect(
                rect = Rect(Offset(startX, 0f), Size(width, size.height)),
                topLeft = startCorner,
                topRight = endCorner,
                bottomRight = endCorner,
                bottomLeft = startCorner
            )
        )
    }
    drawPath(path, color)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressiveSliderTrack(
    sliderState: SliderState,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    trackHeight: Dp = 12.dp,
    activeColor: Color = MaterialTheme.colorScheme.primary,
    inactiveColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    showStepTicks: Boolean = false
) {
    val resolvedActive = if (enabled) activeColor else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
    val resolvedInactive = if (enabled) inactiveColor else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val activeTickColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.65f)
    val inactiveTickColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(trackHeight)
    ) {
        val span = sliderState.valueRange.endInclusive - sliderState.valueRange.start
        val ratio = if (span > 0f) {
            ((sliderState.value - sliderState.valueRange.start) / span).coerceIn(0f, 1f)
        } else {
            0f
        }
        val outer = size.height / 2f
        val inner = 2.dp.toPx()
        val gap = 6.dp.toPx() + 2.dp.toPx()
        val thumbX = size.width * ratio
        drawTrackSegment(0f, thumbX - gap, outer, inner, resolvedActive)
        drawTrackSegment(thumbX + gap, size.width, inner, outer, resolvedInactive)

        if (showStepTicks && sliderState.steps in 1..20) {
            val tickRadius = 1.5.dp.toPx()
            val tickCount = sliderState.steps + 1
            for (stepIndex in 0..tickCount) {
                val tickX = (stepIndex.toFloat() / tickCount.toFloat()) * size.width
                if (kotlin.math.abs(tickX - thumbX) <= gap + tickRadius) continue
                val clampedX = tickX.coerceIn(outer, size.width - outer)
                drawCircle(
                    color = if (tickX < thumbX) activeTickColor else inactiveTickColor,
                    radius = tickRadius,
                    center = Offset(clampedX, size.height / 2f)
                )
            }
        }
    }
}

@Composable
fun ExpressiveLinearProgressIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    gapSize: Dp = 4.dp,
    showStopIndicator: Boolean = true,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val clamped = progress().coerceIn(0f, 1f)
        val radius = size.height / 2f
        val gapPx = gapSize.toPx()
        val activeEnd = size.width * clamped

        if (clamped > 0f) {
            drawTrackSegment(0f, activeEnd, radius, radius, color)
        }
        val inactiveStart = if (clamped > 0f) activeEnd + gapPx else 0f
        if (inactiveStart < size.width) {
            drawTrackSegment(inactiveStart, size.width, radius, radius, trackColor)
        }
        if (showStopIndicator && clamped < 0.99f && size.width - radius > inactiveStart) {
            drawCircle(
                color = color,
                radius = (size.height * 0.34f).coerceAtLeast(1.dp.toPx()),
                center = Offset(size.width - radius, size.height / 2f)
            )
        }
    }
}

@Composable
fun ExpressiveLinearProgressIndicator(
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    gapSize: Dp = 4.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest
) {
    val transition = rememberInfiniteTransition(label = "expressiveIndeterminate")
    val headFraction by transition.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "expressiveIndeterminateHead"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
    ) {
        val radius = size.height / 2f
        val gapPx = gapSize.toPx()
        val activeWidth = size.width * 0.38f
        val activeStart = (headFraction * size.width).coerceIn(0f, size.width)
        val activeEnd = (headFraction * size.width + activeWidth).coerceIn(0f, size.width)

        if (activeStart > gapPx) {
            drawTrackSegment(0f, activeStart - gapPx, radius, radius, trackColor)
        }
        if (activeEnd > activeStart) {
            drawTrackSegment(activeStart, activeEnd, radius, radius, color)
        }
        if (activeEnd + gapPx < size.width) {
            drawTrackSegment(activeEnd + gapPx, size.width, radius, radius, trackColor)
        }
    }
}
