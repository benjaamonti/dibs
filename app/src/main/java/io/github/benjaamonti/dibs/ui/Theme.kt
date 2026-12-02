package io.github.benjaamonti.dibs.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import io.github.benjaamonti.dibs.R

/** Catppuccin (github.com/catppuccin/catppuccin, MIT), the user's choice: Mocha for dark, Latte for light. */
object Mocha {
    val Red = Color(0xFFF38BA8)
    val Yellow = Color(0xFFF9E2AF)
    val Peach = Color(0xFFFAB387)
    val Green = Color(0xFFA6E3A1)
    val Blue = Color(0xFF89B4FA)
    val Lavender = Color(0xFFB4BEFE)
    val Mauve = Color(0xFFCBA6F7)
    val Text = Color(0xFFCDD6F4)
    val Subtext0 = Color(0xFFA6ADC8)
    val Surface2 = Color(0xFF585B70)
    val Surface1 = Color(0xFF45475A)
    val Surface0 = Color(0xFF313244)
    val Base = Color(0xFF1E1E2E)
    val Mantle = Color(0xFF181825)
    val Crust = Color(0xFF11111B)
}

object Latte {
    val Red = Color(0xFFD20F39)
    val Yellow = Color(0xFFDF8E1D)
    val Peach = Color(0xFFFE640B)
    val Green = Color(0xFF40A02B)
    val Blue = Color(0xFF1E66F5)
    val Lavender = Color(0xFF7287FD)
    val Mauve = Color(0xFF8839EF)
    val Text = Color(0xFF4C4F69)
    val Subtext1 = Color(0xFF5C5F77)
    val Surface2 = Color(0xFFACB0BE)
    val Surface0 = Color(0xFFCCD0DA)
    val Mantle = Color(0xFFE6E9EF)
    val Base = Color(0xFFEFF1F5)
}

private val Inter = FontFamily(
    listOf(400, 500, 600, 700).map { w ->
        Font(R.font.inter_variable, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    }
)

/** Seerr's alert: a 20 % tint with a coloured hairline, title and text tinted from the same hue. */
@Immutable
data class AlertColors(val container: Color, val border: Color, val title: Color, val text: Color)

/** Colours Material has no role for. Badges sit on posters, so they are filled solid with an ink chosen per palette. */
@Immutable
data class DibsColors(
    val header: Color, // page titles: Seerr's bold indigo headings
    val info: AlertColors,
    val warning: AlertColors,
    val error: AlertColors,
    val ok: AlertColors,
    val button: Color, // primary button: pastel indigo with dark ink (the user's choice over Seerr's saturated indigo-600)
    val onButton: Color,
    val buttonBorder: Color,
    val navBar: Color, // bottom bar and rail
    val navEdge: Color, // hairline between the bar and the content
    val movie: Color,
    val movieBorder: Color,
    val movieInk: Color,
    val tv: Color,
    val badgeInk: Color, // series pill text
    // Seerr's states, on poster dots and badges. Yellow is not among them: it means "waiting on this phone".
    val requested: Color, // requested / pending / processing: neutral Text
    val requestedInk: Color,
    val available: Color, // green
    val availableInk: Color,
    val partial: Color, // peach
    val partialInk: Color,
    val queued: Color,
    val queuedBorder: Color,
    val queuedInk: Color, // dark: no yellow reads under white
    val refused: Color, // hairline
    val refusedFill: Color,
    val refusedInk: Color,
)

// Mocha's pastels: every fill takes Crust ink, every tint reads on Base/Surface0 at 5.4:1 or more.
private val DarkDibs = DibsColors(
    header = Mocha.Lavender,
    info = AlertColors(Mocha.Lavender.copy(alpha = 0.15f), Mocha.Lavender, Mocha.Text, Mocha.Lavender),
    warning = AlertColors(Mocha.Yellow.copy(alpha = 0.15f), Mocha.Yellow, Mocha.Text, Mocha.Yellow),
    error = AlertColors(Mocha.Red.copy(alpha = 0.15f), Mocha.Red, Mocha.Text, Mocha.Red),
    ok = AlertColors(Mocha.Green.copy(alpha = 0.15f), Mocha.Green, Mocha.Text, Mocha.Green),
    button = Mocha.Lavender,
    onButton = Mocha.Crust,
    buttonBorder = Mocha.Lavender,
    navBar = Mocha.Crust, // the darkest Mocha step, in place of the earlier navy
    navEdge = Mocha.Surface0,
    movie = Mocha.Blue, // blue again (user, 1.3.1); "requested" took the neutral Text
    movieBorder = Mocha.Blue,
    movieInk = Mocha.Crust, // 8.9:1
    tv = Mocha.Mauve,
    badgeInk = Mocha.Crust,
    requested = Mocha.Text, // neutral: blue is the MOVIE pill
    requestedInk = Mocha.Crust, // 13:1
    available = Mocha.Green,
    availableInk = Mocha.Crust,
    partial = Mocha.Peach,
    partialInk = Mocha.Crust,
    queued = Mocha.Yellow,
    queuedBorder = Mocha.Yellow,
    queuedInk = Mocha.Crust,
    refused = Mocha.Red,
    refusedFill = Mocha.Red,
    refusedInk = Mocha.Crust,
)

// Latte's accents are mid-tones: text sits on Base only (cards too), tints stay faint, and fills take white or Crust ink.
private val LightDibs = DibsColors(
    header = Latte.Mauve, // Latte's Lavender is 2.8:1 on Base; Mauve 4.8:1
    info = AlertColors(Latte.Lavender.copy(alpha = 0.12f), Latte.Lavender, Latte.Text, Latte.Subtext1),
    warning = AlertColors(Latte.Yellow.copy(alpha = 0.12f), Latte.Yellow, Latte.Text, Latte.Subtext1),
    error = AlertColors(Latte.Red.copy(alpha = 0.08f), Latte.Red, Latte.Text, Latte.Red), // .text is also "Quitar": 4.8:1 on Base
    ok = AlertColors(Latte.Green.copy(alpha = 0.12f), Latte.Green, Latte.Text, Latte.Subtext1),
    button = Latte.Lavender.copy(alpha = 0.25f), // pastel over Base, with Text ink at 5.6:1
    onButton = Latte.Text,
    buttonBorder = Latte.Lavender,
    navBar = Latte.Base,
    navEdge = Latte.Surface0,
    movie = Latte.Blue,
    movieBorder = Latte.Blue,
    movieInk = Color.White, // Base on Blue is 4.3:1, white 4.9:1
    tv = Latte.Mauve,
    badgeInk = Color.White, // white on Mauve 5:1
    requested = Latte.Text,
    requestedInk = Color.White, // 8:1
    available = Latte.Green,
    availableInk = Mocha.Crust, // white on Latte's green is 3.2:1, Crust 5.6:1
    partial = Latte.Peach,
    partialInk = Mocha.Crust, // white on Latte's peach is 3:1, Crust 6.3:1
    queued = Latte.Yellow,
    queuedBorder = Latte.Yellow,
    queuedInk = Mocha.Crust, // Latte's Text on Yellow is 3:1
    refused = Latte.Red,
    refusedFill = Latte.Red,
    refusedInk = Color.White,
)

val LocalDibsColors = staticCompositionLocalOf { DarkDibs }

private val DarkScheme = darkColorScheme(
    primary = Mocha.Lavender,
    onPrimary = Mocha.Crust,
    primaryContainer = Mocha.Lavender,
    onPrimaryContainer = Mocha.Crust,
    secondary = Mocha.Mauve,
    onSecondary = Mocha.Crust,
    background = Mocha.Base,
    onBackground = Mocha.Text,
    surface = Mocha.Base,
    onSurface = Mocha.Text,
    surfaceVariant = Mocha.Surface0,
    onSurfaceVariant = Mocha.Subtext0,
    surfaceContainerLowest = Mocha.Mantle,
    surfaceContainerLow = Mocha.Mantle,
    surfaceContainer = Mocha.Surface0,
    surfaceContainerHigh = Mocha.Surface0,
    surfaceContainerHighest = Mocha.Surface0,
    outline = Mocha.Surface2,
    outlineVariant = Mocha.Surface1,
    error = Mocha.Red,
    onError = Mocha.Crust,
    errorContainer = Mocha.Red,
    onErrorContainer = Mocha.Crust,
    // Snackbars ("Deshacer") flip to the other flavour: Latte's Mauve reads 4.8:1 on its Base.
    inverseSurface = Latte.Base,
    inverseOnSurface = Latte.Text,
    inversePrimary = Latte.Mauve,
)

private val LightScheme = lightColorScheme(
    primary = Latte.Mauve,
    onPrimary = Latte.Base,
    primaryContainer = Latte.Mauve,
    onPrimaryContainer = Latte.Base,
    secondary = Latte.Blue,
    onSecondary = Latte.Base,
    background = Latte.Base,
    onBackground = Latte.Text,
    surface = Latte.Base,
    onSurface = Latte.Text,
    surfaceVariant = Latte.Mantle,
    onSurfaceVariant = Latte.Subtext1,
    surfaceContainerLowest = Latte.Base,
    surfaceContainerLow = Latte.Base,
    surfaceContainer = Latte.Base,
    surfaceContainerHigh = Latte.Base, // cards stay on Base: Latte's red and mauve drop under 4.5:1 on Mantle
    surfaceContainerHighest = Latte.Surface0,
    outline = Latte.Surface2,
    outlineVariant = Latte.Surface0,
    error = Latte.Red,
    onError = Latte.Base,
    errorContainer = Latte.Red,
    onErrorContainer = Latte.Base,
    inverseSurface = Mocha.Base,
    inverseOnSurface = Mocha.Text,
    inversePrimary = Mocha.Lavender,
)

private fun inter(size: Int, weight: Int, lineHeight: Int, tracking: Double = 0.0) = TextStyle(
    fontFamily = Inter, fontWeight = FontWeight(weight), fontSize = size.sp, lineHeight = lineHeight.sp, letterSpacing = tracking.em,
)

private val DibsType = Typography(
    headlineMedium = inter(30, 700, 36, -0.02), // page headers (Seerr's text-4xl indigo headings, sized for a phone)
    headlineSmall = inter(26, 600, 32, -0.01), // detail title
    titleLarge = inter(22, 700, 28), // section titles (text-2xl)
    titleMedium = inter(17, 700, 24), // card titles
    titleSmall = inter(15, 600, 20),
    bodyLarge = inter(16, 400, 24),
    bodyMedium = inter(14, 400, 20),
    bodySmall = inter(13, 400, 18),
    labelLarge = inter(14, 500, 20), // buttons
    labelMedium = inter(12, 500, 16),
    labelSmall = inter(11, 500, 14, 0.05), // badges: uppercase, tracking-wider
)

private val DibsShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp), // Seerr's rounded-md: buttons, inputs
    medium = RoundedCornerShape(12.dp), // rounded-xl: cards, alerts
    large = RoundedCornerShape(16.dp),
)

@Composable
fun DibsTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalDibsColors provides if (dark) DarkDibs else LightDibs) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = DibsType,
            shapes = DibsShapes,
            content = content,
        )
    }
}
