package com.flopster101.siliconplayer.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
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
