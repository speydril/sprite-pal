package app.spritepal.rear.host

import android.app.Activity
import android.graphics.Color
import android.util.Log
import android.view.Display
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager

/** Window settings of the rear activity. */
internal object RearWindow {
    private const val TAG = "SpritePal/Rear"

    /** Once, in onCreate. */
    fun setUp(activity: Activity) {
        // Without KEEP_SCREEN_ON MIUI powers the rear panel down after ~5 s; it is set (rear) or
        // cleared (main display) in applyDisplayPolicy. Never use FLAG_TURN_SCREEN_ON /
        // setTurnScreenOn: it wakes the front display.
        activity.setShowWhenLocked(true)
        val w = activity.window
        w.attributes = w.attributes.apply {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        }
        @Suppress("DEPRECATION") // edge-to-edge is the default from API 35; still needed below it
        w.setDecorFitsSystemWindows(false)
        w.decorView.setBackgroundColor(Color.BLACK)
        Log.i(TAG, "double-tap opt-out: " + MiuiFlags.disableSubscreenDoubleTap(w))
    }

    fun hideSystemBars(window: Window) {
        window.insetsController?.let {
            it.hide(WindowInsets.Type.systemBars())
            it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    /** The settings that depend on which display the activity is on right now ([display]). */
    fun applyDisplayPolicy(window: Window, display: Display?) {
        // Unknown display: keep the screen on rather than let the rear sleep.
        val keep = display == null || RearWindowPolicy.keepScreenOn(display.displayId == Display.DEFAULT_DISPLAY)
        if (keep) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}

internal object RearWindowPolicy {
    /**
     * Keep the screen on only on the rear display (MIUI powers it down after ~5 s otherwise).
     * When the system hoists the activity to the main display (keyguard), the flag would keep
     * the FRONT screen from timing out until the watchdog moves it back, or forever if it cannot.
     */
    fun keepScreenOn(onDefaultDisplay: Boolean): Boolean = !onDefaultDisplay
}
