package app.spritepal.stage

/**
 * A small hand-drawn bitmap font for text the scene shows (the clock, the date, counts, plain
 * Latin names): capitals and digits 7 px tall, lower case with 2 px descenders, variable width,
 * 1 px between letters. Drawn into the world at an integer [scale], so one font pixel is a
 * square of scale x scale world pixels and the text sits on the same pixel grid as everything
 * else. Characters it does not have are reported by [covers]; callers render such text another
 * way (the Android host draws arbitrary Unicode itself).
 */
object PixelFont {
    /** Height of capitals and digits, in font pixels. */
    const val CAP = 7
    /** Full line height including descenders. */
    const val ROWS = 9
    const val SPACING = 1

    private class Glyph(val width: Int, val bits: BooleanArray) {
        fun on(x: Int, y: Int) = bits[y * width + x]
    }

    private val glyphs = HashMap<Char, Glyph>()

    private fun g(ch: Char, vararg rows: String) {
        val w = rows.maxOf { it.length }
        val bits = BooleanArray(w * ROWS)
        rows.forEachIndexed { y, row -> row.forEachIndexed { x, c -> if (c == '#') bits[y * w + x] = true } }
        glyphs[ch] = Glyph(w, bits)
    }

    /** Lower-case letters without an ascender start two rows down. */
    private fun lc(ch: Char, vararg rows: String) {
        val w = rows.maxOf { it.length }
        g(ch, ".".repeat(w), ".".repeat(w), *rows)
    }

    init {
        g(' ', "..", "..")
        g('0', ".###.", "#...#", "#..##", "#.#.#", "##..#", "#...#", ".###.")
        g('1', "..#..", ".##..", "..#..", "..#..", "..#..", "..#..", ".###.")
        g('2', ".###.", "#...#", "....#", "...#.", "..#..", ".#...", "#####")
        g('3', ".###.", "#...#", "....#", "..##.", "....#", "#...#", ".###.")
        g('4', "...#.", "..##.", ".#.#.", "#..#.", "#####", "...#.", "...#.")
        g('5', "#####", "#....", "####.", "....#", "....#", "#...#", ".###.")
        g('6', "..##.", ".#...", "#....", "####.", "#...#", "#...#", ".###.")
        g('7', "#####", "....#", "...#.", "..#..", ".#...", ".#...", ".#...")
        g('8', ".###.", "#...#", "#...#", ".###.", "#...#", "#...#", ".###.")
        g('9', ".###.", "#...#", "#...#", ".####", "....#", "...#.", ".##..")

        g('A', ".###.", "#...#", "#...#", "#####", "#...#", "#...#", "#...#")
        g('B', "####.", "#...#", "#...#", "####.", "#...#", "#...#", "####.")
        g('C', ".###.", "#...#", "#....", "#....", "#....", "#...#", ".###.")
        g('D', "####.", "#...#", "#...#", "#...#", "#...#", "#...#", "####.")
        g('E', "#####", "#....", "#....", "####.", "#....", "#....", "#####")
        g('F', "#####", "#....", "#....", "####.", "#....", "#....", "#....")
        g('G', ".###.", "#...#", "#....", "#.###", "#...#", "#...#", ".####")
        g('H', "#...#", "#...#", "#...#", "#####", "#...#", "#...#", "#...#")
        g('I', "###", ".#.", ".#.", ".#.", ".#.", ".#.", "###")
        g('J', "..###", "...#.", "...#.", "...#.", "...#.", "#..#.", ".##..")
        g('K', "#...#", "#..#.", "#.#..", "##...", "#.#..", "#..#.", "#...#")
        g('L', "#....", "#....", "#....", "#....", "#....", "#....", "#####")
        g('M', "#...#", "##.##", "#.#.#", "#.#.#", "#...#", "#...#", "#...#")
        g('N', "#...#", "##..#", "#.#.#", "#..##", "#...#", "#...#", "#...#")
        g('O', ".###.", "#...#", "#...#", "#...#", "#...#", "#...#", ".###.")
        g('P', "####.", "#...#", "#...#", "####.", "#....", "#....", "#....")
        g('Q', ".###.", "#...#", "#...#", "#...#", "#.#.#", "#..#.", ".##.#")
        g('R', "####.", "#...#", "#...#", "####.", "#.#..", "#..#.", "#...#")
        g('S', ".###.", "#...#", "#....", ".###.", "....#", "#...#", ".###.")
        g('T', "#####", "..#..", "..#..", "..#..", "..#..", "..#..", "..#..")
        g('U', "#...#", "#...#", "#...#", "#...#", "#...#", "#...#", ".###.")
        g('V', "#...#", "#...#", "#...#", "#...#", "#...#", ".#.#.", "..#..")
        g('W', "#...#", "#...#", "#...#", "#.#.#", "#.#.#", "##.##", "#...#")
        g('X', "#...#", "#...#", ".#.#.", "..#..", ".#.#.", "#...#", "#...#")
        g('Y', "#...#", "#...#", ".#.#.", "..#..", "..#..", "..#..", "..#..")
        g('Z', "#####", "....#", "...#.", "..#..", ".#...", "#....", "#####")

        lc('a', ".###.", "....#", ".####", "#...#", ".####")
        g('b', "#....", "#....", "####.", "#...#", "#...#", "#...#", "####.")
        lc('c', ".###", "#...", "#...", "#...", ".###")
        g('d', "....#", "....#", ".####", "#...#", "#...#", "#...#", ".####")
        lc('e', ".###.", "#...#", "#####", "#....", ".###.")
        g('f', "..##", ".#..", "###.", ".#..", ".#..", ".#..", ".#..")
        lc('g', ".####", "#...#", "#...#", "#...#", ".####", "....#", ".###.")
        g('h', "#....", "#....", "####.", "#...#", "#...#", "#...#", "#...#")
        g('i', "#", ".", "#", "#", "#", "#", "#")
        g('j', "..#", "...", "..#", "..#", "..#", "..#", "..#", "#.#", ".#.")
        g('k', "#...", "#...", "#..#", "#.#.", "##..", "#.#.", "#..#")
        g('l', "#.", "#.", "#.", "#.", "#.", "#.", ".#")
        lc('m', "##.#.", "#.#.#", "#.#.#", "#.#.#", "#.#.#")
        lc('n', "#.##.", "##..#", "#...#", "#...#", "#...#")
        lc('o', ".###.", "#...#", "#...#", "#...#", ".###.")
        lc('p', "####.", "#...#", "#...#", "#...#", "####.", "#....", "#....")
        lc('q', ".####", "#...#", "#...#", "#...#", ".####", "....#", "....#")
        lc('r', "#.##", "##..", "#...", "#...", "#...")
        lc('s', ".###", "#...", ".##.", "...#", "###.")
        g('t', ".#..", ".#..", "###.", ".#..", ".#..", ".#..", "..##")
        lc('u', "#...#", "#...#", "#...#", "#..##", ".##.#")
        lc('v', "#...#", "#...#", "#...#", ".#.#.", "..#..")
        lc('w', "#...#", "#...#", "#.#.#", "#.#.#", ".#.#.")
        lc('x', "#...#", ".#.#.", "..#..", ".#.#.", "#...#")
        lc('y', "#...#", "#...#", "#...#", "#...#", ".####", "....#", ".###.")
        lc('z', "#####", "...#.", "..#..", ".#...", "#####")

        g(':', ".", ".", "#", ".", ".", "#", ".")
        g('.', ".", ".", ".", ".", ".", ".", "#")
        g(',', "..", "..", "..", "..", "..", ".#", ".#", "#.")
        g('-', "...", "...", "...", "###", "...", "...", "...")
        g('+', "...", "...", ".#.", "###", ".#.", "...", "...")
        g('/', "....#", "....#", "...#.", "..#..", ".#...", "#....", "#....")
        g('!', "#", "#", "#", "#", "#", ".", "#")
        g('?', ".###.", "#...#", "....#", "...#.", "..#..", ".....", "..#..")
        g('\'', "#", "#", ".", ".", ".", ".", ".")
        g('&', ".##..", "#..#.", ".##..", ".#...", "#.#.#", "#..#.", ".##.#")
        g('(', ".#", "#.", "#.", "#.", "#.", "#.", ".#")
        g(')', "#.", ".#", ".#", ".#", ".#", ".#", "#.")
        g('…', ".....", ".....", ".....", ".....", ".....", ".....", "#.#.#")
    }

    /** Every character of [text] is in the font. */
    fun covers(text: String): Boolean = text.all { it in glyphs }

    private fun glyph(c: Char): Glyph? = glyphs[c]

    /** Width of [text] in world pixels at [scale]; unknown characters are skipped. */
    fun width(text: String, scale: Int): Int {
        var w = 0
        var n = 0
        for (c in text) {
            val gl = glyph(c) ?: continue
            w += gl.width
            n++
        }
        return if (n == 0) 0 else (w + SPACING * (n - 1)) * scale
    }

    /** Height of a rendered line at [scale]: capitals only, or with room for descenders. */
    fun height(scale: Int, descenders: Boolean = true): Int = (if (descenders) ROWS else CAP) * scale

    /**
     * The longest start of [text] that fits [maxWidth] at [scale], with an ellipsis when cut.
     * Returns [text] itself when it fits.
     */
    fun fit(text: String, scale: Int, maxWidth: Int): String {
        if (width(text, scale) <= maxWidth) return text
        var end = text.length
        while (end > 0) {
            val candidate = text.substring(0, end).trimEnd() + "…"
            if (width(candidate, scale) <= maxWidth) return candidate
            end--
        }
        return ""
    }

    /**
     * [text] drawn in [color] at [scale] (unknown characters skipped), with [descenders] room
     * below the baseline or capitals only. Null when nothing would show.
     */
    fun render(text: String, scale: Int, color: Int, descenders: Boolean = true): PixelImage? {
        val k = scale.coerceAtLeast(1)
        val w = width(text, k)
        if (w <= 0) return null
        val rows = if (descenders) ROWS else CAP
        val h = rows * k
        val out = IntArray(w * h)
        val c = color or OPAQUE
        var penX = 0
        for (ch in text) {
            val gl = glyph(ch) ?: continue
            for (y in 0 until rows) for (x in 0 until gl.width) {
                if (!gl.on(x, y)) continue
                for (dy in 0 until k) {
                    val row = (y * k + dy) * w
                    for (dx in 0 until k) out[row + penX + x * k + dx] = c
                }
            }
            penX += (gl.width + SPACING) * k
        }
        return PixelImage(w, h, out)
    }
}
