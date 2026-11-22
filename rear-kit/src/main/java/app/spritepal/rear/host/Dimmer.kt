package app.spritepal.rear.host

import android.os.Handler
import android.os.Looper
import android.view.Window
import android.view.WindowManager

/**
 * Dims the rear display after a stretch without user activity and brightens it on the next one.
 * Main thread only.
 */
internal class Dimmer(private val window: Window, private val onChange: (dimmed: Boolean) -> Unit) {
    var dimmed = false
        private set

    private val handler = Handler(Looper.getMainLooper())
    private val dimNow = Runnable { set(true) }

    /** The user is there: undim, then dim again after [dimAfterMinutes] without activity (0 = never). */
    fun onActivity(dimAfterMinutes: Int) {
        if (dimmed) set(false)
        handler.removeCallbacks(dimNow)
        if (dimAfterMinutes > 0) handler.postDelayed(dimNow, dimAfterMinutes * 60_000L)
    }

    fun release() {
        handler.removeCallbacks(dimNow)
    }

    private fun set(dim: Boolean) {
        dimmed = dim
        // UNVERIFIED on HyperOS: whether a window brightness override on the rear display dims
        // that panel (rather than being ignored or applied to the front).
        window.attributes = window.attributes.apply {
            screenBrightness = if (dim) DIM_BRIGHTNESS else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        onChange(dim)
    }

    private companion object {
        const val DIM_BRIGHTNESS = 0.02f
    }
}
