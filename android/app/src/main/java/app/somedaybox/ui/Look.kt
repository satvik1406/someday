package app.somedaybox.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.somedaybox.R
import app.somedaybox.core.Kind

/** Light, dark, or whatever the phone is set to. */
enum class Look(val label: String) { Automatic("Automatic"), Light("Light"), Dark("Dark") }

@Immutable
class Palette(val dark: Boolean, val paper: Color, val card: Color, val ink: Color, val softInk: Color, val accent: Color, val late: Color, val record: Color)

private val light = Palette(false, Color(0xFFF8F1F5), Color(0xFFFFFFFF), Color(0xFF2A0F22), Color(0xFF6D4B62), Color(0xFF7A2A5C), Color(0xFFB3260A), Color(0xFFFF5A2E))
private val dark = Palette(true, Color(0xFF170A13), Color(0xFF291522), Color(0xFFFBEFF6), Color(0xFFC5A3B8), Color(0xFFF0A8D0), Color(0xFFFF9A7D), Color(0xFFFF6A40))
val OnRecord = Color(0xFF2A0F22)
val Lavender = Color(0xFFE9B8FF)
val CardBack = Color(0xFF2A0F26)

private val LocalPalette = staticCompositionLocalOf { light }
val colors: Palette @Composable @ReadOnlyComposable get() = LocalPalette.current

@OptIn(ExperimentalTextApi::class)
private val nunito = FontFamily(Font(R.font.nunito, FontWeight.ExtraBold, variationSettings = FontVariation.Settings(FontVariation.weight(800))))
fun display(size: Int) = TextStyle(fontFamily = nunito, fontWeight = FontWeight.ExtraBold, fontSize = size.sp, lineHeight = (size * 1.2f).sp)

@Composable
fun SomedayTheme(look: Look = Look.Automatic, content: @Composable () -> Unit) {
    val isDark = when (look) { Look.Automatic -> isSystemInDarkTheme(); Look.Light -> false; Look.Dark -> true }
    val c = if (isDark) dark else light
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    MaterialTheme(base.copy(primary = c.accent, onPrimary = c.paper, primaryContainer = c.accent, onPrimaryContainer = c.paper, secondaryContainer = c.accent.copy(alpha = 0.2f), onSecondaryContainer = c.ink,
        background = c.paper, onBackground = c.ink, surface = c.paper, onSurface = c.ink, onSurfaceVariant = c.softInk, surfaceVariant = c.card, outline = c.softInk, outlineVariant = c.softInk.copy(alpha = 0.3f),
        surfaceContainerLowest = c.card, surfaceContainerLow = c.paper, surfaceContainer = c.card, surfaceContainerHigh = c.card, surfaceContainerHighest = c.accent.copy(alpha = 0.14f), error = c.late, surfaceTint = c.card,
        tertiaryContainer = c.accent.copy(alpha = 0.2f), onTertiaryContainer = c.ink)) {
        CompositionLocalProvider(LocalPalette provides c, LocalContentColor provides c.ink, content = content)
    }
}

@Composable
fun Icon(@DrawableRes id: Int, tint: Color = LocalContentColor.current, size: Dp = 24.dp, modifier: Modifier = Modifier, label: String? = null) =
    Icon(painterResource(id), label, modifier.size(size), tint)

val Kind.icon: Int @DrawableRes get() = when (this) {
    Kind.call -> R.drawable.ic_call
    Kind.buy -> R.drawable.ic_buy
    Kind.errand -> R.drawable.ic_errand
    Kind.home -> R.drawable.ic_home
    Kind.make -> R.drawable.ic_make
    Kind.learn -> R.drawable.ic_learn
    Kind.goOut -> R.drawable.ic_goout
    Kind.watch -> R.drawable.ic_watch
    Kind.health -> R.drawable.ic_health
    Kind.admin -> R.drawable.ic_admin
    Kind.idea -> R.drawable.ic_idea
}

/** A light version for large cards with dark text, the same in both themes. */
val Kind.pastel: Long get() = when (this) {
    Kind.call -> 0xFF8AD4EC
    Kind.buy -> 0xFFFFB27A
    Kind.errand -> 0xFFF2C766
    Kind.home -> 0xFFAEBBFF
    Kind.make -> 0xFFFF9CC4
    Kind.learn -> 0xFFCDB0FF
    Kind.goOut -> 0xFF86E0BD
    Kind.watch -> 0xFFA3C2FF
    Kind.health -> 0xFFFFA39B
    Kind.admin -> 0xFF7FDCD6
    Kind.idea -> 0xFFEBDD6E
}

/** Strong enough for icons on a card. */
val Kind.color: Color @Composable @ReadOnlyComposable get() = Color(if (colors.dark) pastel else when (this) {
    Kind.call -> 0xFF1F6F8B
    Kind.buy -> 0xFFB34700
    Kind.errand -> 0xFF8A5A00
    Kind.home -> 0xFF4B5A9E
    Kind.make -> 0xFFB3265E
    Kind.learn -> 0xFF6B3FA0
    Kind.goOut -> 0xFF0F7A5A
    Kind.watch -> 0xFF3A5FBF
    Kind.health -> 0xFFB3261E
    Kind.admin -> 0xFF00757A
    Kind.idea -> 0xFF7A6A00
})
