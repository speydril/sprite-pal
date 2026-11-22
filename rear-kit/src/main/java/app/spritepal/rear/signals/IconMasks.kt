package app.spritepal.rear.signals

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.util.LruCache
import app.spritepal.rear.RearIcon

/**
 * Turns a notification's small icon into a [RearIcon]: drawn once at [RearIcon.SIZE] px in the
 * main process, only the alpha kept (small icons are single-colour silhouettes by contract).
 * Resource icons are cached by package and id, so the same app's icon is drawn once; other
 * icons (bitmaps an app builds itself) by the caller's key.
 */
internal class IconMasks(private val context: Context) {
    private val cache = LruCache<String, RearIcon>(48)
    private val bitmap = Bitmap.createBitmap(RearIcon.SIZE, RearIcon.SIZE, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)
    private val pixels = IntArray(RearIcon.SIZE * RearIcon.SIZE)

    /** [fallbackKey] identifies the icon when it is not a resource (the notification's key and post time). */
    fun maskOf(icon: Icon?, fallbackKey: String): RearIcon? {
        if (icon == null) return null
        val key = if (icon.type == Icon.TYPE_RESOURCE) "res:${icon.resPackage}:${icon.resId}" else "obj:$fallbackKey"
        cache.get(key)?.let { return it }
        val mask = runCatching { draw(icon) }.getOrNull() ?: return null
        cache.put(key, mask)
        return mask
    }

    @Synchronized
    private fun draw(icon: Icon): RearIcon? {
        val drawable = icon.loadDrawable(context) ?: return null
        bitmap.eraseColor(0)
        drawable.setBounds(0, 0, RearIcon.SIZE, RearIcon.SIZE)
        drawable.draw(canvas)
        bitmap.getPixels(pixels, 0, RearIcon.SIZE, 0, 0, RearIcon.SIZE, RearIcon.SIZE)
        val alpha = IntArray(pixels.size) { pixels[it] ushr 24 }
        if (alpha.all { it < 16 }) return null
        return RearIcon.of(RearIcon.SIZE, alpha)
    }
}
