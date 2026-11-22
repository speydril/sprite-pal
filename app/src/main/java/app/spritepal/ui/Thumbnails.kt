package app.spritepal.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.spritepal.feature.pet.sprites.SpriteLoader
import app.spritepal.stage.Biome
import app.spritepal.stage.Biomes
import app.spritepal.stage.Stage
import app.spritepal.stage.StageStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.withContext

/** Sprite pixels as decoded from the asset: ARGB, not premultiplied, row-major. */
internal class RawSprite(val argb: IntArray, val width: Int, val height: Int)

@OptIn(ExperimentalCoroutinesApi::class)
private val imageWork = Dispatchers.IO.limitedParallelism(3)

/**
 * A cheap decode for grid thumbnails only: soft edges are kept as drawn. Never judge the
 * creature from it; the pet reads its pixels through [SpriteLoader.decode].
 */
internal fun decodeSprite(context: Context, path: String): RawSprite? {
    val opts = BitmapFactory.Options().apply { inScaled = false; inPreferredConfig = Bitmap.Config.ARGB_8888 }
    val bmp = context.assets.open(path).use { BitmapFactory.decodeStream(it, null, opts) } ?: return null
    val px = IntArray(bmp.width * bmp.height)
    bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
    return RawSprite(px, bmp.width, bmp.height).also { bmp.recycle() }
}

/**
 * Grid thumbnails: decoded off the main thread, trimmed to the creature (the 96x96 files are
 * mostly empty for small ones) and kept in a byte-bounded LRU so scrolling back is instant.
 */
object SpriteThumbnails {
    // A trimmed thumbnail is ~40x40 to 96x96 ARGB: 6-36 KB. 12 MB holds the whole catalog
    // several times over in the common case and still caps the worst one.
    private const val CACHE_BYTES = 12 * 1024 * 1024

    private val cache = object : LruCache<String, ImageBitmap>(CACHE_BYTES) {
        override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
    }

    fun cached(path: String): ImageBitmap? = cache.get(path)

    suspend fun load(context: Context, path: String): ImageBitmap? {
        cache.get(path)?.let { return it }
        return withContext(imageWork) {
            cache.get(path) ?: runCatching { decodeTrimmed(context, path) }.getOrNull()?.also { cache.put(path, it) }
        }
    }

    /** Warms the cache, e.g. with the first screenful while the screen is still opening. */
    suspend fun prefetch(context: Context, paths: List<String>) {
        for (p in paths) load(context, p)
    }

    private fun decodeTrimmed(context: Context, path: String): ImageBitmap? {
        val src = decodeSprite(context, path) ?: return null
        val w = src.width
        val px = src.argb
        val box = opaqueBounds(px, w, src.height)
            ?: return Bitmap.createBitmap(px, w, src.height, Bitmap.Config.ARGB_8888).asImageBitmap()
        val (l, t, r, b) = box
        // Square crop around the creature with one pixel of air, so the grid looks even.
        val side = maxOf(r - l, b - t) + 2
        val out = IntArray(side * side)
        val dx = (side - (r - l)) / 2
        val dy = (side - (b - t)) / 2
        for (y in t until b) System.arraycopy(px, y * w + l, out, (dy + y - t) * side + dx, r - l)
        return Bitmap.createBitmap(out, side, side, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    /** [left, top, right, bottom) of pixels with alpha >= 50%, or null when there are none. */
    internal fun opaqueBounds(px: IntArray, w: Int, h: Int): List<Int>? {
        var l = w; var t = h; var r = -1; var b = -1
        for (y in 0 until h) for (x in 0 until w) {
            if ((px[y * w + x] ushr 24) >= 0x80) {
                if (x < l) l = x
                if (x > r) r = x
                if (y < t) t = y
                if (y > b) b = y
            }
        }
        return if (r < 0) null else listOf(l, t, r + 1, b + 1)
    }
}

/**
 * Scenery-only renders of each background, drawn by the same [Stage] as the pet so they pick
 * up the real art, and which biome "auto" picks for a creature. Both are tiny and few, so the
 * caches are bounded by count.
 */
object SceneThumbnails {
    /** Daylight, so the tiles tell the places apart; the preview shows the real time. */
    private const val HOUR = 12
    private const val MINUTE = 30

    private val scenes = LruCache<String, ImageBitmap>(32)
    private val autoBiomes = LruCache<String, Biome>(256)

    private fun key(look: SceneLook, w: Int, h: Int) = "$look@${w}x$h"

    fun cached(look: SceneLook, w: Int, h: Int): ImageBitmap? = scenes.get(key(look, w, h))

    suspend fun load(look: SceneLook, w: Int, h: Int): ImageBitmap? {
        val k = key(look, w, h)
        scenes.get(k)?.let { return it }
        return withContext(Dispatchers.Default) {
            scenes.get(k) ?: runCatching { render(look, w, h) }.getOrNull()?.also { scenes.put(k, it) }
        }
    }

    private fun render(look: SceneLook, w: Int, h: Int): ImageBitmap {
        val stage = Stage(w, h)
        stage.setStyle(
            when (look) {
                SceneLook.Black -> StageStyle(black = true)
                is SceneLook.Scene -> StageStyle(black = false, biome = look.biome)
            },
        )
        stage.renderScenery(0f, HOUR, MINUTE)
        return Bitmap.createBitmap(stage.pixels, w, h, Bitmap.Config.ARGB_8888).asImageBitmap()
    }

    fun cachedAutoBiome(path: String): Biome? = autoBiomes.get(path)

    /** The scene auto picks for the creature image at [path]; null if it cannot be read. */
    suspend fun autoBiome(context: Context, path: String): Biome? {
        autoBiomes.get(path)?.let { return it }
        return withContext(imageWork) {
            autoBiomes.get(path) ?: runCatching {
                // The pet's own decoding, so this names the scene the pet really gets.
                val s = SpriteLoader.decode(context, path)
                Biomes.forSprite(s.argb, s.info)
            }.getOrNull()?.also { autoBiomes.put(path, it) }
        }
    }
}

/**
 * A sprite drawn nearest-neighbour. Always takes its full [modifier] size, so a cell does not
 * change height when the image arrives; a faint block stands in until it is decoded.
 */
@Composable
fun SpriteThumb(path: String, contentDescription: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val image by produceState(SpriteThumbnails.cached(path), path) {
        // produceState keeps its state across key changes: replace, never "fill if empty".
        value = SpriteThumbnails.cached(path) ?: SpriteThumbnails.load(context.applicationContext, path)
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        val img = image
        if (img != null) {
            Image(
                bitmap = img,
                contentDescription = contentDescription,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.None,
            )
        } else {
            Box(Modifier.fillMaxSize().padding(10.dp).clip(RoundedCornerShape(6.dp)).background(Pal.SurfaceHigh))
        }
    }
}

/**
 * A background rendered at half the tile's pixel size and doubled with nearest-neighbour, so
 * every scene pixel is a crisp 2x2 block. [look] null (auto still resolving) shows a blank.
 */
@Composable
fun SceneThumb(look: SceneLook?, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.background(Pal.SurfaceHigh)) {
        val w = (constraints.maxWidth / 2).coerceAtLeast(1)
        val h = (constraints.maxHeight / 2).coerceAtLeast(1)
        if (look == null || !constraints.hasBoundedWidth || !constraints.hasBoundedHeight) return@BoxWithConstraints
        val image by produceState(SceneThumbnails.cached(look, w, h), look, w, h) {
            value = SceneThumbnails.cached(look, w, h) ?: SceneThumbnails.load(look, w, h)
        }
        image?.let {
            Image(
                bitmap = it,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().background(Color.Black),
                contentScale = ContentScale.FillBounds,
                filterQuality = FilterQuality.None,
            )
        }
    }
}
