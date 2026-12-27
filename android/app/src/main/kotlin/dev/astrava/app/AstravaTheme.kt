package dev.astrava.app

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Single source of truth for ASTRA colors, gradients, shapes and type.
 * Corners are chamfered and accents slanted to echo the angular geometry of the emblem.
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

    /** Separators inside a surface; surfaces are divided by lines, not by more boxes. */
    val Hairline = Color(0x1FC1D3DB)
    val Rail = Color(0xFF0D1526)

    val SheetFill = Brush.verticalGradient(listOf(Color(0xF5142036), Color(0xF50F172A)))
    val RaisedFill = Brush.verticalGradient(listOf(Secondary, Elevated))
    val Edge = Brush.linearGradient(listOf(LineBright, Line, Line))
    val SilverFill = Brush.verticalGradient(listOf(White, Silver))
    val SilverPressed = Brush.verticalGradient(listOf(Silver, Color(0xFF9FB3BF)))

    val PanelShape = CutCornerShape(topStart = 0.dp, topEnd = 16.dp, bottomEnd = 0.dp, bottomStart = 0.dp)
    val ItemShape = CutCornerShape(topStart = 0.dp, topEnd = 8.dp, bottomEnd = 0.dp, bottomStart = 0.dp)
    val ButtonShape = CutCornerShape(topStart = 10.dp, topEnd = 2.dp, bottomEnd = 10.dp, bottomStart = 2.dp)
    val TileShape = CutCornerShape(topStart = 7.dp, topEnd = 2.dp, bottomEnd = 7.dp, bottomStart = 2.dp)
    val ChipShape = CutCornerShape(3.dp)

    /** Android's minimum height and width for anything the user taps. */
    val TouchTarget = 48.dp
    val Gap = 12.dp

    /**
     * Chakra Petch (SIL Open Font License, see assets/licenses) carries titles and
     * actions; its cut terminals match the emblem. Running text stays in the system font.
     */
    val Display = FontFamily(
        Font(R.font.chakra_petch_semibold, FontWeight.SemiBold),
        Font(R.font.chakra_petch_bold, FontWeight.Bold)
    )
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

private fun display(size: Int, line: Int, weight: FontWeight, spacing: Double = 0.0) =
    style(size, line, weight, spacing).copy(fontFamily = Astrava.Display)

private val AstravaTypography = Typography(
    displayLarge = display(48, 50, FontWeight.Bold, 3.0),
    displaySmall = display(32, 36, FontWeight.Bold, 2.0),
    headlineMedium = display(26, 30, FontWeight.Bold, 0.5),
    headlineSmall = display(20, 25, FontWeight.SemiBold, 0.3),
    titleLarge = display(21, 25, FontWeight.SemiBold, 0.3),
    titleMedium = style(15, 20, FontWeight.SemiBold),
    titleSmall = style(14, 18, FontWeight.SemiBold),
    bodyLarge = style(15, 21),
    bodyMedium = style(13, 19),
    bodySmall = style(12, 16),
    labelLarge = display(14, 18, FontWeight.SemiBold, 0.8),
    labelMedium = style(12, 15, FontWeight.Medium, 0.1),
    labelSmall = display(11, 14, FontWeight.SemiBold, 1.4)
)

@Composable
internal fun AstravaTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { UiPrefs(context.applicationContext) }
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
        content = {
            CompositionLocalProvider(
                LocalContentColor provides Astrava.White,
                LocalUiPrefs provides prefs,
                content = content
            )
        }
    )
}
