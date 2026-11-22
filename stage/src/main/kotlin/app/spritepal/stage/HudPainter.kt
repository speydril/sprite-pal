package app.spritepal.stage

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws a [Hud] into the stage's pixels. Composites (outlined clock text, a whole bubble, the
 * tray row, button symbols) are built once per distinct content and kept, so a drawn frame only
 * copies pixels; nothing is allocated while the HUD stays the same.
 */
internal class HudPainter(private val width: Int, private val height: Int) {

    // ---- clock
    private var clockKey: Any? = null
    private var timeImg: PixelImage? = null
    private var dateImg: PixelImage? = null
    private var clockBottom = 0

    // ---- bubble, tray
    private var bubbleKey: HudBubble? = null
    private var bubbleImg: PixelImage? = null
    private var bubbleTailX = 0
    private var trayKey: Any? = null
    private var trayImg: PixelImage? = null
    /** First row below the tray as last drawn; the clock's bottom when there is no tray. */
    private var trayBottom = 0
    /** Where the tray was last drawn (drift included); null when it was not. */
    var trayRect: HudRect? = null
        private set

    // ---- strip
    private var stripScale = -1
    private val symbols = HashMap<Long, PixelImage>()
    private var noteOn: PixelImage? = null
    private var noteOff: PixelImage? = null

    /** First world row below the clock as last drawn (where the tray goes); the top margin when there is none. */
    fun clockBottom(layout: HudLayout): Int = if (timeImg == null) layout.top else clockBottom

    // ================================================================= clock (behind the creature)

    fun drawClock(out: IntArray, clock: HudClock?, layout: HudLayout, hour: Int, dx: Int, dy: Int) {
        if (clock == null) {
            timeImg = null
            clockKey = null
            return
        }
        val night = hour >= 20 || hour < 6
        val key = listOf(clock, night, layout.timeScale, layout.dateScale)
        if (key != clockKey) {
            clockKey = key
            val fill = if (night) CLOCK_NIGHT else CLOCK_DAY
            val t = outlineFor(layout.timeScale)
            val time = PixelFont.render(clock.time, layout.timeScale, fill, descenders = false)
            val suffix = if (clock.suffix.isBlank()) null else PixelFont.render(clock.suffix, layout.suffixScale, fill, descenders = false)
            timeImg = (if (time != null && suffix != null) beside(time, suffix, layout.suffixScale * 2) else time)
                ?.let { outlined(it, CLOCK_OUTLINE, t, shadow = t) }
            dateImg = PixelFont.render(clock.date, layout.dateScale, fill, descenders = false)
                ?.let { outlined(it, CLOCK_OUTLINE, outlineFor(layout.dateScale), shadow = outlineFor(layout.dateScale)) }
        }
        val ti = timeImg ?: return
        val di = dateImg
        val p = layout.clockPlacement(ti.width, ti.height, di?.width ?: 0, di?.height ?: 0)
        blit(out, ti, p[0] + dx, p[1] + dy)
        if (di != null) blit(out, di, p[2] + dx, p[3] + dy)
        clockBottom = p[4]
    }

    // ================================================================= overlays (in front)

    /**
     * Bubble, tray and strip. The bubble is placed beside a head whose top is [headTop] at
     * [footX] for a creature [boxW] wide (standing height, so a hop does not shake it).
     */
    fun drawOverlays(out: IntArray, hud: Hud, layout: HudLayout, footX: Int, headTop: Int, boxW: Int, dx: Int, dy: Int) {
        trayBottom = clockBottom(layout)
        trayRect = null
        // On a dense screen the title goes under the clock, above the tray.
        val strip = hud.strip
        if (strip != null && layout.stripTextOnTop) drawTopTitle(out, strip, layout, dx, dy)
        hud.tray?.let { drawTray(out, it, layout, dx, dy) }
        hud.strip?.let { drawStrip(out, it, layout, dx, dy) }
        hud.bubble?.let { drawBubble(out, it, layout, footX, headTop, boxW) }
    }

    private fun drawTray(out: IntArray, tray: HudTray, layout: HudLayout, dx: Int, dy: Int) {
        val key = listOf(tray, layout.trayIconSize, layout.trayMax)
        if (key != trayKey) {
            trayKey = key
            trayImg = buildTray(tray, layout)
        }
        val img = trayImg ?: return
        val y = trayBottom
        blit(out, img, layout.left + dx, y + dy)
        trayRect = HudRect(layout.left + dx, y + dy, layout.left + dx + img.width, y + dy + img.height)
        trayBottom = y + img.height + layout.gap
    }

    private var topTextKey: PixelImage? = null
    private var topTextImg: PixelImage? = null
    private var topNoteScale = -1
    private var topNoteOn: PixelImage? = null
    private var topNoteOff: PixelImage? = null

    /** The now-playing line under the clock: note, then the title outlined like the date. */
    private fun drawTopTitle(out: IntArray, strip: HudStrip, layout: HudLayout, dx: Int, dy: Int) {
        val k = layout.stripTextScale
        if (k != topNoteScale) {
            topNoteScale = k
            val note = scaled(Stamps.NOTES[0], k)
            topNoteOn = note
            topNoteOff = recolored(note, NOTE_PAUSED)
        }
        val text = strip.text
        if (text != topTextKey) {
            topTextKey = text
            topTextImg = text?.let { outlined(it, CLOCK_OUTLINE, outlineFor(k)) }
        }
        val y = trayBottom
        val h = layout.stripTextHeight + 2 * outlineFor(k)
        val note = if (strip.playing) topNoteOn else topNoteOff
        if (note != null) blit(out, note, layout.left + dx, y + (h - note.height) / 2 + dy)
        topTextImg?.let { img ->
            val win = layout.stripText
            blit(out, img, win.left + dx - strip.scroll, y + dy, HudRect(win.left + dx, y + dy, win.right + dx, y + dy + img.height))
        }
        trayBottom = y + h + layout.gap
    }

    private fun buildTray(tray: HudTray, layout: HudLayout): PixelImage? {
        val shown = tray.icons.take(layout.trayMax)
        val more = tray.more + (tray.icons.size - shown.size)
        val side = layout.trayIconSize + 4
        val moreImg = if (more > 0) PixelFont.render("+$more", max(1, (side - 4) / PixelFont.CAP), BUBBLE_INK, descenders = false) else null
        val gap = 2
        // A small chevron after the badges says the row opens (into the list).
        val chevron = if (shown.isEmpty() && moreImg == null) null
        else outlined(artImage(CHEVRON_ART, BUBBLE_FILL, max(1, side / 6)), CLOCK_OUTLINE, 1)
        val badgesW = shown.size * (side + gap) + (moreImg?.let { it.width + 4 + gap } ?: 0) - gap
        val totalW = badgesW + (chevron?.let { gap + 1 + it.width } ?: 0)
        if (badgesW <= 0) return null
        val out = IntArray(totalW * side)
        var x = 0
        for (icon in shown) {
            badge(out, totalW, x, 0, side, side)
            blitInto(out, totalW, side, icon, x + 2 + (layout.trayIconSize - icon.width) / 2, 2 + (layout.trayIconSize - icon.height) / 2)
            x += side + gap
        }
        if (moreImg != null) {
            badge(out, totalW, x, 0, moreImg.width + 4, side)
            blitInto(out, totalW, side, moreImg, x + 2, (side - moreImg.height) / 2)
        }
        if (chevron != null) blitInto(out, totalW, side, chevron, badgesW + gap + 1, (side - chevron.height) / 2)
        return PixelImage(totalW, side, out)
    }

    private fun drawBubble(out: IntArray, bubble: HudBubble, layout: HudLayout, footX: Int, headTop: Int, boxW: Int) {
        if (bubble != bubbleKey) {
            bubbleKey = bubble
            bubbleImg = buildBubble(bubble, layout)
        }
        val img = bubbleImg ?: return
        val right = bubble.side >= 0
        val tipX = footX + (if (right) 1 else -1) * (boxW * 0.2f).roundToInt()
        var x = tipX - bubbleTailX
        var y = headTop - 1 - img.height
        // Not over the clock and tray (they are drawn first, at the top left).
        val ceiling = max(layout.top, trayBottom)
        if (y < ceiling) {
            // No room above the head: beside it instead, as high as allowed.
            y = ceiling
            x = if (right) footX + boxW / 2 + 2 else footX - boxW / 2 - 2 - img.width
        }
        x = x.coerceIn(layout.left, max(layout.left, layout.right - img.width))
        blit(out, img, x, y)
    }

    private fun buildBubble(b: HudBubble, layout: HudLayout): PixelImage {
        val p = max(1, layout.labelScale)
        val icon = b.icon
        val gap = if (icon != null) p + 1 else 0
        val innerW = (icon?.width ?: 0) + gap + b.label.width
        val innerH = max(icon?.height ?: 0, b.label.height)
        val boxW = innerW + 2 * p + 2
        val boxH = innerH + 2 * p + 2
        val tailH = max(3, p + 2)
        val w = boxW
        val h = boxH + tailH
        val out = IntArray(w * h)
        badge(out, w, 0, 0, boxW, boxH)
        var x = 1 + p
        if (icon != null) {
            blitInto(out, w, h, icon, x, 1 + p + (innerH - icon.height) / 2)
            x += icon.width + gap
        }
        blitInto(out, w, h, b.label, x, 1 + p + (innerH - b.label.height) / 2)
        // The tail: a small wedge under the side nearest the creature, its tip pointing at it.
        val right = b.side >= 0
        val base = min(boxW - tailH - 2, 2 + p)
        val tw = tailH + 1
        for (r in 0 until tailH) {
            val span = tw - r // shrinking toward the tip
            for (i in 0 until span) {
                val xx = if (right) base + i else boxW - 1 - base - i
                val yy = boxH - 1 + r
                if (xx !in 0 until w || yy !in 0 until h) continue
                val edge = i == 0 || i == span - 1 || r == tailH - 1
                out[yy * w + xx] = if (edge && r > 0) BUBBLE_INK else if (r == 0 && (i == 0 || i == span - 1)) BUBBLE_INK else BUBBLE_FILL
            }
        }
        bubbleTailX = if (right) base else boxW - 1 - base
        return PixelImage(w, h, out)
    }

    // ================================================================= notification list (on top)

    private var listScale = -1
    private var bellImg: PixelImage? = null
    private var closeImg: PixelImage? = null
    private var closePressedImg: PixelImage? = null
    private var pinImg: PixelImage? = null
    private var countKey = -1
    private var countImg: PixelImage? = null
    /** Row composites by content (slide and shrink excluded), for the rows on show. */
    private val rowImgs = HashMap<HudListRow, PixelImage>()
    private val rowsUsed = HashSet<HudListRow>()

    /**
     * The list over everything else: the frame so far dimmed a step (more as it opens), then
     * the panel, unrolled to [HudList.reveal]. Not drifted: it is only up while touched.
     */
    fun drawList(out: IntArray, list: HudList, layout: HudLayout) {
        val reveal = list.reveal.coerceIn(0, HudList.FULL)
        if (reveal == 0) return
        dimFrame(out, 256 - (256 - LIST_DIM) * reveal / HudList.FULL)
        if (layout.listTitleScale != listScale) prepareListArt(layout)

        val content = list.contentHeight(layout)
        val panel = layout.listPanel(content)
        val shownBottom = panel.top + max(3, (panel.height.toLong() * reveal / HudList.FULL).toInt())
        val clip = HudRect(panel.left, panel.top, panel.right, min(panel.bottom, shownBottom))

        // Shadow, then the light panel with its dark rim (corners cut like the badges').
        fillRect(out, HudRect(clip.left + 1, clip.top + 1, clip.right + 1, clip.bottom + 1), LIST_SHADOW, cut = true)
        panelBox(out, clip)

        // Header: bell and count on the left, the close mark on the right, a rule under it.
        val header = layout.listHeader(panel)
        val inner = HudRect(clip.left + 1, clip.top + 1, clip.right - 1, clip.bottom - 1)
        val k = layout.listTitleScale
        val pad = layout.listPad
        val bell = bellImg!!
        val midY = header.top + header.height / 2
        blit(out, bell, header.left + pad + 1, midY - bell.height / 2, inner)
        if (list.count != countKey) {
            countKey = list.count
            countImg = PixelFont.render(list.count.toString(), k, BUBBLE_INK, descenders = false)
        }
        countImg?.let { blit(out, it, header.left + pad + 1 + bell.width + k + 1, midY - it.height / 2, inner) }
        val close = if (list.closePressed) closePressedImg!! else closeImg!!
        blit(out, close, header.right - pad - 1 - close.width, midY - close.height / 2, inner)
        hline(out, header.left + 2, header.right - 2, header.bottom - 1, LIST_RULE, inner)

        // Rows, clipped to the viewport.
        val vp = layout.listViewport(panel)
        val view = HudRect(vp.left, vp.top, vp.right, min(vp.bottom, inner.bottom))
        if (view.height <= 0) return
        val rowH = layout.listRowHeight
        var y = vp.top - list.scroll
        rowsUsed.clear()
        for ((i, row) in list.rows.withIndex()) {
            val h = max(0, rowH - row.shrink)
            if (h == 0) continue
            if (y + h > view.top && y < view.bottom) {
                val key = if (row.slide == 0 && row.shrink == 0) row else row.copy(slide = 0, shrink = 0)
                rowsUsed += key
                val img = rowImgs.getOrPut(key) { buildRow(key, layout, vp.width) }
                val band = HudRect(view.left, max(view.top, y), view.right, min(view.bottom, y + h))
                if (row.slide != 0) {
                    // Swiped: a darker trail where it was, the row lifted as a card.
                    fillRect(out, band, LIST_TRAIL)
                    val card = HudRect(max(band.left, vp.left + row.slide), band.top, min(band.right, vp.right + row.slide), band.bottom)
                    if (card.width > 0) fillRect(out, card, BUBBLE_FILL)
                    vline(out, vp.left + row.slide, band.top, band.bottom, LIST_RULE, band)
                    vline(out, vp.right - 1 + row.slide, band.top, band.bottom, LIST_RULE, band)
                }
                blit(out, img, vp.left + row.slide, y + (h - rowH) / 2, band)
                if (i < list.rows.size - 1 && row.slide == 0) hline(out, vp.left + pad, vp.right - pad - layout.listBarWidth, y + h - 1, LIST_RULE, band)
            }
            y += h
        }
        if (rowImgs.size > rowsUsed.size + 16) rowImgs.keys.retainAll(rowsUsed)

        // Scroll bar when there is more than shows.
        val maxScroll = layout.listMaxScroll(content)
        if (maxScroll > 0) {
            val bw = layout.listBarWidth
            val trackH = vp.height - 2
            val thumbH = max(3 * bw, trackH * vp.height / max(1, content))
            val thumbY = vp.top + 1 + (trackH - thumbH) * list.scroll.coerceIn(0, maxScroll) / maxScroll
            fillRect(out, HudRect(vp.right - bw - 1, thumbY, vp.right - 1, thumbY + thumbH), LIST_BAR, clip = view)
        }
    }

    private fun prepareListArt(layout: HudLayout) {
        val k = layout.listTitleScale
        listScale = k
        rowImgs.clear()
        countKey = -1
        bellImg = artImage(BELL_ART, BUBBLE_INK, k)
        val x = artImage(CLOSE_ART, BUBBLE_INK, k)
        val side = x.width + 2 * (k + 1) + 2
        fun closeBox(pressed: Boolean): PixelImage {
            val px = IntArray(side * side)
            if (pressed) {
                for (yy in 0 until side) for (xx in 0 until side) {
                    val corner = (xx == 0 || xx == side - 1) && (yy == 0 || yy == side - 1)
                    if (!corner) px[yy * side + xx] = BUBBLE_INK
                }
                blitInto(px, side, side, artImage(CLOSE_ART, BUBBLE_FILL, k), (side - x.width) / 2, (side - x.height) / 2)
            } else {
                badge(px, side, 0, 0, side, side)
                blitInto(px, side, side, x, (side - x.width) / 2, (side - x.height) / 2)
            }
            return PixelImage(side, side, px)
        }
        closeImg = closeBox(false)
        closePressedImg = closeBox(true)
        pinImg = artImage(PIN_ART, HudColors.LIST_QUIET, layout.listSmallScale)
    }

    /** A row's content on transparent: icon, app name and age, then the title (and a pin). */
    private fun buildRow(row: HudListRow, layout: HudLayout, w: Int): PixelImage {
        val h = layout.listRowHeight
        val out = IntArray(w * h)
        val pad = layout.listPad
        row.icon?.let { blitInto(out, w, h, it, pad + (layout.listIconSize - it.width) / 2, (h - it.height) / 2) }
        val small = PixelFont.ROWS * layout.listSmallScale
        val lineGap = 1
        val textH = small + lineGap + layout.labelHeight
        val y1 = (h - textH) / 2
        val y2 = y1 + small + lineGap
        val right = w - pad - layout.listBarWidth - 1
        row.age?.let { blitInto(out, w, h, it, right - it.width, y1 + (small - it.height) / 2) }
        row.app?.let { blitInto(out, w, h, it, layout.listTextLeft, y1 + (small - it.height) / 2) }
        row.title?.let { blitInto(out, w, h, it, layout.listTextLeft, y2 + (layout.labelHeight - it.height) / 2) }
        if (!row.clearable) pinImg?.let { blitInto(out, w, h, it, right - it.width, y2 + (layout.labelHeight - it.height) / 2) }
        return PixelImage(w, h, out)
    }

    private fun panelBox(out: IntArray, r: HudRect) {
        for (yy in max(0, r.top) until min(height, r.bottom)) for (xx in max(0, r.left) until min(width, r.right)) {
            val ex = xx == r.left || xx == r.right - 1
            val ey = yy == r.top || yy == r.bottom - 1
            val c = when {
                ex && ey -> continue
                ex || ey -> BUBBLE_INK
                (xx == r.left + 1 || xx == r.right - 2) && (yy == r.top + 1 || yy == r.bottom - 2) -> BUBBLE_INK
                else -> BUBBLE_FILL
            }
            out[yy * width + xx] = c
        }
    }

    /** Darkens every pixel to [k]/256, keeping a slight blue so night stays night. */
    private fun dimFrame(out: IntArray, k: Int) {
        if (k >= 256) return
        val kb = min(256, k + 12)
        for (i in out.indices) {
            val c = out[i]
            out[i] = OPAQUE or (((red(c) * k) shr 8) shl 16) or (((green(c) * k) shr 8) shl 8) or ((blue(c) * kb) shr 8)
        }
    }

    private fun fillRect(out: IntArray, r: HudRect, color: Int, cut: Boolean = false, clip: HudRect? = null) {
        val l = max(max(0, r.left), clip?.left ?: 0)
        val t = max(max(0, r.top), clip?.top ?: 0)
        val rr = min(min(width, r.right), clip?.right ?: width)
        val b = min(min(height, r.bottom), clip?.bottom ?: height)
        for (yy in t until b) for (xx in l until rr) {
            if (cut && (xx == r.left || xx == r.right - 1) && (yy == r.top || yy == r.bottom - 1)) continue
            out[yy * width + xx] = color
        }
    }

    private fun hline(out: IntArray, x0: Int, x1: Int, y: Int, color: Int, clip: HudRect) {
        if (y < max(0, clip.top) || y >= min(height, clip.bottom)) return
        for (x in max(x0, max(0, clip.left)) until min(x1, min(width, clip.right))) out[y * width + x] = color
    }

    private fun vline(out: IntArray, x: Int, y0: Int, y1: Int, color: Int, clip: HudRect) {
        if (x < max(0, clip.left) || x >= min(width, clip.right)) return
        for (y in max(y0, max(0, clip.top)) until min(y1, min(height, clip.bottom))) out[y * width + x] = color
    }

    private fun drawStrip(out: IntArray, strip: HudStrip, layout: HudLayout, dx: Int, dy: Int) {
        if (layout.stripScale != stripScale) {
            stripScale = layout.stripScale
            symbols.clear()
            val note = scaled(Stamps.NOTES[0], stripScale)
            noteOn = note
            noteOff = recolored(note, NOTE_PAUSED)
        }
        val band = layout.stripBand
        val l = band.left + dx
        val t = band.top + dy
        val r = band.right + dx
        val b = band.bottom + dy
        // The band: dark panel, light rim, corners cut by a pixel.
        for (y in max(0, t) until min(height, b)) {
            for (x in max(0, l) until min(width, r)) {
                val edgeX = x == l || x == r - 1
                val edgeY = y == t || y == b - 1
                if (edgeX && edgeY) continue
                out[y * width + x] = if (edgeX || edgeY) STRIP_RIM else STRIP_FILL
            }
        }
        val note = if (strip.playing) noteOn else noteOff
        if (note != null && !layout.stripTextOnTop) blit(out, note, l + layout.stripPad + 1, t + (band.height - note.height) / 2)
        if (!layout.stripTextOnTop) strip.text?.let { text ->
            val win = layout.stripText
            // Centred on the window's middle; text drawn by the host may be a little taller.
            val ty = win.top + (win.height - text.height) / 2
            blit(out, text, win.left + dx - strip.scroll, ty + dy, HudRect(win.left + dx, band.top + 1 + dy, win.right + dx, band.bottom - 1 + dy))
        }
        for (button in HudButton.entries) {
            val box = layout.buttonBox(button)
            val pressed = strip.pressed == button
            val enabled = button in strip.enabled
            if (pressed) {
                val pad = layout.stripPad
                fillRounded(out, box.left - pad + dx, box.top - pad + dy, box.width + 2 * pad, box.height + 2 * pad, BUTTON_PRESSED_BG)
            }
            val ink = when {
                pressed -> STRIP_FILL
                enabled -> BUTTON_INK
                else -> BUTTON_DISABLED
            }
            val sym = symbol(button, strip.playing, ink)
            blit(out, sym, box.left + (box.width - sym.width) / 2 + dx, box.top + (box.height - sym.height) / 2 + dy)
        }
    }

    private fun symbol(button: HudButton, playing: Boolean, ink: Int): PixelImage {
        val art = when (button) {
            HudButton.PREVIOUS -> PREV_ART
            HudButton.NEXT -> NEXT_ART
            HudButton.PLAY_PAUSE -> if (playing) PAUSE_ART else PLAY_ART
        }
        val key = (art.hashCode().toLong() shl 32) or (ink.toLong() and 0xFFFFFFFFL)
        return symbols.getOrPut(key) { artImage(art, ink, stripScale) }
    }

    // ================================================================= pixel helpers

    private fun blit(out: IntArray, img: PixelImage, x: Int, y: Int, clip: HudRect? = null) {
        val cl = max(clip?.left ?: 0, 0)
        val ct = max(clip?.top ?: 0, 0)
        val cr = min(clip?.right ?: width, width)
        val cb = min(clip?.bottom ?: height, height)
        val src = img.argb
        for (sy in 0 until img.height) {
            val oy = y + sy
            if (oy < ct || oy >= cb) continue
            val row = oy * width
            val srow = sy * img.width
            for (sx in 0 until img.width) {
                val ox = x + sx
                if (ox < cl || ox >= cr) continue
                val c = src[srow + sx]
                if (c != 0) out[row + ox] = c
            }
        }
    }

    private fun fillRounded(out: IntArray, x: Int, y: Int, w: Int, h: Int, color: Int) {
        for (yy in max(0, y) until min(height, y + h)) for (xx in max(0, x) until min(width, x + w)) {
            val corner = (xx == x || xx == x + w - 1) && (yy == y || yy == y + h - 1)
            if (!corner) out[yy * width + xx] = color
        }
    }

    companion object {
        private val CLOCK_DAY = rgb(0xffffff)
        private val CLOCK_NIGHT = rgb(0xd9e1ff)
        private val CLOCK_OUTLINE = rgb(0x1a2033)

        val BUBBLE_INK = HudColors.INK
        val BUBBLE_FILL = rgb(0xfffcf2)

        private val STRIP_FILL = rgb(0x1b1f33)
        private val STRIP_RIM = rgb(0x4d5678)
        val STRIP_TEXT = HudColors.STRIP_TITLE
        val STRIP_TEXT_DIM = HudColors.STRIP_ARTIST
        private val BUTTON_INK = rgb(0xf3f5ff)
        private val BUTTON_DISABLED = rgb(0x596182)
        private val BUTTON_PRESSED_BG = rgb(0xf3f5ff)
        private val NOTE_PAUSED = rgb(0x7d86a8)

        private val PREV_ART = listOf("#....#", "#...##", "#..###", "#.####", "#..###", "#...##", "#....#")
        private val NEXT_ART = PREV_ART.map { it.reversed() }
        private val PLAY_ART = listOf("##...", "###..", "####.", "#####", "####.", "###..", "##...")
        private val PAUSE_ART = listOf("##.##", "##.##", "##.##", "##.##", "##.##", "##.##", "##.##")
        private val CHEVRON_ART = listOf("#...#", "##.##", ".###.", "..#..")
        private val BELL_ART = listOf("..#..", ".###.", "#####", "#####", "#####", "#####", "..#..")
        private val CLOSE_ART = listOf("#...#", ".#.#.", "..#..", ".#.#.", "#...#")
        private val PIN_ART = listOf(".###.", ".###.", ".###.", "#####", "..#..", "..#..", "..#..")

        /** The scene behind the open list, as a share of 256. */
        private const val LIST_DIM = 140
        private val LIST_SHADOW = rgb(0x0d1020)
        private val LIST_RULE = rgb(0xd8d0bf)
        private val LIST_TRAIL = rgb(0xe3d9c6)
        private val LIST_BAR = rgb(0xa8a0b8)

        /** Outline thickness for text at font scale [k]: one world pixel, two for the biggest. */
        fun outlineFor(k: Int) = max(1, (k + 1) / 3)

        fun artImage(rows: List<String>, ink: Int, k: Int): PixelImage {
            val w = rows.maxOf { it.length } * k
            val h = rows.size * k
            val px = IntArray(w * h)
            rows.forEachIndexed { y, row ->
                row.forEachIndexed { x, c ->
                    if (c == '#') for (dy in 0 until k) for (dx in 0 until k) px[(y * k + dy) * w + x * k + dx] = ink
                }
            }
            return PixelImage(w, h, px)
        }

        /** [img] with an outline [t] pixels thick all round and a drop shadow [shadow] pixels lower. */
        fun outlined(img: PixelImage, outline: Int, t: Int, shadow: Int = 0): PixelImage {
            val w = img.width + 2 * t
            val h = img.height + 2 * t + shadow
            val out = IntArray(w * h)
            val src = img.argb
            for (y in 0 until img.height) for (x in 0 until img.width) {
                if (src[y * img.width + x] == 0) continue
                for (oy in -t..t + shadow) for (ox in -t..t) {
                    // Round the outline's corners for thicker outlines.
                    if (t > 1 && kotlin.math.abs(ox) == t && (oy == -t || oy == t + shadow)) continue
                    out[(y + t + oy) * w + x + t + ox] = outline
                }
            }
            for (y in 0 until img.height) for (x in 0 until img.width) {
                val c = src[y * img.width + x]
                if (c != 0) out[(y + t) * w + x + t] = c
            }
            return PixelImage(w, h, out)
        }

        /** [a] then [b] after [gap] pixels, bottoms aligned. */
        fun beside(a: PixelImage, b: PixelImage, gap: Int): PixelImage {
            val w = a.width + gap + b.width
            val h = max(a.height, b.height)
            val out = IntArray(w * h)
            blitInto(out, w, h, a, 0, h - a.height)
            blitInto(out, w, h, b, a.width + gap, h - b.height)
            return PixelImage(w, h, out)
        }

        fun blitInto(out: IntArray, w: Int, h: Int, img: PixelImage, x: Int, y: Int) {
            for (sy in 0 until img.height) {
                val oy = y + sy
                if (oy !in 0 until h) continue
                for (sx in 0 until img.width) {
                    val ox = x + sx
                    if (ox !in 0 until w) continue
                    val c = img.argb[sy * img.width + sx]
                    if (c != 0) out[oy * w + ox] = c
                }
            }
        }

        /** A light rounded box with a dark rim, as bubbles and tray badges are. */
        fun badge(out: IntArray, stride: Int, x: Int, y: Int, w: Int, h: Int) {
            for (yy in 0 until h) for (xx in 0 until w) {
                val edgeX = xx == 0 || xx == w - 1
                val edgeY = yy == 0 || yy == h - 1
                val c = when {
                    edgeX && edgeY -> continue
                    edgeX || edgeY -> BUBBLE_INK
                    // Corners rounded by one more pixel inside the rim.
                    (xx == 1 || xx == w - 2) && (yy == 1 || yy == h - 2) -> BUBBLE_INK
                    else -> BUBBLE_FILL
                }
                out[(y + yy) * stride + x + xx] = c
            }
        }

        fun scaled(st: Stamp, k: Int): PixelImage {
            val w = st.width * k
            val h = st.height * k
            val px = IntArray(w * h)
            for (y in 0 until h) for (x in 0 until w) px[y * w + x] = st.argb[(y / k) * st.width + x / k]
            return PixelImage(w, h, px)
        }

        fun recolored(img: PixelImage, color: Int): PixelImage {
            // Keep the outline (the darkest colour) dark, everything else in [color].
            var darkest = 0
            var darkLum = Int.MAX_VALUE
            for (c in img.argb) if (c != 0) {
                val lum = red(c) + green(c) + blue(c)
                if (lum < darkLum) { darkLum = lum; darkest = c }
            }
            return PixelImage(img.width, img.height, IntArray(img.argb.size) { i ->
                val c = img.argb[i]
                if (c == 0) 0 else if (c == darkest) c else color
            })
        }
    }
}
