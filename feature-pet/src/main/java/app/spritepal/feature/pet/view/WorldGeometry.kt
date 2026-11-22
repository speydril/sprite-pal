package app.spritepal.feature.pet.view

import app.spritepal.pet.PlayArea
import kotlin.math.max

/**
 * Mapping between view pixels and world pixels for one view size and scale. The world is the
 * view divided by [scale], rounded up, so the enlarged world always covers the whole view (the
 * last column/row may be partly cut off at the right/bottom edge). Pure; no Android types.
 */
class WorldGeometry(val viewWidth: Int, val viewHeight: Int, scale: Int) {
    val scale: Int = max(1, scale)
    val worldWidth: Int = max(1, ceilDiv(viewWidth, this.scale))
    val worldHeight: Int = max(1, ceilDiv(viewHeight, this.scale))

    /** Part of the world actually visible (the view may cut the last column/row). */
    val visibleWidth: Float get() = viewWidth.toFloat() / scale

    fun toWorldX(viewX: Float): Float = viewX / scale
    fun toWorldY(viewY: Float): Float = viewY / scale

    /**
     * Where the pet may roam: inside the visible width minus the keep-out strips (in view px)
     * and a small margin, from a little below the top down to [floorY]. If the keep-outs leave
     * too little room they are ignored rather than trapping the pet in a sliver.
     */
    fun playArea(keepOutLeftPx: Int, keepOutRightPx: Int, floorY: Int): PlayArea {
        val visible = visibleWidth
        var left = max(0, keepOutLeftPx).toFloat() / scale + MARGIN
        var right = visible - max(0, keepOutRightPx).toFloat() / scale - MARGIN
        if (right - left < MIN_ROOM) {
            left = MARGIN
            right = visible - MARGIN
            if (right - left < MIN_ROOM) {
                left = 0f
                right = visible
            }
        }
        val ceiling = minOf(CEILING, floorY / 4f)
        return PlayArea(left, right, ceiling, floorY.toFloat())
    }

    override fun equals(other: Any?) = other is WorldGeometry &&
        other.viewWidth == viewWidth && other.viewHeight == viewHeight && other.scale == scale

    override fun hashCode() = (viewWidth * 31 + viewHeight) * 31 + scale

    companion object {
        /** World px kept clear inside the keep-out strips. */
        const val MARGIN = 2f
        /** World px between the top of the view and the highest the pet may go. */
        const val CEILING = 4f
        /** Narrowest play area worth honouring keep-outs for, in world px. */
        const val MIN_ROOM = 48f

        private fun ceilDiv(a: Int, b: Int) = if (a <= 0) 0 else (a + b - 1) / b
    }
}
