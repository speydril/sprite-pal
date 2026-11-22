package app.spritepal.feature.glance.ui

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.spritepal.rear.RearIcon
import app.spritepal.rear.RearNotification

/**
 * A notification's app icon: its small icon in the notification's colour, made light enough to
 * read on dark glass ([Accent.onDark]), on a disc of the same colour, faint. Without an icon, the
 * app's initial.
 */
@Composable
internal fun AppIcon(n: RearNotification, size: Dp, modifier: Modifier = Modifier, ring: Color? = null) {
    val accent = remember(n.color) { Color(Accent.onDark(n.color)) }
    val bitmap = remember(n.icon) { n.icon?.let(IconBitmaps::of) }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .then(if (ring != null) Modifier.border(1.5.dp, ring, CircleShape) else Modifier)
            .background(accent.copy(alpha = 0.24f)),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                modifier = Modifier.size(size * 0.56f),
                colorFilter = ColorFilter.tint(accent),
                filterQuality = FilterQuality.High,
            )
        } else {
            BasicText(
                n.appLabel.take(1).uppercase(),
                style = GlanceType.title.copy(color = accent, fontSize = (size.value * 0.42f).sp, fontWeight = FontWeight.Bold),
            )
        }
    }
}

/** Accent colours that read on dark glass. Pure. */
internal object Accent {
    private const val WHITE = 0xFFFFFFFF.toInt()

    /**
     * [argb] lifted toward white until it reads on dark glass (relative luminance at least
     * [MIN_LUMINANCE]); white-ish for no colour (0 or transparent).
     */
    fun onDark(argb: Int): Int {
        if (argb == 0 || argb ushr 24 == 0) return 0xFFE9ECF5.toInt()
        var c = argb or 0xFF000000.toInt()
        var steps = 0
        while (luminance(c) < MIN_LUMINANCE && steps < 20) {
            c = mix(c, WHITE, 0.12f)
            steps++
        }
        return c
    }

    fun luminance(argb: Int): Float {
        fun lin(v: Int): Float {
            val s = v / 255f
            return if (s <= 0.04045f) s / 12.92f else Math.pow(((s + 0.055f) / 1.055f).toDouble(), 2.4).toFloat()
        }
        return 0.2126f * lin((argb shr 16) and 0xFF) + 0.7152f * lin((argb shr 8) and 0xFF) + 0.0722f * lin(argb and 0xFF)
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = (((a shr shift) and 0xFF) * (1 - t) + ((b shr shift) and 0xFF) * t).toInt().coerceIn(0, 255)
        return 0xFF000000.toInt() or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    const val MIN_LUMINANCE = 0.32f
}

/** Alpha masks as pictures to tint, made once per icon. */
private object IconBitmaps {
    private val cache = LruCache<RearIcon, ImageBitmap>(32)

    fun of(icon: RearIcon): ImageBitmap = cache.get(icon) ?: build(icon).also { cache.put(icon, it) }

    private fun build(icon: RearIcon): ImageBitmap {
        val n = icon.size
        val alpha = icon.alphaBytes()
        val px = IntArray(n * n) { ((alpha[it].toInt() and 0xFF) shl 24) or 0x00FFFFFF }
        return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
}
