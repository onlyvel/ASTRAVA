package dev.astrava.app

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Single source of truth for ASTRAVA colors, gradients, shapes and type. */
internal object Astrava {
    val Midnight = Color(0xFF0B1221)
    val DeepNavy = Color(0xFF0F172A)
    val Panel = Color(0xFF131D30)
    val Raised = Color(0xFF1A263B)
    val Selected = Color(0xFF243249)
    val Line = Color(0xFF26344A)
    val LineBright = Color(0xFF3B4B62)
    val Silver = Color(0xFFC1D3DB)
    val White = Color(0xFFF8F9FF)
    val Muted = Color(0xFF93A3B5)
    val Success = Color(0xFF9BC7B1)
    val Danger = Color(0xFFDCA8B4)

    val Backdrop = Brush.linearGradient(listOf(Midnight, DeepNavy, Midnight))
    val PanelFill = Brush.verticalGradient(listOf(Color(0xFF162136), Color(0xFF121B2D)))
    val Edge = Brush.verticalGradient(listOf(LineBright, Line))
    val SilverFill = Brush.verticalGradient(listOf(White, Silver))

    val CardShape = RoundedCornerShape(16.dp)
    val ItemShape = RoundedCornerShape(12.dp)
    val ControlShape = RoundedCornerShape(10.dp)

    /** Minimum height of anything the user taps. */
    val TouchTarget = 44.dp
    val Gap = 10.dp
}

private val AstravaColorScheme = darkColorScheme(
    primary = Astrava.Silver,
    onPrimary = Astrava.Midnight,
    primaryContainer = Astrava.Selected,
    onPrimaryContainer = Astrava.White,
    secondary = Astrava.Muted,
    onSecondary = Astrava.Midnight,
    secondaryContainer = Astrava.Selected,
    onSecondaryContainer = Astrava.White,
    tertiary = Astrava.Silver,
    onTertiary = Astrava.Midnight,
    background = Astrava.Midnight,
    onBackground = Astrava.White,
    surface = Astrava.Panel,
    onSurface = Astrava.White,
    surfaceVariant = Astrava.Raised,
    onSurfaceVariant = Astrava.Muted,
    surfaceTint = Astrava.Silver,
    surfaceContainerLowest = Astrava.Midnight,
    surfaceContainerLow = Astrava.DeepNavy,
    surfaceContainer = Astrava.Panel,
    surfaceContainerHigh = Astrava.Raised,
    surfaceContainerHighest = Astrava.Selected,
    outline = Astrava.LineBright,
    outlineVariant = Astrava.Line,
    error = Astrava.Danger,
    onError = Astrava.Midnight
)

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, spacing: Double = 0.0) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.sp)

private val AstravaTypography = Typography(
    headlineSmall = style(22, 28, FontWeight.Bold, 0.3),
    titleLarge = style(18, 24, FontWeight.SemiBold),
    titleMedium = style(15, 20, FontWeight.SemiBold),
    titleSmall = style(13, 18, FontWeight.SemiBold),
    bodyLarge = style(14, 20),
    bodyMedium = style(13, 18),
    bodySmall = style(11, 16),
    labelLarge = style(12, 16, FontWeight.SemiBold, 0.4),
    labelMedium = style(11, 14, FontWeight.Medium, 0.3),
    labelSmall = style(10, 14, FontWeight.SemiBold, 1.0)
)

@Composable
internal fun AstravaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AstravaColorScheme,
        typography = AstravaTypography,
        shapes = Shapes(
            extraSmall = Astrava.ControlShape,
            small = Astrava.ControlShape,
            medium = Astrava.ItemShape,
            large = Astrava.CardShape,
            extraLarge = Astrava.CardShape
        ),
        content = content
    )
}
