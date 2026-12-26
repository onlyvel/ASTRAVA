package dev.astrava.app

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Single source of truth for ASTRAVA colors, gradients, shapes and type.
 * Corners are chamfered to echo the angular geometry of the emblem.
 */
internal object Astrava {
    val Midnight = Color(0xFF0B1221)
    val Surface = Color(0xFF0F172A)
    val Elevated = Color(0xFF17243A)
    val Secondary = Color(0xFF1C2B43)
    val Silver = Color(0xFFC1D3DB)
    val White = Color(0xFFF8F9FF)
    val TextSecondary = Color(0xFFAAB8C9)
    val Line = Color(0xFF233249)
    val LineBright = Color(0xFF41546F)
    val Success = Color(0xFF9FC8B4)
    val Danger = Color(0xFFDDA9B5)

    val PanelFill = Brush.verticalGradient(listOf(Color(0xFF152139), Color(0xFF0F172A)))
    val RaisedFill = Brush.verticalGradient(listOf(Secondary, Elevated))
    val Edge = Brush.linearGradient(listOf(LineBright, Line, Line))
    val SilverFill = Brush.verticalGradient(listOf(White, Silver))
    val SilverPressed = Brush.verticalGradient(listOf(Silver, Color(0xFF9FB3BF)))

    val PanelShape = CutCornerShape(topStart = 3.dp, topEnd = 16.dp, bottomEnd = 3.dp, bottomStart = 3.dp)
    val ItemShape = CutCornerShape(topStart = 3.dp, topEnd = 10.dp, bottomEnd = 3.dp, bottomStart = 3.dp)
    val ButtonShape = CutCornerShape(topStart = 9.dp, topEnd = 3.dp, bottomEnd = 9.dp, bottomStart = 3.dp)
    val TileShape = CutCornerShape(7.dp)
    val ChipShape = CutCornerShape(4.dp)

    /** Minimum height and width of anything the user taps. */
    val TouchTarget = 44.dp
    val Gap = 10.dp
}

private val AstravaColorScheme = darkColorScheme(
    primary = Astrava.Silver,
    onPrimary = Astrava.Midnight,
    primaryContainer = Astrava.Secondary,
    onPrimaryContainer = Astrava.White,
    secondary = Astrava.TextSecondary,
    onSecondary = Astrava.Midnight,
    secondaryContainer = Astrava.Secondary,
    onSecondaryContainer = Astrava.White,
    tertiary = Astrava.Silver,
    onTertiary = Astrava.Midnight,
    background = Astrava.Midnight,
    onBackground = Astrava.White,
    surface = Astrava.Surface,
    onSurface = Astrava.White,
    surfaceVariant = Astrava.Elevated,
    onSurfaceVariant = Astrava.TextSecondary,
    surfaceTint = Astrava.Silver,
    surfaceContainerLowest = Astrava.Midnight,
    surfaceContainerLow = Astrava.Surface,
    surfaceContainer = Astrava.Surface,
    surfaceContainerHigh = Astrava.Elevated,
    surfaceContainerHighest = Astrava.Secondary,
    outline = Astrava.LineBright,
    outlineVariant = Astrava.Line,
    error = Astrava.Danger,
    onError = Astrava.Midnight
)

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, spacing: Double = 0.0) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp)

private val AstravaTypography = Typography(
    displaySmall = style(28, 32, FontWeight.Black, 2.0),
    headlineMedium = style(24, 28, FontWeight.Black, 1.5),
    headlineSmall = style(20, 26, FontWeight.Bold, 0.3),
    titleLarge = style(18, 23, FontWeight.Bold, 0.2),
    titleMedium = style(15, 20, FontWeight.SemiBold),
    titleSmall = style(13, 18, FontWeight.SemiBold),
    bodyLarge = style(14, 20),
    bodyMedium = style(13, 18),
    bodySmall = style(11, 15),
    labelLarge = style(12, 16, FontWeight.Bold, 0.8),
    labelMedium = style(11, 14, FontWeight.Medium, 0.2),
    labelSmall = style(10, 13, FontWeight.Bold, 1.4)
)

@Composable
internal fun AstravaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AstravaColorScheme,
        typography = AstravaTypography,
        shapes = Shapes(
            extraSmall = Astrava.ChipShape,
            small = Astrava.TileShape,
            medium = Astrava.ItemShape,
            large = Astrava.PanelShape,
            extraLarge = Astrava.PanelShape
        ),
        // Without a Surface the default content colour is black, which would leave
        // any uncoloured text invisible on these dark panels.
        content = { CompositionLocalProvider(LocalContentColor provides Astrava.White, content = content) }
    )
}
