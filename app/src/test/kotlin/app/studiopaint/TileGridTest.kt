// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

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
