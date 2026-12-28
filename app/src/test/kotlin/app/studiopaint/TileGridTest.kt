// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import app.studiopaint.canvas.FloodFill
import app.studiopaint.canvas.TileGrid
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TileGridTest {
    @Test fun keyRoundTrips() {
        for ((x, y) in listOf(0 to 0, 5 to 0, 0 to 7, 123 to 456, 40000 to 40000)) {
            val k = TileGrid.key(x, y)
            assertEquals(x, TileGrid.tx(k)); assertEquals(y, TileGrid.ty(k))
        }
    }

    @Test fun keysAreDistinct() {
        val keys = HashSet<Long>()
        for (y in 0 until 20) for (x in 0 until 20) keys += TileGrid.key(x, y)
        assertEquals(400, keys.size)
    }

    @Test fun countRoundsUp() {
        assertEquals(1, TileGrid.count(1)); assertEquals(1, TileGrid.count(256))
        assertEquals(2, TileGrid.count(257)); assertEquals(5, TileGrid.count(1200))
    }

    @Test fun rangeInsideOneTile() {
        assertArrayEquals(intArrayOf(0, 0, 0, 0), TileGrid.range(10f, 10f, 100f, 100f, 1000, 1000))
    }

    @Test fun rangeAcrossTilesAndClamped() {
        assertArrayEquals(intArrayOf(0, 0, 1, 1), TileGrid.range(200f, 200f, 300f, 300f, 1000, 1000))
        // a rectangle hanging over the left/top/bottom/right edges is clamped to the surface
        assertArrayEquals(intArrayOf(0, 0, 3, 3), TileGrid.range(-50f, -50f, 5000f, 5000f, 1000, 1000))
    }

    @Test fun rangeOutsideIsNull() {
        assertNull(TileGrid.range(-300f, 10f, -10f, 20f, 1000, 1000))
        assertNull(TileGrid.range(2000f, 10f, 2100f, 20f, 1000, 1000))
    }
}

class FloodFillTest {
    // 7x5 grid with a closed box of barriers in columns 2..4, rows 1..3 (inside is the single cell (3,2))
    private val w = 7; private val h = 5
    private fun grid(): BooleanArray {
        val b = BooleanArray(w * h)
        for (x in 2..4) for (y in 1..3) if (x == 2 || x == 4 || y == 1 || y == 3) b[y * w + x] = true
        return b
    }
    @org.junit.Test fun fillStaysInsideAClosedShape() {
        val m = FloodFill.region(grid(), w, h, 3, 2)!!
        org.junit.Assert.assertEquals(1, m.count { it }); org.junit.Assert.assertTrue(m[2 * w + 3])
    }
    @org.junit.Test fun fillOutsideDoesNotEnterTheShape() {
        val m = FloodFill.region(grid(), w, h, 0, 0)!!
        org.junit.Assert.assertFalse(m[2 * w + 3]); org.junit.Assert.assertEquals(w * h - 9, m.count { it })
    }
    @org.junit.Test fun startOnABarrierOrOutsideGivesNull() {
        org.junit.Assert.assertNull(FloodFill.region(grid(), w, h, 2, 2)); org.junit.Assert.assertNull(FloodFill.region(grid(), w, h, -1, 0))
    }
    @org.junit.Test fun underLinesCoversTheNeighbouringBarrier() {
        val b = grid(); val m = FloodFill.region(b, w, h, 3, 2)!!
        val g = FloodFill.underLines(m, b, w, h, 1)
        org.junit.Assert.assertTrue(g[2 * w + 2] && g[2 * w + 4] && g[1 * w + 3] && g[3 * w + 3])
        org.junit.Assert.assertFalse(g[1 * w + 2])     // the corner is not 4-adjacent
        org.junit.Assert.assertFalse(g[0])
    }
}

class ColourSimilarityTest {
    @org.junit.Test fun closeColoursMatchAndFarOnesDoNot() {
        val a = 0xFF204060.toInt()
        org.junit.Assert.assertTrue(FloodFill.similar(a, 0xFF284868.toInt(), 40))
        org.junit.Assert.assertFalse(FloodFill.similar(a, 0xFF800000.toInt(), 40))
        org.junit.Assert.assertTrue(FloodFill.similar(0, 0x10000000, 40))        // transparent vs almost transparent
        org.junit.Assert.assertFalse(FloodFill.similar(0, 0xFF000000.toInt(), 40)) // transparent vs opaque black
    }
}
