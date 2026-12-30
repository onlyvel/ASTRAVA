package dev.astrava.app

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * ASTRA design system.
 *
 * - One canvas (midnight) with three flat layers above it: deck (rail), pane
 *   (lists, inspectors) and raised (controls). Layers are told apart by tone and
 *   one-pixel rules, never by shadows or glow.
 * - The only angular element is the facet cut from the emblem's right leg. It
 *   belongs to the launch control and to the marker of the current destination.
 *   Everything else is a quiet 6 or 10 dp corner.
 * - Spacing steps: 4, 8, 12, 16, 24.
 */
internal object Astrava {
    val Midnight = Color(0xFF0B1221)
    val Surface = Color(0xFF0F172A)
    val Elevated = Color(0xFF17243A)
    val Secondary = Color(0xFF1C2B43)
    val Silver = Color(0xFFC1D3DB)
    val White = Color(0xFFF8F9FF)
    val TextSecondary = Color(0xFFAAB8C9)
    val Success = Color(0xFF9FC8B4)
    val Danger = Color(0xFFDDA9B5)

    val Deck = Color(0xFF0A101E)
    val Pane = Color(0xD90F172A)
    val Line = Color(0xFF1F2C43)
    val LineBright = Color(0xFF3A4C68)
    val Hairline = Color(0x1AC1D3DB)

    val SilverFill = Brush.verticalGradient(listOf(White, Color(0xFFD3E0E7)))
    val SilverPressed = Brush.verticalGradient(listOf(Silver, Color(0xFFA7BAC6)))

    /** Controls, rows, fields and notices. */
    val ItemShape = RoundedCornerShape(6.dp)

    /** Panes and dialogs. */
    val PanelShape = RoundedCornerShape(10.dp)

    /** Android's minimum height and width for anything the user taps. */
    val TouchTarget = 48.dp
    val Gap = 12.dp

    /**
     * Chakra Petch carries titles, figures and actions; its cut terminals match the
     * emblem. Barlow carries running text and lists: narrow enough for dense tables
     * on a phone. Both are under the SIL Open Font License (assets/licenses).
     */
    val Display = FontFamily(
        Font(R.font.chakra_petch_semibold, FontWeight.SemiBold),
        Font(R.font.chakra_petch_bold, FontWeight.Bold)
    )
    val Body = FontFamily(
        Font(R.font.barlow_regular, FontWeight.Normal),
        Font(R.font.barlow_medium, FontWeight.Medium),
        Font(R.font.barlow_semibold, FontWeight.SemiBold)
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

private fun body(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontFamily = Astrava.Body, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight)

private fun display(size: Int, line: Int, weight: FontWeight, spacing: Double = 0.0) =
    TextStyle(
        fontFamily = Astrava.Display, fontSize = size.sp, lineHeight = line.sp,
        fontWeight = weight, letterSpacing = spacing.sp
    )

private val AstravaTypography = Typography(
    // Wordmark.
    displayLarge = display(52, 54, FontWeight.Bold, 4.0),
    displaySmall = display(36, 40, FontWeight.Bold, 3.0),
    // Figures.
    headlineMedium = display(24, 28, FontWeight.Bold),
    // Launch label and empty-state titles.
    headlineSmall = display(18, 24, FontWeight.Bold, 0.4),
    // Page title, pane title.
    titleLarge = display(21, 26, FontWeight.SemiBold, 0.2),
    titleMedium = display(16, 21, FontWeight.SemiBold, 0.2),
    // Row titles.
    titleSmall = body(15, 19, FontWeight.SemiBold),
    bodyLarge = body(16, 22),
    bodyMedium = body(14, 19),
    bodySmall = body(13, 17),
    // Buttons, tabs, navigation, column heads.
    labelLarge = body(15, 19, FontWeight.SemiBold),
    labelMedium = body(13, 16, FontWeight.Medium),
    labelSmall = body(12, 15, FontWeight.Medium)
)

@Composable
internal fun AstravaTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { UiPrefs(context.applicationContext) }
    MaterialTheme(
        colorScheme = AstravaColorScheme,
        typography = AstravaTypography,
        shapes = Shapes(
            extraSmall = Astrava.ItemShape,
            small = Astrava.ItemShape,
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
