package app.spritepal.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * A quiet, slightly warm dark surface so the live preview is the brightest thing on screen,
 * one sunny accent, and monospace only for numbers and small labels.
 */
object Pal {
    val Background = Color(0xFF111113)
    val Surface = Color(0xFF19191D)
    val SurfaceHigh = Color(0xFF222227)
    val Outline = Color(0xFF2C2C33)
    /** Picked segment: a lifted surface, the accent stays in the text. */
    val Selected = Color(0xFF34343C)
    val Text = Color(0xFFEDEBE6)
    val TextMuted = Color(0xFF9D9AA3)
    /** Hints and placeholders; still 4.5:1 on the cards. */
    val TextFaint = Color(0xFF85828C)
    val Accent = Color(0xFFFFC53D)
    val OnAccent = Color(0xFF1B1404)
    val AccentDim = Color(0x33FFC53D)
    /** Only for failure messages; not a second accent. */
    val Error = Color(0xFFF0907F)

    val Gutter = 16.dp
    val Gap = 8.dp
    val CardRadius = 16.dp
    val ControlRadius = 12.dp

    val Mono = FontFamily.Monospace
}

private val Scheme = darkColorScheme(
    primary = Pal.Accent,
    onPrimary = Pal.OnAccent,
    primaryContainer = Pal.AccentDim,
    onPrimaryContainer = Pal.Accent,
    secondary = Pal.Accent,
    onSecondary = Pal.OnAccent,
    background = Pal.Background,
    onBackground = Pal.Text,
    surface = Pal.Surface,
    onSurface = Pal.Text,
    surfaceVariant = Pal.SurfaceHigh,
    onSurfaceVariant = Pal.TextMuted,
    surfaceContainer = Pal.Surface,
    surfaceContainerHigh = Pal.SurfaceHigh,
    surfaceContainerHighest = Pal.SurfaceHigh,
    outline = Pal.Outline,
    outlineVariant = Pal.Outline,
    error = Pal.Error,
)

private val Type = Typography(
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = 0.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Pal.Mono, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.5.sp),
    labelSmall = TextStyle(fontFamily = Pal.Mono, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.3.sp),
)

@Composable
fun SpritePalTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = Type, content = content)
}
