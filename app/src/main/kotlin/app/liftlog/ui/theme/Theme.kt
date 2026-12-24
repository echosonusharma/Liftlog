package app.liftlog.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.liftlog.R

/*
 * Dark only, by design. One accent, lime: the main action, completed work, the selected chart point.
 * Everything else is neutral. Category hues live in [Hue] and are only for icon badges.
 */
private val Lime = Color(0xFFD2F843)
private val Ink = Color(0xFF12140A)

private val Colors = darkColorScheme(
    primary = Lime, onPrimary = Ink,
    primaryContainer = Lime, onPrimaryContainer = Ink,
    secondary = Color(0xFFB9BBBE), onSecondary = Color(0xFF0A0A0B),
    secondaryContainer = Color(0xFF2A2B2E), onSecondaryContainer = Color(0xFFF4F4F5),
    tertiary = Color(0xFFB9BBBE), onTertiary = Color(0xFF0A0A0B),
    background = Color(0xFF070708), onBackground = Color(0xFFF4F4F5),
    surface = Color(0xFF070708), onSurface = Color(0xFFF4F4F5),
    surfaceVariant = Color(0xFF242528), onSurfaceVariant = Color(0xFF9C9EA3),
    surfaceContainerLowest = Color(0xFF000000), surfaceContainerLow = Color(0xFF101011),
    surfaceContainer = Color(0xFF151617), surfaceContainerHigh = Color(0xFF1D1E20),
    surfaceContainerHighest = Color(0xFF2A2B2E),
    outline = Color(0xFF75777C), outlineVariant = Color(0xFF2A2B2E),
    error = Color(0xFFFF6B81), onError = Color(0xFF2B0008),
    errorContainer = Color(0xFF3A1219), onErrorContainer = Color(0xFFFFD9DE),
    // Left unset, these fall back to Material's purple and pink, or tint raised surfaces lime.
    surfaceTint = Color(0xFFF4F4F5),
    tertiaryContainer = Color(0xFF45474B), onTertiaryContainer = Color(0xFFF4F4F5),
    surfaceDim = Color(0xFF070708), surfaceBright = Color(0xFF34363A),
    inverseSurface = Color(0xFF2A2B2E), inverseOnSurface = Color(0xFFF4F4F5), inversePrimary = Lime,
)

/** Icon badge tints only. Never for text, fills or chart series. */
object Hue {
    val Rose = Color(0xFFFF3D68)
    val Sky = Color(0xFF35B8FF)
    val Violet = Color(0xFF9A6BFF)
    val Mint = Color(0xFF4FE3C1)
}

@OptIn(ExperimentalTextApi::class)
private fun jakarta(weight: FontWeight) = Font(
    R.font.plus_jakarta_sans, weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

private val Jakarta = FontFamily(
    jakarta(FontWeight.Normal), jakarta(FontWeight.Medium), jakarta(FontWeight.SemiBold),
)

// Tabular figures keep timers and set tables from shifting as digits change.
private fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) = TextStyle(
    fontFamily = Jakarta, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight,
    letterSpacing = tracking.sp, fontFeatureSettings = "tnum",
)

private val Type = Typography(
    displayLarge = style(56, 60, FontWeight.SemiBold, -1.5),
    displayMedium = style(44, 48, FontWeight.SemiBold, -1.0),
    displaySmall = style(34, 40, FontWeight.SemiBold, -0.6),
    headlineLarge = style(28, 34, FontWeight.SemiBold, -0.4),
    headlineMedium = style(24, 30, FontWeight.SemiBold, -0.3),
    headlineSmall = style(20, 26, FontWeight.SemiBold, -0.1),
    titleLarge = style(20, 26, FontWeight.SemiBold, -0.1),
    titleMedium = style(16, 22, FontWeight.SemiBold),
    titleSmall = style(14, 20, FontWeight.SemiBold),
    bodyLarge = style(16, 24, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    bodySmall = style(13, 18, FontWeight.Normal),
    labelLarge = style(15, 20, FontWeight.SemiBold),
    labelMedium = style(13, 16, FontWeight.Medium),
    labelSmall = style(12, 16, FontWeight.Medium),
)

private val Corners = Shapes(
    extraSmall = RoundedCornerShape(8.dp), small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp), large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun LiftTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = Colors,
    typography = Type,
    shapes = Corners,
    content = content,
)
