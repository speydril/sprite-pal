package app.spritepal.rear.signals

import android.graphics.Bitmap
import android.media.MediaMetadata
import android.util.Log
import app.spritepal.rear.RearArtwork
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.CRC32
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Hands cover art to the rear display (main process, on the signals thread). A snapshot is JSON
 * and cannot carry a picture, so the current cover is downscaled to at most [MAX_SIDE] px, written
 * once into [RearArtwork.artworkDir] and sent as a path plus a version (a checksum of the file).
 * Only the current cover is kept: writing a new one, or [clear], deletes every other file there.
 *
 * Players hand over a fresh Bitmap with every metadata read, so the work is skipped when the
 * track and a sample of the picture's pixels are the same as last time ([ArtworkKey]).
 */
internal class ArtworkStore(private val cacheDir: File) {
    private var lastKey: String? = null
    private var last: RearArtwork? = null

    /**
     * The artwork for [packageName]'s [metadata], written if new; null when it has none or it
     * cannot be read. Never throws: a player's odd bitmap costs the cover, not the process.
     */
    fun artworkFor(packageName: String, metadata: MediaMetadata?): RearArtwork? = try {
        store(packageName, metadata)
    } catch (e: Exception) {
        Log.w(TAG, "could not read artwork: $e")
        null
    }

    private fun store(packageName: String, metadata: MediaMetadata?): RearArtwork? {
        val picked = metadata?.let(::pick)
        if (picked == null || picked.width <= 0 || picked.height <= 0) {
            clear()
            return null
        }
        // A hardware bitmap (what image loaders hand players by default) has no readable pixels.
        val bitmap = if (picked.config == Bitmap.Config.HARDWARE) picked.copy(Bitmap.Config.ARGB_8888, false) else picked
        val key = ArtworkKey.of(packageName, metadata.description?.title?.toString(), bitmap.width, bitmap.height) { x, y -> bitmap.getPixel(x, y) }
        val current = last
        if (key == lastKey && current != null && File(current.path).isFile) return current
        return runCatching { write(bitmap) }
            .onFailure { Log.w(TAG, "could not store artwork: $it") }
            .getOrNull()
            .also { lastKey = key; last = it }
    }

    /** Forget and delete the current cover (nothing is playing, or it has none). */
    fun clear() {
        if (last == null && lastKey == null) return
        lastKey = null
        last = null
        RearArtwork.artworkDir(cacheDir).listFiles()?.forEach { it.delete() }
    }

    /** [readable]: not a hardware bitmap. */
    private fun write(readable: Bitmap): RearArtwork {
        val (w, h) = ArtworkKey.fit(readable.width, readable.height, MAX_SIDE)
        val scaled = if (w == readable.width && h == readable.height) readable else Bitmap.createScaledBitmap(readable, w, h, true)
        val bytes = ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.WEBP_LOSSY, QUALITY, out)
            out.toByteArray()
        }
        val version = CRC32().apply { update(bytes) }.value.toString(16)
        val dir = RearArtwork.artworkDir(cacheDir).apply { mkdirs() }
        val file = File(dir, "cover-$version.webp")
        if (!file.isFile) {
            // Written aside and renamed, so the rear never reads half a file.
            val tmp = File(dir, "${file.name}.part")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file)) {
                tmp.delete()
                error("rename failed")
            }
        }
        dir.listFiles()?.forEach { if (it != file) it.delete() }
        return RearArtwork(file.absolutePath, version)
    }

    private fun pick(md: MediaMetadata): Bitmap? =
        listOf(MediaMetadata.METADATA_KEY_ALBUM_ART, MediaMetadata.METADATA_KEY_ART, MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            .firstNotNullOfOrNull { k -> runCatching { md.getBitmap(k) }.getOrNull() }

    companion object {
        private const val TAG = "SpritePal/Signals"
        /** Enough for the largest cover a page shows on a 450 dpi rear screen. */
        const val MAX_SIDE = 256
        private const val QUALITY = 88
    }
}

/** Pure helpers of [ArtworkStore], unit-tested. */
internal object ArtworkKey {
    /** [w] x [h] scaled down (never up) to fit in [maxSide] x [maxSide], aspect kept. */
    fun fit(w: Int, h: Int, maxSide: Int): Pair<Int, Int> {
        val side = max(w, h)
        if (side <= maxSide) return w to h
        val k = maxSide.toFloat() / side
        return max(1, (w * k).roundToInt()) to max(1, (h * k).roundToInt())
    }

    /**
     * What decides whether a cover is the same as last time: the app, the track title, the size
     * and an 8 x 8 sample of the pixels (cheap, and a new picture of the same size and title
     * still differs somewhere in it).
     */
    fun of(packageName: String, title: String?, w: Int, h: Int, pixel: (Int, Int) -> Int): String {
        var hash = 17L
        for (j in 0 until 8) for (i in 0 until 8) {
            hash = hash * 31 + pixel((w - 1) * i / 7, (h - 1) * j / 7)
        }
        return "$packageName|${title.orEmpty()}|${w}x$h|$hash"
    }
}
