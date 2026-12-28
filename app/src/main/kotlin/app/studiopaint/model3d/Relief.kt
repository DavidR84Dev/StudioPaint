// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.model3d

import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * A heightmap sculpt: an n x n grid of heights in 0..1 on a 1 x 1 base. Raise, lower, smooth and flatten brushes
 * with a soft falloff. [mesh] turns it into a closed solid (top surface, four walls and a bottom) for OBJ / glTF.
 */
class Relief(val n: Int = 64) {
    enum class Tool { RAISE, LOWER, SMOOTH, FLATTEN }

    val h = FloatArray(n * n)
    fun at(i: Int, j: Int) = h[i.coerceIn(0, n - 1) * n + j.coerceIn(0, n - 1)]
    fun reset() { h.fill(0f) }
    val isFlat: Boolean get() = h.all { it == 0f }

    /** gx, gz in 0..1 across the map; radius as a fraction of the map width; strength 0..1. */
    fun apply(tool: Tool, gx: Float, gz: Float, radius: Float, strength: Float) {
        val cj = gx * (n - 1); val ci = gz * (n - 1)
        val r = (radius * (n - 1)).coerceAtLeast(1f)
        val level = at(Math.round(ci), Math.round(cj))
        val i0 = (ci - r).toInt().coerceAtLeast(0); val i1 = (ci + r).toInt().coerceAtMost(n - 1)
        val j0 = (cj - r).toInt().coerceAtLeast(0); val j1 = (cj + r).toInt().coerceAtMost(n - 1)
        val src = if (tool == Tool.SMOOTH) h.copyOf() else h
        for (i in i0..i1) for (j in j0..j1) {
            val d = hypot(i - ci, j - cj) / r
            if (d >= 1f) continue
            val f = (1f - d * d).let { it * it }
            val k = i * n + j
            when (tool) {
                Tool.RAISE -> h[k] += strength * f * 0.05f
                Tool.LOWER -> h[k] -= strength * f * 0.05f
                Tool.SMOOTH -> {
                    val avg = (src[i.coerceAtLeast(1).minus(1) * n + j] + src[(i + 1).coerceAtMost(n - 1) * n + j] +
                        src[i * n + (j - 1).coerceAtLeast(0)] + src[i * n + (j + 1).coerceAtMost(n - 1)]) / 4f
                    h[k] += (avg - src[k]) * f * strength.coerceAtMost(1f)
                }
                Tool.FLATTEN -> h[k] += (level - h[k]) * f * strength.coerceAtMost(1f)
            }
            h[k] = h[k].coerceIn(0f, 1f)
        }
    }

    /** Surface normal (world space, y up) at a grid point; [scale] is the height of 1.0 relative to the base width. */
    fun normal(i: Int, j: Int, scale: Float): Vec {
        val step = 1f / (n - 1)
        val dx = (at(i, j + 1) - at(i, j - 1)) * scale / (2f * step)
        val dz = (at(i + 1, j) - at(i - 1, j)) * scale / (2f * step)
        return Vec(-dx, 1f, -dz).unit()
    }

    fun mesh(scale: Float = 0.35f, floor: Float = -0.05f): Mesh {
        val m = Mesh()
        val base = m.vertexCount
        for (i in 0 until n) for (j in 0 until n)
            m.addVertex(Vec(j.toFloat() / (n - 1) - 0.5f, at(i, j) * scale, i.toFloat() / (n - 1) - 0.5f), normal(i, j, scale))
        m.grid(base, n - 1, n - 1)
        fun top(i: Int, j: Int) = Vec(j.toFloat() / (n - 1) - 0.5f, at(i, j) * scale, i.toFloat() / (n - 1) - 0.5f)
        fun wall(t0: Vec, t1: Vec, out: Vec) {
            val b0 = Vec(t0.x, floor, t0.z); val b1 = Vec(t1.x, floor, t1.z)
            val a = m.addVertex(t0, out); val b = m.addVertex(b0, out); val c = m.addVertex(t1, out); val d = m.addVertex(b1, out)
            val nrm = (b0 - t0).cross(t1 - t0)
            if (nrm.dot(out) >= 0f) { m.addTriangle(a, b, c); m.addTriangle(c, b, d) } else { m.addTriangle(a, c, b); m.addTriangle(c, d, b) }
        }
        for (j in 0 until n - 1) {
            wall(top(0, j), top(0, j + 1), Vec(0f, 0f, -1f)); wall(top(n - 1, j), top(n - 1, j + 1), Vec(0f, 0f, 1f))
        }
        for (i in 0 until n - 1) {
            wall(top(i, 0), top(i + 1, 0), Vec(-1f, 0f, 0f)); wall(top(i, n - 1), top(i + 1, n - 1), Vec(1f, 0f, 0f))
        }
        val down = Vec(0f, -1f, 0f)
        val p = m.addVertex(Vec(-0.5f, floor, -0.5f), down); val q = m.addVertex(Vec(0.5f, floor, -0.5f), down)
        val r = m.addVertex(Vec(-0.5f, floor, 0.5f), down); val s = m.addVertex(Vec(0.5f, floor, 0.5f), down)
        m.addTriangle(p, q, r); m.addTriangle(q, s, r)       // (q-p) x (r-p) = (+x) x (+z) = -y: faces down
        return m
    }

    @Suppress("unused") private fun unusedSqrt() = sqrt(1f)
}
