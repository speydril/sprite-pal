package app.spritepal.feature.pet.sprites

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import app.spritepal.feature.pet.PetConfig
import app.spritepal.pet.SpriteWarp
import app.spritepal.stage.SpritePixels

/** The creature's images for one config. [back] is null when the set has no back view. */
class LoadedSprites(
    val id: String,
    val front: SpritePixels,
    val back: SpritePixels?,
    val primaryType: String? = null,
)

/** Reads packed sprite assets into pixel arrays. Blocking: call off the main thread. */
object SpriteLoader {

    /**
     * Picks the catalog entry for [id], falling back to [PetConfig.DEFAULT_SPRITE] and then to
     * the first entry. Pure apart from the list it is given.
     */
    fun pickEntry(entries: List<SpriteEntry>, id: String): SpriteEntry? =
        entries.firstOrNull { it.id == id }
            ?: entries.firstOrNull { it.id == PetConfig.DEFAULT_SPRITE }
            ?: entries.firstOrNull()

    /** Throws if the catalog is empty or the image cannot be decoded. */
    fun load(context: Context, config: PetConfig): LoadedSprites {
        val entry = pickEntry(SpriteCatalog.entries(context), config.spriteId)
            ?: error("sprite catalog is empty")
        val front = decode(context, entry.assetPath(back = false, shiny = config.shiny, female = config.female))
        // assetPath falls back to the front image when no back exists; only ask when one does.
        val back = if (entry.has(back = true)) {
            decode(context, entry.assetPath(back = true, shiny = config.shiny, female = config.female))
        } else null
        return LoadedSprites(entry.id, front, back, entry.types.firstOrNull())
    }

    /**
     * Decodes the sprite image at asset [path] exactly as the pet gets it: not premultiplied,
     * alpha made binary, analysed for the warp. Anything that judges the creature's pixels (the
     * "auto" scene, say) should read them through here so it sees what the pet sees.
     * Throws if the image cannot be decoded.
     */
    fun decode(context: Context, path: String): SpritePixels {
        val opts = BitmapFactory.Options().apply {
            inScaled = false
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPremultiplied = false
        }
        val bmp = context.assets.open(path).use { BitmapFactory.decodeStream(it, null, opts) }
            ?: error("cannot decode $path")
        try {
            val w = bmp.width
            val h = bmp.height
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            binarizeAlpha(px)
            return SpritePixels(px, SpriteWarp.analyze(px, w, h))
        } finally {
            bmp.recycle()
        }
    }

    /** Sprites have binary transparency; make sure every pixel is fully clear or fully opaque. */
    fun binarizeAlpha(px: IntArray) {
        for (i in px.indices) {
            val a = px[i] ushr 24
            px[i] = when {
                a == 0xFF -> px[i]
                a >= 0x80 -> px[i] or (0xFF shl 24)
                else -> 0
            }
        }
    }
}
