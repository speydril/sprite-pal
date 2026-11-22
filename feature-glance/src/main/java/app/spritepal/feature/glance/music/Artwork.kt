package app.spritepal.feature.glance.music

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import app.spritepal.feature.glance.ui.GlanceColors
import app.spritepal.feature.glance.ui.Glyph
import app.spritepal.feature.glance.ui.GlyphIcon
import app.spritepal.rear.RearArtwork
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Cover art from the file the main process wrote ([RearArtwork]), decoded off the main thread
 * once per version and kept for the pill and the player to share. Dropped when nothing plays.
 */
internal object ArtworkCache {
    private val cache = LruCache<String, ImageBitmap>(4)

    private fun key(art: RearArtwork, wash: Boolean) = if (wash) "${art.version}/wash" else art.version

    fun peek(art: RearArtwork?, wash: Boolean = false): ImageBitmap? = art?.let { cache.get(key(it, wash)) }

    /**
     * Off the main thread. The cover, or with [wash] its colours as a small blurred picture to
     * stretch behind glass. Null when the file is gone or not the kit's.
     */
    fun load(cacheDir: File, art: RearArtwork, wash: Boolean = false): ImageBitmap? {
        cache.get(key(art, wash))?.let { return it }
        val file = art.open(cacheDir) ?: return null
        val bitmap = runCatching { BitmapFactory.decodeFile(file.path) }.getOrNull() ?: return null
        val out = if (wash) Wash.of(bitmap) else bitmap
        return out.asImageBitmap().also { cache.put(key(art, wash), it) }
    }

    fun clear() = cache.evictAll()
}

@Composable
internal fun rememberArtwork(art: RearArtwork?, wash: Boolean = false): ImageBitmap? {
    val dir = LocalContext.current.cacheDir
    return produceState(ArtworkCache.peek(art, wash), art?.version) {
        value = if (art == null) null else ArtworkCache.peek(art, wash) ?: withContext(Dispatchers.IO) { ArtworkCache.load(dir, art, wash) }
    }.value
}

/**
 * A cover reduced to a soft field of its colours: scaled down to [SIZE] px, box-blurred a few
 * times, then stretched (smoothly) to whatever size. Done once per cover, on the CPU; drawing
 * it costs no more than any picture.
 */
internal object Wash {
    const val SIZE = 24
    private const val RADIUS = 3
    private const val PASSES = 3

    fun of(cover: Bitmap): Bitmap {
        val small = Bitmap.createScaledBitmap(cover, SIZE, SIZE, true)
        val px = IntArray(SIZE * SIZE)
        small.getPixels(px, 0, SIZE, 0, 0, SIZE, SIZE)
        repeat(PASSES) { blur(px, SIZE) }
        return Bitmap.createBitmap(px, SIZE, SIZE, Bitmap.Config.ARGB_8888)
    }

    /** One horizontal and one vertical box blur of radius [RADIUS], edges clamped. Pure. */
    fun blur(px: IntArray, n: Int) {
        val tmp = IntArray(px.size)
        for (horizontal in listOf(true, false)) {
            for (a in 0 until n) for (b in 0 until n) {
                var r = 0; var g = 0; var bl = 0
                for (d in -RADIUS..RADIUS) {
                    val k = (b + d).coerceIn(0, n - 1)
                    val c = if (horizontal) px[a * n + k] else px[k * n + a]
                    r += (c shr 16) and 0xFF; g += (c shr 8) and 0xFF; bl += c and 0xFF
                }
                val m = 2 * RADIUS + 1
                val v = (0xFF shl 24) or ((r / m) shl 16) or ((g / m) shl 8) or (bl / m)
                if (horizontal) tmp[a * n + b] = v else tmp[b * n + a] = v
            }
            System.arraycopy(tmp, 0, px, 0, px.size)
        }
    }
}

/** The cover, or a quiet tile with a note when there is none. */
@Composable
internal fun Cover(art: ImageBitmap?, size: Dp, shape: Shape, modifier: Modifier = Modifier) {
    if (art != null) {
        Image(
            bitmap = art,
            contentDescription = null,
            modifier = modifier.size(size).clip(shape),
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.High,
        )
    } else {
        Box(
            modifier
                .size(size)
                .clip(shape)
                .background(Brush.linearGradient(listOf(Color(0x40FFFFFF), Color(0x14FFFFFF)))),
            contentAlignment = Alignment.Center,
        ) {
            GlyphIcon(Glyph.NOTE, GlanceColors.secondary, Modifier.size(size * 0.5f))
        }
    }
}
