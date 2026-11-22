package app.spritepal.stage

/**
 * A tiny hand-drawn bitmap with binary transparency. [argb] is row-major; 0 means empty.
 * Drawn centred on a point.
 */
internal class Stamp(val width: Int, val height: Int, val argb: IntArray) {

    fun draw(out: IntArray, outWidth: Int, outHeight: Int, cx: Int, cy: Int, mirror: Boolean = false) {
        val left = cx - width / 2
        val top = cy - height / 2
        for (sy in 0 until height) {
            val y = top + sy
            if (y < 0 || y >= outHeight) continue
            val row = y * outWidth
            for (sx in 0 until width) {
                val x = left + sx
                if (x < 0 || x >= outWidth) continue
                val c = argb[sy * width + if (mirror) width - 1 - sx else sx]
                if (c != 0) out[row + x] = c
            }
        }
    }

    companion object {
        /**
         * Parses ASCII art. '.' is empty; every other character is looked up in [colors].
         * When [outline] is non-zero the result grows by one pixel on each side and every empty
         * pixel touching a filled one gets that colour, so the stamp reads on any sky. [round]
         * outlines touch 4-way only, which keeps gaps in thin glyphs (Z, anger mark) open.
         */
        fun parse(rows: List<String>, colors: Map<Char, Int>, outline: Int = 0, round: Boolean = false): Stamp {
            val h0 = rows.size
            val w0 = rows.maxOf { it.length }
            val pad = if (outline != 0) 1 else 0
            val w = w0 + 2 * pad
            val h = h0 + 2 * pad
            val px = IntArray(w * h)
            for (y in 0 until h0) for (x in rows[y].indices) {
                val ch = rows[y][x]
                if (ch == '.' || ch == ' ') continue
                val c = colors[ch] ?: error("no colour for '$ch'")
                px[(y + pad) * w + x + pad] = rgb(c)
            }
            if (outline != 0) {
                val filled = px.copyOf()
                for (y in 0 until h) for (x in 0 until w) {
                    if (filled[y * w + x] != 0) continue
                    var touch = false
                    for (dy in -1..1) for (dx in -1..1) {
                        if (round && dx != 0 && dy != 0) continue
                        val nx = x + dx
                        val ny = y + dy
                        if (nx in 0 until w && ny in 0 until h && filled[ny * w + nx] != 0) touch = true
                    }
                    if (touch) px[y * w + x] = rgb(outline)
                }
            }
            return Stamp(w, h, px)
        }
    }
}

/** Every particle bitmap, made once. */
internal object Stamps {
    private fun s(colors: Map<Char, Int>, outline: Int, vararg rows: String) =
        Stamp.parse(rows.toList(), colors, outline)

    private fun r(colors: Map<Char, Int>, outline: Int, vararg rows: String) =
        Stamp.parse(rows.toList(), colors, outline, round = true)

    private val heartColors = mapOf('o' to 0x6e1430, 'r' to 0xff5c8d, 'w' to 0xffe0ea, 'd' to 0xd23a6a)
    val HEART_BIG = s(
        heartColors, 0,
        ".ooo.ooo.",
        "owwrorrro",
        "owrrrrrro",
        "orrrrrrdo",
        ".orrrrdo.",
        "..orrdo..",
        "...odo...",
        "....o....",
    )
    val HEART_SMALL = s(
        heartColors, 0,
        ".oo.oo.",
        "owrorro",
        "orrrrro",
        "orrrrdo",
        ".orrdo.",
        "..odo..",
        "...o...",
    )

    private val zColors = mapOf('w' to 0xeef3ff, 'b' to 0xa9bff0)
    private const val Z_OUTLINE = 0x23305e
    val Z_SMALL = r(zColors, Z_OUTLINE, "wwww", "..w.", ".w..", "bbbb")
    val Z_MID = r(zColors, Z_OUTLINE, "wwwww", "...w.", "..w..", ".w...", "bbbbb")
    val Z_BIG = r(zColors, Z_OUTLINE, "wwwwww", "....ww", "...ww.", "..ww..", ".ww...", "bbbbbb")

    private val starColors = mapOf('y' to 0xffd84a, 'w' to 0xfff6c0, 'd' to 0xe0a030)
    private const val STAR_OUTLINE = 0x5e3c0c
    val STAR_BIG = s(
        starColors, STAR_OUTLINE,
        "...y...",
        "..ywy..",
        "yyywyyy",
        ".yyyyd.",
        "..yyd..",
        ".yy.dd.",
        ".y...d.",
    )
    val STAR_SMALL = s(
        starColors, STAR_OUTLINE,
        "..y..",
        ".ywy.",
        "yyyyy",
        ".yyd.",
        ".y.d.",
    )

    private val sparkColors = mapOf('w' to 0xffffff, 'y' to 0xffd040, 'o' to 0xff7a28)
    val SPARK_BIG = s(
        sparkColors, 0,
        "..o..",
        "..y..",
        "oywyo",
        "..y..",
        "..o..",
    )
    val SPARK_MID = s(sparkColors, 0, ".o.", "oyo", ".o.")
    val SPARK_DOT = s(sparkColors, 0, "o")

    private val dustColors = mapOf('l' to 0xe8dfca, 'm' to 0xc2b398, 's' to 0x938366)
    val DUST_SMALL = s(dustColors, 0, ".l.", "lms")
    val DUST_MID = s(
        dustColors, 0,
        ".ll..",
        "lllml",
        ".mms.",
    )
    val DUST_BIG = s(
        dustColors, 0,
        "..ll.....",
        ".lllll.l.",
        "llllllmll",
        ".mmmmmms.",
    )

    private val angerColors = mapOf('r' to 0xf03a3a, 'd' to 0xa81c2c, 'l' to 0xff8a7a)
    // The comic "vein" mark: four corner brackets pointing at the centre. No outline, so the
    // gaps between the brackets stay open; the darker lower-right edge gives it some depth.
    val ANGER_BIG = s(
        angerColors, 0,
        "..lr.rl..",
        "..rr.rr..",
        "lrrd.drrl",
        "rrdd.ddrr",
        ".........",
        "rrdd.ddrr",
        "lrrd.drrl",
        "..rr.rr..",
        "..lr.rl..",
    )
    val ANGER_SMALL = s(
        angerColors, 0,
        ".lr.rl.",
        "lrd.drl",
        "rdd.ddr",
        ".......",
        "rdd.ddr",
        "lrd.drl",
        ".lr.rl.",
    )

    // "Something new!": a bold exclamation mark, warm yellow with a dark outline.
    private val exclaimColors = mapOf('y' to 0xffd23a, 'w' to 0xfff7cf, 'd' to 0xd99a1c)
    private const val EXCLAIM_OUTLINE = 0x4a2a06
    val EXCLAIM_BIG = s(
        exclaimColors, EXCLAIM_OUTLINE,
        "wy",
        "yy",
        "yy",
        "yy",
        "yd",
        "..",
        "yd",
    )
    val EXCLAIM_SMALL = s(exclaimColors, EXCLAIM_OUTLINE, "w", "y", "y", "d", ".", "d")

    private const val NOTE_OUTLINE = 0x1c2638
    private val noteTeal = mapOf('n' to 0x63e2d2, 'h' to 0xd8fff8)
    private val noteLilac = mapOf('n' to 0xcf9cff, 'h' to 0xf4e6ff)
    private val NOTE_SINGLE = listOf(
        "..h..",
        "..nn.",
        "..n.n",
        "..n..",
        ".nn..",
        "nhn..",
        ".n...",
    )
    private val NOTE_DOUBLE = listOf(
        "..hnnnh",
        "..n...n",
        "..n...n",
        ".nn..nn",
        "nhn.nhn",
        ".n...n.",
    )
    val NOTES = arrayOf(
        Stamp.parse(NOTE_SINGLE, noteTeal, NOTE_OUTLINE),
        Stamp.parse(NOTE_DOUBLE, noteLilac, NOTE_OUTLINE),
        Stamp.parse(NOTE_SINGLE, noteLilac, NOTE_OUTLINE),
        Stamp.parse(NOTE_DOUBLE, noteTeal, NOTE_OUTLINE),
    )
}
