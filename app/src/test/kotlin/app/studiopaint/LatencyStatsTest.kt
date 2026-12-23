// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import app.studiopaint.input.LatencyStats
import org.junit.Assert.assertEquals
import org.junit.Test

class LatencyStatsTest {
    @Test fun emptyIsZero() { val s = LatencyStats(); assertEquals(0, s.count()); assertEquals(0L, s.percentile(50)) }

    @Test fun medianAndP95() {
        val s = LatencyStats()
        for (i in 1..100) s.add(i.toLong())
        assertEquals(100, s.count())
        assertEquals(51L, s.percentile(50))   // index round(0.5 * 99) = 50 -> value 51
        assertEquals(95L, s.percentile(95))
        assertEquals(1L, s.percentile(0)); assertEquals(100L, s.percentile(100))
    }

    @Test fun keepsOnlyTheLastSamples() {
        val s = LatencyStats(10)
        for (i in 1..25) s.add(i.toLong())
        assertEquals(10, s.count())
        assertEquals(16L, s.percentile(0))    // oldest kept = 16
    }

    @Test fun clearResets() { val s = LatencyStats(); s.add(5); s.clear(); assertEquals(0, s.count()) }
}
