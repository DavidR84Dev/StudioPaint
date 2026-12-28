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

class PressureCalibrationTest {
    @Test fun minAndMaxStretchTheRange() {
        assertEquals(0f, Pressure.normalize(0.1f, 0.8f, 0.1f), 0.001f)
        assertEquals(1f, Pressure.normalize(0.8f, 0.8f, 0.1f), 0.001f)
        assertEquals(0.5f, Pressure.normalize(0.45f, 0.8f, 0.1f), 0.001f)
    }
    @Test fun absurdCalibrationNeverDividesByZero() {
        val v = Pressure.normalize(0.5f, 0.1f, 0.95f); assertTrue(v in 0f..1f)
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

class GuidesTest {
    private fun m(s: Symmetry, i: Int, x: Float, y: Float): Pair<Float, Float> { val o = FloatArray(2); s.map(i, x, y, o); return o[0] to o[1] }
    @Test fun offHasOneCopyAndKeepsThePoint() {
        val s = Symmetry(SymKind.OFF); assertEquals(1, s.count); assertEquals(3f to 4f, m(s, 0, 3f, 4f))
    }
    @Test fun verticalMirrorReflectsX() {
        val s = Symmetry(SymKind.MIRROR_V, cx = 100f, cy = 50f)
        assertEquals(2, s.count); assertEquals(60f to 7f, m(s, 0, 60f, 7f)); assertEquals(140f to 7f, m(s, 1, 60f, 7f))
    }
    @Test fun horizontalMirrorReflectsY() {
        val s = Symmetry(SymKind.MIRROR_H, cx = 100f, cy = 50f)
        assertEquals(60f to 20f, m(s, 0, 60f, 20f)); assertEquals(60f to 80f, m(s, 1, 60f, 20f))
    }
    @Test fun quadGivesFourCornersOfTheSameRectangle() {
        val s = Symmetry(SymKind.QUAD, cx = 10f, cy = 10f)
        assertEquals(4, s.count)
        val pts = (0 until 4).map { m(s, it, 4f, 3f) }.toSet()
        assertEquals(setOf(4f to 3f, 16f to 3f, 4f to 17f, 16f to 17f), pts)
    }
    @Test fun radialRotatesAroundTheCentre() {
        val s = Symmetry(SymKind.RADIAL, segments = 4, cx = 0f, cy = 0f)
        assertEquals(4, s.count)
        val p = m(s, 1, 10f, 0f); assertEquals(0f, p.first, 0.001f); assertEquals(10f, p.second, 0.001f)
        val q = m(s, 2, 10f, 0f); assertEquals(-10f, q.first, 0.001f); assertEquals(0f, q.second, 0.001f)
    }
    @Test fun segmentsAreClamped() {
        assertEquals(2, Symmetry(SymKind.RADIAL, segments = 0).count); assertEquals(16, Symmetry(SymKind.RADIAL, segments = 99).count)
    }
    @Test fun rulerProjectsOntoItsLine() {
        val r = Ruler(0f, 0f, 10f, 0f); val o = FloatArray(2)
        r.project(4f, 7f, o); assertEquals(4f, o[0], 0.001f); assertEquals(0f, o[1], 0.001f)
        val d = Ruler(0f, 0f, 10f, 10f); d.project(10f, 0f, o); assertEquals(5f, o[0], 0.001f); assertEquals(5f, o[1], 0.001f)
    }
    @Test fun degenerateRulerLeavesPointsAlone() {
        val o = FloatArray(2); Ruler(3f, 3f, 3f, 3f).project(9f, 1f, o); assertEquals(9f, o[0], 0f); assertEquals(1f, o[1], 0f)
    }
}

class PerspectiveTest {
    private val two = Perspective(listOf(VanishingPoint(-1000f, 0f), VanishingPoint(1000f, 0f), VanishingPoint(0f, 1f, infinite = true)))
    @Test fun picksTheGuideThatFollowsTheMovement() {
        assertEquals(2, two.pick(0f, 0f, 1f, 50f))      // mostly vertical
        assertTrue(two.pick(0f, 100f, 40f, 105f) in 0..1) // nearly horizontal: one of the horizon points
    }
    @Test fun projectionStaysOnTheGuide() {
        val o = FloatArray(2)
        two.project(2, 10f, 10f, 14f, 90f, o); assertEquals(10f, o[0], 0.001f); assertEquals(90f, o[1], 0.001f)   // vertical line keeps x
        two.project(1, 0f, 100f, 500f, 130f, o)   // line from (0,100) towards (1000,0): slope -0.1
        assertEquals(-0.1f, (o[1] - 100f) / (o[0] - 0f), 0.001f)
    }
    @Test fun lineThroughAFinitePointPassesThroughIt() {
        val p = Perspective(listOf(VanishingPoint(100f, 100f))); val o = FloatArray(2)
        p.project(0, 0f, 0f, 30f, 10f, o); assertEquals(o[0], o[1], 0.001f)   // diagonal
    }
    @Test fun startOnTheVanishingPointIsHarmless() {
        val p = Perspective(listOf(VanishingPoint(5f, 5f))); val o = FloatArray(2)
        p.project(0, 5f, 5f, 9f, 2f, o); assertEquals(9f, o[0], 0f); assertEquals(2f, o[1], 0f)
    }
}
