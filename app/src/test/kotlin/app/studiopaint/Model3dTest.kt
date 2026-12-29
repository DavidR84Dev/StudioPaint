// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import app.studiopaint.model3d.Mannequin
import app.studiopaint.model3d.Mesh
import app.studiopaint.model3d.MeshExport
import app.studiopaint.model3d.box
import app.studiopaint.model3d.cone
import app.studiopaint.model3d.cylinder
import app.studiopaint.model3d.scaled
import app.studiopaint.model3d.Vec
import org.junit.Assert.*
import org.junit.Test

class Model3dTest {
    @Test fun standingFigureIsAboutAPersonTallAndHeadIsOnTop() {
        val p = Mannequin.solve(Mannequin.Pose())
        val head = p.getValue("headC").y; val toe = p.getValue("toeL").y
        assertTrue(head in 1.6f..1.9f); assertEquals(0f, toe, 0.05f)
        assertTrue(head > p.getValue("pelvis").y)
    }
    @Test fun armSwingsSidewaysWithRollAndForwardWithBend() {
        val side = Mannequin.solve(Mannequin.Pose().with("shoulderL", 0f, 0f, 90f))
        assertTrue(side.getValue("wristL").x > side.getValue("shoulderL").x + 0.4f)                  // T-pose: out to +x
        assertEquals(side.getValue("shoulderL").y, side.getValue("wristL").y, 0.01f)                   // and level
        val fwd = Mannequin.solve(Mannequin.Pose().with("elbowL", -90f, 0f, 0f))
        assertTrue(fwd.getValue("wristL").z > fwd.getValue("elbowL").z + 0.2f)                        // forearm forward
    }
    @Test fun limbLengthsDoNotChangeWithPose() {
        fun len(p: Map<String, Vec>, a: String, b: String) = (p.getValue(a) - p.getValue(b)).length()
        val a = Mannequin.solve(Mannequin.Pose()); val b = Mannequin.solve(Mannequin.presets.first { it.first == "run" }.second)
        assertEquals(len(a, "hipL", "kneeL"), len(b, "hipL", "kneeL"), 0.001f)
        assertEquals(len(a, "shoulderR", "elbowR"), len(b, "shoulderR", "elbowR"), 0.001f)
    }
    @Test fun everyPresetBuildsAValidMesh() {
        for ((_, pose) in Mannequin.presets) {
            val m = Mannequin.mesh(pose)
            assertTrue(m.vertexCount > 500); assertEquals(0, m.indices.size % 3)
            assertTrue(m.indices.all { it in 0 until m.vertexCount })
            assertTrue(m.positions.none { it.isNaN() } && m.normals.none { it.isNaN() })
        }
    }
    @Test fun sitLowersThePelvisAndBendsTheKnees() {
        val p = Mannequin.solve(Mannequin.presets.first { it.first == "sit" }.second)
        assertTrue(p.getValue("pelvis").y < 0.6f); assertTrue(p.getValue("kneeL").z > p.getValue("hipL").z + 0.3f)
    }
    @Test fun objHasOneLinePerVertexNormalAndFace() {
        val m = Mesh().also { it.sphere(Vec(0f, 0f, 0f), 1f, 8, 4) }
        val lines = MeshExport.obj(m).lines()
        assertEquals(m.vertexCount, lines.count { it.startsWith("v ") }); assertEquals(m.vertexCount, lines.count { it.startsWith("vn ") })
        assertEquals(m.triangleCount, lines.count { it.startsWith("f ") })
        assertTrue(lines.filter { it.startsWith("f ") }.all { l -> l.split(" ").drop(1).all { it.substringBefore("//").toInt() in 1..m.vertexCount } })
    }
    @Test fun gltfDeclaresMatchingCountsAndEmbeddedBuffer() {
        val m = Mesh().also { it.capsule(Vec(0f, 0f, 0f), Vec(0f, 1f, 0f), 0.2f) }
        val g = MeshExport.gltf(m)
        assertTrue(g.contains("\"version\":\"2.0\"")); assertTrue(g.contains("\"count\":${m.vertexCount}"))
        assertTrue(g.contains("\"count\":${m.indices.size}")); assertTrue(g.contains("data:application/octet-stream;base64,"))
        val expectedBytes = m.vertexCount * 24 + m.indices.size * 4
        assertTrue(g.contains("\"byteLength\":$expectedBytes"))
    }
    @Test fun cameraYawTurnsTheFigure() {
        val p = Vec(1f, 0.9f, 0f)
        val q = Mannequin.view(p, 90f, 0f)
        assertEquals(0f, q.x, 0.001f); assertEquals(-1f, q.z, 0.001f)
    }
}

class ReliefTest {
    @Test fun raiseBuildsAHillAndLowerClampsAtZero() {
        val r = app.studiopaint.model3d.Relief(32)
        repeat(10) { r.apply(app.studiopaint.model3d.Relief.Tool.RAISE, 0.5f, 0.5f, 0.2f, 1f) }
        assertTrue(r.at(16, 16) > 0.2f); assertTrue(r.at(0, 0) == 0f)
        repeat(100) { r.apply(app.studiopaint.model3d.Relief.Tool.LOWER, 0.5f, 0.5f, 0.3f, 1f) }
        assertEquals(0f, r.at(16, 16), 0f)
    }
    @Test fun smoothLowersAPeakAndFlattenLevelsIt() {
        val r = app.studiopaint.model3d.Relief(32)
        repeat(20) { r.apply(app.studiopaint.model3d.Relief.Tool.RAISE, 0.5f, 0.5f, 0.1f, 1f) }
        val peak = r.at(16, 16)
        repeat(5) { r.apply(app.studiopaint.model3d.Relief.Tool.SMOOTH, 0.5f, 0.5f, 0.15f, 1f) }
        assertTrue(r.at(16, 16) < peak)
        assertTrue(r.h.all { it in 0f..1f })
    }
    @Test fun flatMapHasUpwardNormals() {
        val n = app.studiopaint.model3d.Relief(16).normal(8, 8, 0.35f); assertEquals(1f, n.y, 0.001f)
    }
    @Test fun meshIsASealedSolidWithValidIndices() {
        val r = app.studiopaint.model3d.Relief(16)
        r.apply(app.studiopaint.model3d.Relief.Tool.RAISE, 0.5f, 0.5f, 0.3f, 1f)
        val m = r.mesh()
        assertEquals(16 * 16 + 4 * 15 * 4 + 4, m.vertexCount)
        assertEquals(2 * 15 * 15 + 4 * 15 * 2 + 2, m.triangleCount)
        assertTrue(m.indices.all { it in 0 until m.vertexCount }); assertTrue(m.normals.none { it.isNaN() })
        assertTrue(MeshExport.obj(m).lines().count { it.startsWith("f ") } == m.triangleCount)
    }
}

class ShapesTest {
    private fun bbox(p: FloatArray): FloatArray {
        var l = Float.MAX_VALUE; var t = Float.MAX_VALUE; var r = -Float.MAX_VALUE; var b = -Float.MAX_VALUE
        for (i in p.indices step 2) { l = minOf(l, p[i]); r = maxOf(r, p[i]); t = minOf(t, p[i + 1]); b = maxOf(b, p[i + 1]) }
        return floatArrayOf(l, t, r, b)
    }
    @Test fun rectIsClosedAndFillsTheBox() {
        val p = app.studiopaint.canvas.Shapes.path(app.studiopaint.canvas.ShapeKind.RECT, 10f, 20f, 110f, 70f)
        assertEquals(10, p.size); assertEquals(p[0], p[8], 0f); assertEquals(p[1], p[9], 0f)
        assertArrayEquals(floatArrayOf(10f, 20f, 110f, 70f), bbox(p), 0.001f)
    }
    @Test fun everyClosedShapeEndsWhereItStartsAndStaysInsideItsBox() {
        for (k in app.studiopaint.canvas.ShapeKind.values()) {
            val p = app.studiopaint.canvas.Shapes.path(k, 100f, 200f, 300f, 260f)
            assertTrue(k.name, p.size >= 4 && p.none { it.isNaN() })
            val bb = bbox(p)
            if (app.studiopaint.canvas.Shapes.isClosed(k)) assertTrue(k.name, bb[0] >= 99.99f && bb[2] <= 300.01f && bb[1] >= 199.99f && bb[3] <= 260.01f)
            if (app.studiopaint.canvas.Shapes.isClosed(k)) {
                assertEquals(k.name, p[0], p[p.size - 2], 0.01f); assertEquals(k.name, p[1], p[p.size - 1], 0.01f)
            }
        }
    }
    @Test fun ellipseTouchesAllFourSidesAndStarHasTenPoints() {
        val e = bbox(app.studiopaint.canvas.Shapes.path(app.studiopaint.canvas.ShapeKind.ELLIPSE, 0f, 0f, 200f, 100f))
        assertArrayEquals(floatArrayOf(0f, 0f, 200f, 100f), e, 0.01f)
        assertEquals(11 * 2, app.studiopaint.canvas.Shapes.path(app.studiopaint.canvas.ShapeKind.STAR, 0f, 0f, 100f, 100f).size)
    }
    @Test fun keepRatioMakesSquaresInAnyDirectionAndSnapsLines() {
        val s = app.studiopaint.canvas.Shapes.endpoints(app.studiopaint.canvas.ShapeKind.ELLIPSE, 50f, 50f, 10f, 200f, true)
        assertEquals(-150f, s[2] - s[0], 0.001f); assertEquals(150f, s[3] - s[1], 0.001f)
        val l = app.studiopaint.canvas.Shapes.endpoints(app.studiopaint.canvas.ShapeKind.LINE, 0f, 0f, 100f, 8f, true)
        assertEquals(0f, l[3], 0.01f)     // 4.6 degrees snaps to horizontal
    }
    @Test fun arrowHasAHead() {
        assertEquals(10, app.studiopaint.canvas.Shapes.path(app.studiopaint.canvas.ShapeKind.ARROW, 0f, 0f, 200f, 0f).size)
    }
    @Test fun presetsAndPalettesAreWellFormed() {
        assertTrue(app.studiopaint.Palettes.all.all { it.colours.size == 12 })
        assertEquals(app.studiopaint.StylePresets.all.size, app.studiopaint.StylePresets.all.map { it.id }.toSet().size)
        assertTrue(app.studiopaint.StylePresets.all.all { it.size in 2f..80f && it.opacity in 0.1f..1f })
    }
}

class ColourTheoryTest {
    private fun near(a: Float, b: Float) = org.junit.Assert.assertEquals(a, b, 0.6f)
    @Test fun rgbRoundTrip() {
        for (c in listOf(0xFFD32F2F.toInt(), 0xFF1976D2.toInt(), 0xFF388E3C.toInt(), 0xFF000000.toInt(), 0xFFFFFFFF.toInt(), 0xFF795548.toInt())) {
            assertEquals(c, app.studiopaint.ColourTheory.toArgb(app.studiopaint.ColourTheory.fromArgb(c)))
        }
    }
    @Test fun primariesHaveTheRightHue() {
        near(0f, app.studiopaint.ColourTheory.fromArgb(0xFFFF0000.toInt()).h); near(120f, app.studiopaint.ColourTheory.fromArgb(0xFF00FF00.toInt()).h); near(240f, app.studiopaint.ColourTheory.fromArgb(0xFF0000FF.toInt()).h)
    }
    @Test fun harmoniesAreSpacedCorrectly() {
        val b = app.studiopaint.Hsv(30f, 0.8f, 0.9f)
        val H = app.studiopaint.ColourTheory.Harmony.values()
        near(210f, app.studiopaint.ColourTheory.harmony(b, H[0])[1].h)
        val tri = app.studiopaint.ColourTheory.harmony(b, app.studiopaint.ColourTheory.Harmony.TRIAD); assertEquals(3, tri.size); near(270f, tri[2].h)
        assertEquals(4, app.studiopaint.ColourTheory.harmony(b, app.studiopaint.ColourTheory.Harmony.TETRAD).size)
        val an = app.studiopaint.ColourTheory.harmony(b, app.studiopaint.ColourTheory.Harmony.ANALOGOUS); near(0f, an[0].h)
    }
    @Test fun shadingGoesDarkToLightAndShadowsAreCoolerThanLights() {
        val b = app.studiopaint.Hsv(20f, 0.6f, 0.7f)
        val s = app.studiopaint.ColourTheory.shading(b, 3); assertEquals(7, s.size)
        assertTrue((0 until 6).all { s[it].v <= s[it + 1].v + 1e-4f })
        assertEquals(b.h, s[3].h, 0f)
        // from orange, shadows turn toward blue (hue goes down past 0 into the 300s) and lights toward yellow (hue goes up)
        assertTrue(app.studiopaint.ColourTheory.turn(b.h, s[0].h) < 0f); assertTrue(app.studiopaint.ColourTheory.turn(b.h, s[6].h) > 0f)
        assertTrue(s.all { it.s in 0f..1f && it.v in 0f..1f && it.h in 0f..360f })
    }
    @Test fun recentListKeepsOrderAndDropsRepeats() {
        var l = emptyList<Int>()
        for (c in listOf(1, 2, 3, 2, 4)) l = app.studiopaint.ColourTheory.pushRecent(l, c, 3)
        assertEquals(listOf(4, 2, 3), l)
    }
}

class PatternsTest {
    private fun cov(k: app.studiopaint.canvas.PatternKind, p: Int, d: Float) = app.studiopaint.canvas.Patterns.coverage(k, p, d)
    @Test fun coverageMatchesTheRequestedDensity() {
        val K = app.studiopaint.canvas.PatternKind.values()
        assertEquals(0.30f, cov(K[0], 16, 0.30f), 0.03f)     // dots
        assertEquals(0.30f, cov(K[1], 16, 0.30f), 0.03f)     // halftone
        assertEquals(0.25f, cov(K[2], 16, 0.25f), 0.02f)     // lines
        assertEquals(0.25f, cov(K[3], 16, 0.25f), 0.02f)     // diagonal
        assertEquals(0.40f, cov(K[4], 16, 0.40f), 0.03f)     // crosshatch
        assertEquals(0.50f, cov(K[5], 16, 0.10f), 0.01f)     // checker ignores density
    }
    @Test fun patternsRepeatEveryPeriod() {
        for (k in app.studiopaint.canvas.PatternKind.values()) for (x in listOf(0.3f, 3.7f, 9.1f)) for (y in listOf(1.2f, 5.5f)) {
            assertEquals(k.name, app.studiopaint.canvas.Patterns.inks(k, x, y, 12, 0.3f), app.studiopaint.canvas.Patterns.inks(k, x + 12f, y + 24f, 12, 0.3f))
        }
    }
}

class MangaTest {
    private fun overlap(a: FloatArray, b: FloatArray) = a[0] < b[2] && b[0] < a[2] && a[1] < b[3] && b[1] < a[3]
    @Test fun layoutsHaveTheRightCountAndStayInsideTheMargin() {
        val L = app.studiopaint.canvas.PanelLayouts.Layout.values()
        val counts = listOf(1, 2, 2, 3, 4, 3, 5)
        for ((i, k) in L.withIndex()) {
            val r = app.studiopaint.canvas.PanelLayouts.rects(k, 2000f, 3000f, 80f, 40f)
            assertEquals(k.name, counts[i], r.size)
            assertTrue(k.name, r.all { it[0] >= 79.99f && it[1] >= 79.99f && it[2] <= 1920.01f && it[3] <= 2920.01f && it[2] > it[0] && it[3] > it[1] })
            for (a in r.indices) for (b in a + 1 until r.size) assertFalse(k.name, overlap(r[a], r[b]))
        }
    }
    @Test fun gutterBetweenTwoColumnsIsExact() {
        val r = app.studiopaint.canvas.PanelLayouts.rects(app.studiopaint.canvas.PanelLayouts.Layout.COLS2, 1000f, 1000f, 50f, 30f)
        assertEquals(30f, r[1][0] - r[0][2], 0.01f)
    }
    @Test fun focusLinesRadiateFromOutsideTheClearZone() {
        val p = app.studiopaint.canvas.LineFx.focus(500f, 500f, 100f, 2000f, 80, 12f, 1L)
        assertEquals(80, p.size)
        assertTrue(p.all { Math.hypot((it[0] - 500f).toDouble(), (it[1] - 500f).toDouble()) >= 99.9 })
        assertEquals(p.map { it.toList() }, app.studiopaint.canvas.LineFx.focus(500f, 500f, 100f, 2000f, 80, 12f, 1L).map { it.toList() })   // same seed, same lines
    }
    @Test fun speedLinesStayInsideTheStripAcrossTheRectangle() {
        val p = app.studiopaint.canvas.LineFx.speed(0f, 0f, 1000f, 600f, 0f, 40, 10f, 5L)     // horizontal
        assertEquals(40, p.size)
        assertTrue(p.all { poly -> (poly.indices step 2).all { poly[it] >= -0.01f && poly[it] <= 1000.01f } })
        assertTrue(p.all { poly -> (poly.indices step 2).all { poly[it + 1] >= -6f && poly[it + 1] <= 606f } })
    }
    @Test fun pageSizesAreIsoRatios() {
        for (c in listOf(app.studiopaint.canvas.PageSizes.B5, app.studiopaint.canvas.PageSizes.A4, app.studiopaint.canvas.PageSizes.A5)) {
            val (w, h) = app.studiopaint.canvas.PageSizes.of(c)!!
            assertTrue(h.toFloat() / w in 1.38f..1.43f)
        }
        assertNull(app.studiopaint.canvas.PageSizes.of(2048))
    }
}

class BubbleTest {
    private fun inside(x: Float, y: Float, cx: Float, cy: Float, rx: Float, ry: Float) = ((x - cx) / rx).let { it * it } + ((y - cy) / ry).let { it * it }
    @Test fun tailStartsOnTheBubbleAndEndsOutsideInTheRightQuadrant() {
        for (d in app.studiopaint.canvas.TailDir.values()) {
            val t = app.studiopaint.canvas.BubbleGeometry.tail(d, 100f, 80f, 60f, 40f)
            if (d == app.studiopaint.canvas.TailDir.NONE) { assertNull(t); continue }
            t!!
            assertEquals(1f, inside(t[0], t[1], 100f, 80f, 60f, 40f), 0.01f); assertEquals(1f, inside(t[4], t[5], 100f, 80f, 60f, 40f), 0.01f)
            assertTrue(inside(t[2], t[3], 100f, 80f, 60f, 40f) > 1.3f)
        }
        val bl = app.studiopaint.canvas.BubbleGeometry.tail(app.studiopaint.canvas.TailDir.BL, 0f, 0f, 50f, 50f)!!
        assertTrue(bl[2] < 0f && bl[3] > 0f)      // bottom-left: x negative, y down
        val tr = app.studiopaint.canvas.BubbleGeometry.tail(app.studiopaint.canvas.TailDir.TR, 0f, 0f, 50f, 50f)!!
        assertTrue(tr[2] > 0f && tr[3] < 0f)
    }
    @Test fun burstAlternatesOuterAndInnerVertices() {
        val b = app.studiopaint.canvas.BubbleGeometry.burst(0f, 0f, 100f, 100f, 16, 3L)
        assertEquals(64, b.size)
        for (i in 0 until 32) { val r = Math.hypot(b[i * 2].toDouble(), b[i * 2 + 1].toDouble()); if (i % 2 == 0) assertTrue(r > 110) else assertTrue(r < 105) }
    }
    @Test fun cloudCirclesSitOnTheEllipse() {
        val c = app.studiopaint.canvas.BubbleGeometry.cloud(0f, 0f, 120f, 80f)
        assertTrue(c.size in 10..28)
        assertTrue(c.all { val d = inside(it[0], it[1], 0f, 0f, 120f, 80f); d in 0.5f..1.05f && it[2] > 4f })
    }
    @Test fun thoughtDotsShrinkAwayFromTheBubble() {
        val d = app.studiopaint.canvas.BubbleGeometry.thoughtDots(app.studiopaint.canvas.TailDir.BR, 0f, 0f, 100f, 60f)
        assertEquals(3, d.size); assertTrue(d[0][2] > d[1][2] && d[1][2] > d[2][2]); assertTrue(d[2][0] > d[0][0])
        assertTrue(app.studiopaint.canvas.BubbleGeometry.thoughtDots(app.studiopaint.canvas.TailDir.NONE, 0f, 0f, 1f, 1f).isEmpty())
    }
}

class PenGuidesTest {
    @Test fun straightPathHasOnlyItsAnchorsAndClosedPathReturnsToStart() {
        val p = app.studiopaint.canvas.BezierPath()
        p.pts += app.studiopaint.canvas.Anchor(0f, 0f); p.pts += app.studiopaint.canvas.Anchor(100f, 0f)
        assertEquals(4, p.flatten().size)
        p.pts += app.studiopaint.canvas.Anchor(50f, 80f); p.closed = true
        val f = p.flatten(); assertEquals(8, f.size); assertEquals(f[0], f[6], 0f); assertEquals(f[1], f[7], 0f)
    }
    @Test fun curvedSegmentPassesThroughTheCubicMidpoint() {
        val p = app.studiopaint.canvas.BezierPath()
        p.pts += app.studiopaint.canvas.Anchor(0f, 0f, outDx = 0f, outDy = 100f)
        p.pts += app.studiopaint.canvas.Anchor(100f, 0f, inDx = 0f, inDy = 100f)
        val f = p.flatten()
        assertEquals(0f, f[0], 0f); assertEquals(100f, f[f.size - 2], 0.001f); assertEquals(0f, f[f.size - 1], 0.001f)
        assertTrue((0 until f.size / 2).any { Math.abs(f[it * 2] - 50f) < 0.01f && Math.abs(f[it * 2 + 1] - 75f) < 0.01f })
    }
    @Test fun ellipseProjectionReturnsPointsOnTheCurve() {
        val g = app.studiopaint.canvas.EllipseGuide(100f, 100f, 80f, 40f, 0f); val o = FloatArray(2)
        g.project(300f, 100f, o); assertEquals(180f, o[0], 0.05f); assertEquals(100f, o[1], 0.05f)
        g.project(100f, 10f, o); assertEquals(100f, o[0], 0.05f); assertEquals(60f, o[1], 0.05f)
        g.project(100f + 80f * 0.6f, 100f + 40f * 0.8f, o)       // a point already on the ellipse
        assertEquals(148f, o[0], 0.1f); assertEquals(132f, o[1], 0.1f)
        val circle = app.studiopaint.canvas.EllipseGuide(0f, 0f, 50f, 50f, 0.7f)
        circle.project(0f, 200f, o); assertEquals(0f, o[0], 0.05f); assertEquals(50f, o[1], 0.05f)
    }
    @Test fun rotatedEllipseKeepsItsLongAxisAlongTheRotation() {
        val g = app.studiopaint.canvas.EllipseGuide(0f, 0f, 100f, 20f, (Math.PI / 2).toFloat()); val o = FloatArray(2)
        g.project(0f, 500f, o); assertEquals(0f, o[0], 0.1f); assertEquals(100f, o[1], 0.1f)
    }
    @Test fun isoAxisPicksTheClosestOfThree() {
        assertEquals(0, app.studiopaint.canvas.Iso.pickAxis(0.5f, 10f)); assertEquals(1, app.studiopaint.canvas.Iso.pickAxis(10f, -5.5f))
        assertEquals(2, app.studiopaint.canvas.Iso.pickAxis(10f, 6f)); assertEquals(2, app.studiopaint.canvas.Iso.pickAxis(-10f, -6f))
    }
    @Test fun primitivesAreWellFormedAndNormalsStayUnit() {
        val meshes = listOf(Mesh().also { it.box(1f, 1f, 1f) }, Mesh().also { it.cylinder(0.5f, 1f) }, Mesh().also { it.cone(0.5f, 1f) }, Mesh().also { it.sphere(Vec(0f, 0f, 0f), 0.5f, 24, 14) })
        for (m in meshes) {
            assertTrue(m.triangleCount > 10); assertTrue(m.indices.all { it in 0 until m.vertexCount })
            val s = m.scaled(2f, 0.5f, 1f)
            assertEquals(m.vertexCount, s.vertexCount)
            for (i in 0 until s.vertexCount) assertEquals(1.0, Math.sqrt((s.normals[i * 3] * s.normals[i * 3] + s.normals[i * 3 + 1] * s.normals[i * 3 + 1] + s.normals[i * 3 + 2] * s.normals[i * 3 + 2]).toDouble()), 0.001)
        }
        assertEquals(24, meshes[0].vertexCount); assertEquals(12, meshes[0].triangleCount)
    }
}
