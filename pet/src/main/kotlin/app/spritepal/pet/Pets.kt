package app.spritepal.pet

/** Entry points the rest of the app uses; implementations live beside this file. */
object Pets {
    fun newSim(seed: Long): PetSim = PetSimImpl(seed)

    fun newGestureReader(): GestureReader = TouchGestureReader()
}

/** Pixel-exact sprite deformation. Pixels are ARGB ints, row-major. */
object SpriteWarp {
    /** Measures a sprite. Pixels with alpha 0 are empty. */
    fun analyze(argb: IntArray, width: Int, height: Int): SpriteInfo = Warp.analyze(argb, width, height)

    /**
     * Draws [src] deformed by [pose] into [out] (size [outWidth] x [outHeight]) so that the
     * sprite's foot anchor lands on ([footX], [footY]); footY is the row just below the feet.
     * Only opaque source pixels are written; everything else in [out] is left as it was.
     * Pixels falling outside [out] are clipped.
     */
    fun draw(
        src: IntArray,
        info: SpriteInfo,
        pose: SpritePose,
        out: IntArray,
        outWidth: Int,
        outHeight: Int,
        footX: Int,
        footY: Int,
    ): Unit = Warp.draw(src, info, pose, out, outWidth, outHeight, footX, footY)
}
