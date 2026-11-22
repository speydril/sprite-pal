package app.spritepal.rear

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RearGeometryTest {

    @Test fun fallbackAtReferenceSizeIsThe17Pro() {
        assertEquals(RearGeometry.XIAOMI_17_PRO, RearGeometry.fallback(904, 572))
        assertEquals(296, RearGeometry.XIAOMI_17_PRO.lensRightPx)
        assertEquals(62, RearGeometry.XIAOMI_17_PRO.backBandPx)
        assertEquals(93, RearGeometry.XIAOMI_17_PRO.bottomStripPx)
        assertEquals(97, RearGeometry.XIAOMI_17_PRO.cornerRadiusPx)
    }

    @Test fun fallbackScalesEachAxis() {
        val g = RearGeometry.fallback(1808, 1144) // exactly 2x
        assertEquals(RearGeometry(1808, 1144, 592, 194, 124, 186), g)

        val wide = RearGeometry.fallback(1356, 572) // 1.5x wide, same height
        assertEquals(444, wide.lensRightPx)
        assertEquals(93, wide.backBandPx)
        assertEquals(93, wide.bottomStripPx)
        assertEquals(97, wide.cornerRadiusPx) // corner follows the smaller scale
    }

    @Test fun fallbackForNonsenseSizeIsThe17Pro() {
        assertEquals(RearGeometry.XIAOMI_17_PRO, RearGeometry.fallback(0, 0))
        assertEquals(RearGeometry.XIAOMI_17_PRO, RearGeometry.fallback(-1, 572))
    }

    @Test fun measuredValuesWin() {
        val g = RearGeometry.from(1000, 600, cutoutLeftPx = 310, cornerPx = 80)
        assertEquals(310, g.lensRightPx)
        assertEquals(80, g.cornerRadiusPx)
        assertTrue(g.lensMeasured)
        assertTrue(g.cornerMeasured)
        // No API for these: scaled fallback.
        assertEquals(Math.round(62 * 1000 / 904f), g.backBandPx)
        assertEquals(Math.round(93 * 600 / 572f), g.bottomStripPx)
    }

    @Test fun unreportedOrImplausibleMeasurementsFallBack() {
        val none = RearGeometry.from(904, 572, cutoutLeftPx = null, cornerPx = null)
        assertEquals(RearGeometry.XIAOMI_17_PRO, none)
        val zero = RearGeometry.from(904, 572, cutoutLeftPx = 0, cornerPx = 0)
        assertEquals(296, zero.lensRightPx)
        assertFalse(zero.lensMeasured)
        assertFalse(zero.cornerMeasured)
        val tooWide = RearGeometry.from(904, 572, cutoutLeftPx = 904, cornerPx = null)
        assertEquals(296, tooWide.lensRightPx)
    }
}
