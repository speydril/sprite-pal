package app.spritepal.rear.host

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import app.spritepal.rear.RearGlass
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * The frosted glass of the host layer (see RearGlass for the material itself):
 *  - PageFrame holds the page. Under an open sheet it frosts the whole page (blur and dim on its
 *    own RenderNode, eased in with the sheet's progress); while a GlassFrame is up it records the
 *    page into a RenderNode the frames can draw again, blurred, behind themselves.
 *  - GlassFrame is a small frosted pane over the sharp page (the peek card, a handle): the page
 *    behind just its own bounds, blurred and darkened, a veil and a hairline edge.
 * Neither does anything while nothing is covered and no frame is up: no effect on the page, no
 * extra recording.
 */

/** The colour part of frosting: [amount] 0 leaves colours alone, 1 is the full darkening. */
internal fun frostMatrix(amount: Float): ColorMatrix {
    val a = amount.coerceIn(0f, 1f)
    val saturation = 1f + a * (RearGlass.BACKDROP_SATURATION - 1f)
    val brightness = 1f - a * (1f - RearGlass.BACKDROP_BRIGHTNESS)
    return ColorMatrix().apply {
        setSaturation(saturation)
        postConcat(ColorMatrix().apply { setScale(brightness, brightness, brightness, 1f) })
    }
}

/** Blur [radiusPx] then darken by [amount]; null for nothing at all. */
internal fun frostEffect(amount: Float, radiusPx: Float): RenderEffect? {
    if (amount <= 0f) return null
    val color = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(frostMatrix(amount)))
    if (radiusPx < 0.5f) return color
    return RenderEffect.createChainEffect(color, RenderEffect.createBlurEffect(radiusPx, radiusPx, Shader.TileMode.CLAMP))
}

/** Holds the page's view; frosts it under a sheet and lends it to [GlassFrame]s. */
@SuppressLint("ViewConstructor")
internal class PageFrame(context: Context) : FrameLayout(context) {
    /** The page as last drawn, while any frame needs it. */
    val contentNode = RenderNode("rear-page")
    private val frames = ArrayList<GlassFrame>(2)

    // The frosting under a sheet, by step: an animation reuses them instead of making new ones each frame.
    private val coverEffects = arrayOfNulls<RenderEffect>(COVER_STEPS + 1)
    private var coverBlurPx = -1f
    private var coverStep = 0

    /**
     * How much an open sheet covers the page, 0 (not at all: no effect, nothing extra drawn) to
     * 1 (fully frosted); [blurPx] at full.
     */
    fun setCover(amount: Float, blurPx: Float) {
        if (blurPx != coverBlurPx) {
            coverEffects.fill(null)
            coverBlurPx = blurPx
        }
        val step = (amount.coerceIn(0f, 1f) * COVER_STEPS).roundToInt()
        if (step == coverStep) return
        coverStep = step
        if (step == 0) {
            setRenderEffect(null)
            return
        }
        val effect = coverEffects[step] ?: frostEffect(step / COVER_STEPS.toFloat(), blurPx * step / COVER_STEPS)
            .also { coverEffects[step] = it }
        setRenderEffect(effect)
    }

    fun attach(frame: GlassFrame) {
        if (frame in frames) return
        frames += frame
        if (frames.size == 1) invalidate() // start recording into the node
    }

    fun detach(frame: GlassFrame) {
        if (frames.remove(frame) && frames.isEmpty()) invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (frames.isEmpty() || !canvas.isHardwareAccelerated || width <= 0 || height <= 0) {
            super.dispatchDraw(canvas)
            return
        }
        contentNode.setPosition(0, 0, width, height)
        val rc = contentNode.beginRecording(width, height)
        try {
            super.dispatchDraw(rc)
        } finally {
            contentNode.endRecording()
        }
        canvas.drawRenderNode(contentNode)
    }

    override fun onDescendantInvalidated(child: View, target: View) {
        super.onDescendantInvalidated(child, target)
        // The page drew something new: the frames show it, blurred, in the same frame.
        for (i in frames.indices) frames[i].invalidate()
    }

    private companion object {
        const val COVER_STEPS = 32
    }
}

/**
 * A frosted pane over the sharp page: the page behind its bounds blurred and darkened
 * ([frostEffect]), [RearGlass.VEIL] over it, a hairline edge, rounded by [cornerRadius]. Its
 * children (a sheet's peek or handle content) draw on top.
 */
@SuppressLint("ViewConstructor")
internal class GlassFrame(context: Context, private val page: PageFrame) : FrameLayout(context) {
    var cornerRadius = 0f
        set(v) {
            if (v == field) return
            field = v
            invalidateOutline()
            invalidate()
        }

    /** Fully rounded ends (a pill), whatever its height; else [cornerRadius]. */
    var pill = false
        set(v) {
            if (v == field) return
            field = v
            invalidateOutline()
            invalidate()
        }

    private val radius: Float get() = if (pill) height / 2f else cornerRadius

    var blurPx = 0f
        set(v) {
            if (v == field) return
            field = v
            effect = null
            invalidate()
        }

    private val backdrop = RenderNode("rear-glass")
    private var effect: RenderEffect? = null
    private val veil = Paint().apply { color = RearGlass.VEIL }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = max(1f, resources.displayMetrics.density * 0.75f)
    }
    private var edgeShaderHeight = -1

    init {
        setWillNotDraw(false)
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, radius)
            }
        }
        clipToOutline = true
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        page.attach(this)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (pill) invalidateOutline()
    }

    override fun onDetachedFromWindow() {
        page.detach(this)
        super.onDetachedFromWindow()
    }

    override fun dispatchDraw(canvas: Canvas) {
        val w = width
        val h = height
        if (w > 0 && h > 0) {
            drawBackdrop(canvas, w, h)
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), veil)
            if (edgeShaderHeight != h) {
                edgeShaderHeight = h
                edge.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), RearGlass.HAIRLINE_TOP, RearGlass.HAIRLINE_BOTTOM, Shader.TileMode.CLAMP)
            }
            val i = edge.strokeWidth / 2f
            val r = max(0f, radius - i)
            canvas.drawRoundRect(i, i, w - i, h - i, r, r, edge)
        }
        super.dispatchDraw(canvas)
    }

    private fun drawBackdrop(canvas: Canvas, w: Int, h: Int) {
        if (!canvas.isHardwareAccelerated) return
        // A margin as wide as the blur, so the edges blur what really lies beyond them.
        val pad = ceil(blurPx).toInt()
        val ox = left + translationX - page.left - page.translationX
        val oy = top + translationY - page.top - page.translationY
        backdrop.setPosition(0, 0, w + 2 * pad, h + 2 * pad)
        val rc = backdrop.beginRecording()
        try {
            rc.translate(pad - ox, pad - oy)
            rc.drawRenderNode(page.contentNode)
        } finally {
            backdrop.endRecording()
        }
        val e = effect ?: frostEffect(1f, blurPx).also { effect = it }
        backdrop.setRenderEffect(e)
        canvas.save()
        canvas.translate(-pad.toFloat(), -pad.toFloat())
        canvas.drawRenderNode(backdrop)
        canvas.restore()
    }
}
