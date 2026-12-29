// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import app.studiopaint.model3d.Mannequin
import app.studiopaint.model3d.Mesh

/** Flat-shaded painter's-algorithm drawing of a mesh, with optional perspective. Used for the 3D reference shapes. */
object MeshViewer {
    private val paint = Paint().apply { isAntiAlias = false }

    fun draw(c: Canvas, w: Float, h: Float, mesh: Mesh, yaw: Float, pitch: Float, perspective: Float, base: Int) {
        val rot = Mannequin.mul(Mannequin.rotation(floatArrayOf(pitch, 0f, 0f)), Mannequin.rotation(floatArrayOf(0f, yaw, 0f)))
        val n = mesh.vertexCount
        val sx = FloatArray(n); val sy = FloatArray(n); val z = FloatArray(n)
        val scale = minOf(w, h) / 2.6f; val dist = 4f
        for (i in 0 until n) {
            val x = rot[0] * mesh.positions[i * 3] + rot[1] * mesh.positions[i * 3 + 1] + rot[2] * mesh.positions[i * 3 + 2]
            val y = rot[3] * mesh.positions[i * 3] + rot[4] * mesh.positions[i * 3 + 1] + rot[5] * mesh.positions[i * 3 + 2]
            val zz = rot[6] * mesh.positions[i * 3] + rot[7] * mesh.positions[i * 3 + 1] + rot[8] * mesh.positions[i * 3 + 2]
            val k = 1f + perspective * (dist / (dist - zz).coerceAtLeast(0.5f) - 1f)
            sx[i] = w / 2f + x * k * scale; sy[i] = h / 2f - y * k * scale; z[i] = zz
        }
        val tris = mesh.triangleCount
        val order = (0 until tris).sortedBy { t -> (z[mesh.indices[t * 3]] + z[mesh.indices[t * 3 + 1]] + z[mesh.indices[t * 3 + 2]]) }
        val verts = FloatArray(tris * 6); val cols = IntArray(tris * 3)
        val lx = -0.4f; val ly = 0.8f; val lz = 0.5f; val ll = Math.sqrt((lx * lx + ly * ly + lz * lz).toDouble()).toFloat()
        var vi = 0; var ci = 0
        for (t in order) {
            val i0 = mesh.indices[t * 3]; val i1 = mesh.indices[t * 3 + 1]; val i2 = mesh.indices[t * 3 + 2]
            val nx = (mesh.normals[i0 * 3] + mesh.normals[i1 * 3] + mesh.normals[i2 * 3]) / 3f
            val ny = (mesh.normals[i0 * 3 + 1] + mesh.normals[i1 * 3 + 1] + mesh.normals[i2 * 3 + 1]) / 3f
            val nz = (mesh.normals[i0 * 3 + 2] + mesh.normals[i1 * 3 + 2] + mesh.normals[i2 * 3 + 2]) / 3f
            val rnx = rot[0] * nx + rot[1] * ny + rot[2] * nz; val rny = rot[3] * nx + rot[4] * ny + rot[5] * nz; val rnz = rot[6] * nx + rot[7] * ny + rot[8] * nz
            val len = Math.sqrt((rnx * rnx + rny * rny + rnz * rnz).toDouble()).toFloat().coerceAtLeast(1e-6f)
            val shade = (0.32f + 0.68f * ((rnx * lx + rny * ly + rnz * lz) / (len * ll)).coerceAtLeast(0f)).coerceIn(0f, 1f)
            val col = Color.rgb((Color.red(base) * shade).toInt(), (Color.green(base) * shade).toInt(), (Color.blue(base) * shade).toInt())
            for (i in intArrayOf(i0, i1, i2)) { verts[vi++] = sx[i]; verts[vi++] = sy[i]; cols[ci++] = col }
        }
        c.drawVertices(Canvas.VertexMode.TRIANGLES, vi, verts, 0, null, 0, cols, 0, null, 0, 0, paint)
    }
}
