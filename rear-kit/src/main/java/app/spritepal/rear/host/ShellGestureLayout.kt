package app.spritepal.rear.host

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import app.spritepal.rear.RearGeometry
import app.spritepal.rear.ShellGesture

/**
 * Holds the page's view and watches every touch on its way to it. Touches go to the page as
 * usual until [SwipeRecognizer] recognises a shell swipe; then the page gets ACTION_CANCEL, the
 * rest of that touch is swallowed and [onGesture] runs. Touches the page claims (see
 * RearPageInstance.claimsTouch) count only as a decisive flick; touches it claims exclusively
 * (RearPageInstance.claimsTouchExclusively) never count.
 */
@SuppressLint("ViewConstructor")
internal class ShellGestureLayout(
    context: Context,
    private val claims: (x: Float, y: Float) -> Boolean,
    private val claimsExclusively: (x: Float, y: Float) -> Boolean,
    /** Returns true when the gesture set something off (then the page slides out of the way). */
    private val onGesture: (ShellGesture) -> Boolean,
) : FrameLayout(context) {

    private val recognizer = SwipeRecognizer(SwipeThresholds.forDensity(resources.displayMetrics.density))
    private var geometry: RearGeometry? = null
    /** A swipe was recognised: drop events until this touch ends. */
    private var swallowing = false

    /** -1 or +1 while the page is slid out to the left or right; 0 while it is in place. */
    private var slidOut = 0
    private val slideBack = Runnable { slideIn() }

    init {
        setBackgroundColor(Color.BLACK)
    }

    /**
     * The page follows the finger off the screen, so whatever the action brings up (a camera)
     * appears from the side the swipe uncovered. It comes back the same way when this window is
     * in front again, or by itself after [RETURN_AFTER_MS] if nothing took its place.
     */
    private fun slideOut(gesture: ShellGesture) {
        val page = getChildAt(0) ?: return
        slidOut = if (gesture == ShellGesture.SWIPE_LEFT) -1 else 1
        removeCallbacks(slideBack)
        page.animate().cancel()
        page.animate().translationX(slidOut * width.toFloat()).setDuration(SLIDE_MS)
            .setInterpolator(DecelerateInterpolator())
            .withEndAction { postDelayed(slideBack, RETURN_AFTER_MS) }
            .start()
    }

    private fun slideIn() {
        removeCallbacks(slideBack)
        if (slidOut == 0) return
        slidOut = 0
        val page = getChildAt(0) ?: return
        page.animate().cancel()
        page.animate().translationX(0f).setDuration(SLIDE_MS).setInterpolator(DecelerateInterpolator()).start()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        // Something came up over the panel: stay out of the way until it leaves.
        if (hasWindowFocus) slideIn() else removeCallbacks(slideBack)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(slideBack)
        super.onDetachedFromWindow()
    }

    /** Shows [view] full-size, replacing whatever page was there. */
    fun show(view: View) {
        removeCallbacks(slideBack)
        slidOut = 0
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
                val exclusive = claimsExclusively(ev.x, ev.y)
                recognizer.down(ev.x, ev.y, ev.eventTime, claimedByPage = exclusive || claims(ev.x, ev.y), exclusive = exclusive)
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
        if (onGesture(gesture)) slideOut(gesture)
        return true
    }

    private fun updateStartArea() {
        val g = geometry
        recognizer.setStartArea(width, height, g?.backBandPx ?: 0, g?.bottomStripPx ?: 0)
    }

    private companion object {
        const val SLIDE_MS = 180L
        /** How long the page stays away when nothing came up in its place. */
        const val RETURN_AFTER_MS = 1200L
    }
}
