package app.spritepal.rear.host

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import app.spritepal.rear.RearGeometry
import app.spritepal.rear.ShellGesture

/**
 * Holds the page's view and watches every touch on its way to it. Touches go to the page as
 * usual until [SwipeRecognizer] recognises a shell swipe; then the page gets ACTION_CANCEL, the
 * rest of that touch is swallowed and [onGesture] runs. Touches the page claims (see
 * RearPageInstance.claimsTouch) are never looked at.
 */
@SuppressLint("ViewConstructor")
internal class ShellGestureLayout(
    context: Context,
    private val claims: (x: Float, y: Float) -> Boolean,
    private val onGesture: (ShellGesture) -> Unit,
) : FrameLayout(context) {

    private val recognizer = SwipeRecognizer(SwipeThresholds.forDensity(resources.displayMetrics.density))
    private var geometry: RearGeometry? = null
    /** A swipe was recognised: drop events until this touch ends. */
    private var swallowing = false

    /** Shows [view] full-size, replacing whatever page was there. */
    fun show(view: View) {
        removeAllViews()
        addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }

    /** The rear display's reserved strips; null on the main display, where there are none. */
    fun setGeometry(geometry: RearGeometry?) {
        this.geometry = geometry
        updateStartArea()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Moving to another display changes size and density together.
        recognizer.thresholds = SwipeThresholds.forDensity(resources.displayMetrics.density)
        updateStartArea()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (swallowing) {
            if (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) swallowing = false
            return true
        }
        val gesture = when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                recognizer.down(ev.x, ev.y, ev.eventTime, claimedByPage = claims(ev.x, ev.y))
                null
            }
            MotionEvent.ACTION_MOVE -> recognizer.move(ev.x, ev.y, ev.eventTime)
            MotionEvent.ACTION_UP -> recognizer.up(ev.x, ev.y, ev.eventTime)
            else -> { // second finger, cancel
                recognizer.abandon()
                null
            }
        }
        if (gesture == null) return super.dispatchTouchEvent(ev)
        // Take the touch away from the page, so a swipe is not also a tap or drag there.
        val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
        super.dispatchTouchEvent(cancel)
        cancel.recycle()
        swallowing = ev.actionMasked != MotionEvent.ACTION_UP
        onGesture(gesture)
        return true
    }

    private fun updateStartArea() {
        val g = geometry
        recognizer.setStartArea(width, height, g?.backBandPx ?: 0, g?.bottomStripPx ?: 0)
    }
}
