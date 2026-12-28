// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.input

import org.junit.Assert.*
import org.junit.Test

class PalmFilterTest {
    private fun s(t: Tool, p: Phase, ms: Long) = Sample(t, p, ms)

    @Test fun fingerDrawsWhenNoPenWasEverSeen() {
        val f = PalmFilter()
        assertTrue(f.accept(s(Tool.FINGER, Phase.DOWN, 0)))
    }
    @Test fun fingerIgnoredWhilePenTouches() {
        val f = PalmFilter()
        assertTrue(f.accept(s(Tool.STYLUS, Phase.DOWN, 0)))
        assertFalse(f.accept(s(Tool.FINGER, Phase.DOWN, 10)))
    }
    @Test fun fingerIgnoredWhilePenHovers() {
        val f = PalmFilter()
        f.accept(s(Tool.STYLUS, Phase.HOVER_ENTER, 0))
        assertFalse(f.accept(s(Tool.FINGER, Phase.DOWN, 50)))
    }
    @Test fun fingerIgnoredDuringGraceThenAllowed() {
        val f = PalmFilter(graceMs = 400)
        f.accept(s(Tool.STYLUS, Phase.DOWN, 0)); f.accept(s(Tool.STYLUS, Phase.UP, 100))
        assertFalse(f.accept(s(Tool.FINGER, Phase.DOWN, 300)))
        assertTrue(f.accept(s(Tool.FINGER, Phase.DOWN, 600)))
    }
    @Test fun eraserEndCountsAsPen() {
        val f = PalmFilter()
        assertTrue(f.accept(s(Tool.ERASER, Phase.DOWN, 0)))
        assertFalse(f.accept(s(Tool.FINGER, Phase.DOWN, 5)))
    }
    @Test fun fingersMayNavigateWhenNoPenWasEverSeen() {
        assertTrue(PalmFilter().fingerMayNavigate(1_000_000L))
    }
    @Test fun navigationBlockedNearPen() {
        val f = PalmFilter(400)
        f.accept(s(Tool.STYLUS, Phase.HOVER_ENTER, 0))
        assertFalse(f.fingerMayNavigate(100))
        f.accept(s(Tool.STYLUS, Phase.HOVER_EXIT, 200))
        assertFalse(f.fingerMayNavigate(300))
        assertTrue(f.fingerMayNavigate(700))
    }
}

class StabilizerTest {
    private fun p(x: Float, y: Float) = StrokePoint(x, y, 0.5f, 0f, 0)

    @Test fun strengthZeroPassesPointsThrough() {
        val st = Stabilizer(0f)
        st.next(p(0f, 0f))
        val o = st.next(p(10f, 10f))
        assertEquals(10f, o.x, 0.001f)
    }
    @Test fun firstPointIsNotDelayed() {
        val o = Stabilizer(0.8f).next(p(5f, 7f))
        assertEquals(5f, o.x, 0.001f); assertEquals(7f, o.y, 0.001f)
    }
    @Test fun smoothingLagsBehindRawInput() {
        val st = Stabilizer(0.8f)
        st.next(p(0f, 0f))
        val o = st.next(p(100f, 0f))
        assertTrue(o.x > 0f && o.x < 50f)
    }
    @Test fun finishEndsAtTheLastRawPoint() {
        val st = Stabilizer(0.9f)
        st.next(p(0f, 0f)); st.next(p(100f, 40f))
        val tail = st.finish()
        assertEquals(100f, tail.last().x, 0.001f); assertEquals(40f, tail.last().y, 0.001f)
    }
    @Test fun strengthIsClamped() {
        val o = Stabilizer(5f).also { it.next(p(0f, 0f)) }.next(p(100f, 0f))
        assertTrue(o.x > 0f)
    }
}

class PressureTest {
    @Test fun clampsAboveOne() = assertEquals(1f, Pressure.normalize(1.4f), 0.001f)
    @Test fun usesCalibratedMax() = assertEquals(0.5f, Pressure.normalize(0.4f, 0.8f), 0.001f)
    @Test fun neverNegative() = assertEquals(0f, Pressure.normalize(-1f), 0.001f)
}

class PressureCurveTest {
    @Test fun linearIsIdentity() { for (p in listOf(0f, 0.2f, 0.5f, 0.9f, 1f)) assertEquals(p, PressureCurve.LINEAR.apply(p), 0.002f) }
    @Test fun endpointsAreFixed() {
        for (c in listOf(PressureCurve.SOFT, PressureCurve.FIRM)) { assertEquals(0f, c.apply(0f), 0f); assertEquals(1f, c.apply(1f), 0f) }
    }
    @Test fun softGivesMoreAndFirmGivesLess() {
        assertTrue(PressureCurve.SOFT.apply(0.3f) > 0.3f)
        assertTrue(PressureCurve.FIRM.apply(0.3f) < 0.3f)
    }
    @Test fun neverDecreases() {
        for (c in listOf(PressureCurve.SOFT, PressureCurve.FIRM, PressureCurve(0.9f, 1f, 0.1f, 0f))) {
            var prev = -1f
            for (i in 0..100) { val y = c.apply(i / 100f); assertTrue(y >= prev - 0.001f); prev = y }
        }
    }
    @Test fun parseRoundTripAndBadInput() {
        assertEquals(PressureCurve.SOFT, PressureCurve.parse(PressureCurve.SOFT.toString()))
        assertEquals(PressureCurve.LINEAR, PressureCurve.parse("garbage"))
        assertEquals(PressureCurve.LINEAR, PressureCurve.parse(null))
    }
    @Test fun outOfRangeInputIsClamped() {
        assertEquals(1f, PressureCurve.SOFT.apply(3f), 0f); assertEquals(0f, PressureCurve.SOFT.apply(-1f), 0f)
    }
}
