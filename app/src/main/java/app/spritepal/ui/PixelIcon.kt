package app.spritepal.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.floor
import kotlin.math.max

/**
 * Tiny hand-placed pixel glyphs, drawn on whole device pixels so they stay crisp. They give
 * the app its toy feel and avoid pulling in an icon library for a handful of symbols.
 */
class PixelGlyph private constructor(val rows: List<String>) {
    val width = rows.maxOf { it.length }
    val height = rows.size

    companion object {
        private fun of(vararg rows: String) = PixelGlyph(rows.toList())

        val Star = of(
            "...#...",
            "..###..",
            "#######",
            ".#####.",
            "..###..",
            ".##.##.",
            ".#...#.",
        )
        val Check = of(
            "......#",
            ".....##",
            "#...##.",
            "##.##..",
            ".###...",
            "..#....",
        )
        val Back = of(
            "...#...",
            "..##...",
            ".######",
            "#######",
            ".######",
            "..##...",
            "...#...",
        )
        val Search = of(
            ".###...",
            "#...#..",
            "#...#..",
            "#...#..",
            ".###...",
            ".....#.",
            "......#",
        )
        val Recent = of(
            "..###..",
            ".#...#.",
            "#..#..#",
            "#..##.#",
            "#.....#",
            ".#...#.",
            "..###..",
        )
        val Gear = of(
            "....#....",
            ".#.###.#.",
            "..#####..",
            ".##...##.",
            "###...###",
            ".##...##.",
            "..#####..",
            ".#.###.#.",
            "....#....",
        )
        val Wrench = of(
            ".....#..#",
            ".....#..#",
            ".....####",
            "....####.",
            "...###...",
            "..###....",
            ".###.....",
            "###......",
            ".#.......",
        )
        val Pal = of(
            ".#.....#.",
            ".##...##.",
            ".#######.",
            "##.###.##",
            "#########",
            "###...###",
            ".#######.",
            "..#...#..",
        )
    }
}

@Composable
fun PixelIcon(glyph: PixelGlyph, tint: Color, modifier: Modifier = Modifier, size: Dp = 14.dp) {
    Canvas(modifier.size(size)) {
        val cell = max(1f, floor(minOf(this.size.width / glyph.width, this.size.height / glyph.height)))
        val ox = floor((this.size.width - cell * glyph.width) / 2f)
        val oy = floor((this.size.height - cell * glyph.height) / 2f)
        glyph.rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, c ->
                if (c == '#') drawRect(tint, Offset(ox + x * cell, oy + y * cell), Size(cell, cell))
            }
        }
    }
}
