package app.spritepal.feature.glance.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spritepal.rear.RearGeometry
import app.spritepal.rear.RearGlass

/*
 * The look of the glance layer: the kit's glass material (RearGlass) in Compose terms, and type
 * sized for reading at arm's length on a 3-inch, 450 dpi screen. Sentence case throughout; the
 * system font.
 */

/** Where the glance layer is drawn: the glass sizes for this display, and its reserved strips. */
internal data class GlanceEnv(
    val metrics: RearGlass.Metrics,
    val geometry: RearGeometry?,
    /** The display's height, px. */
    val heightPx: Int,
)

internal val LocalGlance = staticCompositionLocalOf<GlanceEnv> { error("GlanceEnv not provided") }

@Composable
internal fun GlanceSurface(env: GlanceEnv, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalGlance provides env, content = content)
}

internal object GlanceColors {
    val primary = Color(RearGlass.TEXT_PRIMARY)
    val secondary = Color(RearGlass.TEXT_SECONDARY)
    val disabled = Color(RearGlass.TEXT_DISABLED)
    val veil = Color(RearGlass.VEIL)
    val veilPressed = Color(RearGlass.VEIL_PRESSED)
    val hairline = Brush.verticalGradient(listOf(Color(RearGlass.HAIRLINE_TOP), Color(RearGlass.HAIRLINE_BOTTOM)))
    /** The one solid control: play/pause on the player. */
    val solid = Color(0xF2FFFFFF)
    val onSolid = Color(0xFF14161D)
}

internal object GlanceType {
    private val base = TextStyle(color = GlanceColors.primary, letterSpacing = 0.sp)
    val header = base.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp)
    val count = base.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = GlanceColors.secondary, lineHeight = 20.sp)
    /** The sender: what a glance is for. */
    val title = base.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp)
    /** App names, times. */
    val meta = base.copy(fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = GlanceColors.secondary, lineHeight = 16.sp)
    val button = base.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp)
    val empty = base.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium, color = GlanceColors.secondary, lineHeight = 20.sp)
    val trackTitle = base.copy(fontSize = 17.sp, fontWeight = FontWeight.SemiBold, lineHeight = 21.sp)
    val trackArtist = base.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium, color = GlanceColors.secondary, lineHeight = 18.sp)
    val time = base.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = GlanceColors.secondary, fontFeatureSettings = "tnum", lineHeight = 14.sp)
    val pillTitle = base.copy(fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, lineHeight = 16.sp)
    val pillArtist = base.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = GlanceColors.secondary, lineHeight = 14.sp)
    val footnote = base.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium, color = GlanceColors.disabled, lineHeight = 14.sp)
}

/** A pane of glass on the frosted page: the veil and the hairline edge. */
internal fun Modifier.glass(shape: Shape, pressed: Boolean = false, hairline: Dp = 0.75.dp): Modifier =
    clip(shape)
        .background(if (pressed) GlanceColors.veilPressed else GlanceColors.veil)
        .border(hairline, GlanceColors.hairline, shape)
