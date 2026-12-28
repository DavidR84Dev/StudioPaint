// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import app.studiopaint.model3d.Mannequin
import app.studiopaint.model3d.Mesh
import app.studiopaint.model3d.MeshExport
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
