// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Page sizes for new drawings, encoded as negative numbers in the project's size field (positive = square, 0 = the screen). */
object PageSizes {
    const val B5 = -1; const val A4 = -2; const val A5 = -3
    /** Width and height in pixels at 300 ppp, or null for the square / screen codes. */
    fun of(code: Int): Pair<Int, Int>? = when (code) {
        B5 -> 2150 to 3035
        A4 -> 2480 to 3508
        A5 -> 1748 to 2480
        else -> null
    }
}

/** Panel (viñeta) layouts for a comic page. Each rectangle is l, t, r, b. */
object PanelLayouts {
    enum class Layout { ONE, COLS2, ROWS2, ROWS3, GRID4, TOP1_BOTTOM2, MANGA5 }

    private fun rows(l: Float, t: Float, r: Float, b: Float, weights: List<Float>, gutter: Float): List<FloatArray> {
        val total = weights.sum(); val room = (b - t) - gutter * (weights.size - 1)
        var y = t
        return weights.map { wgt -> val h = room * wgt / total; val out = floatArrayOf(l, y, r, y + h); y += h + gutter; out }
    }
    private fun cols(l: Float, t: Float, r: Float, b: Float, weights: List<Float>, gutter: Float): List<FloatArray> {
        val total = weights.sum(); val room = (r - l) - gutter * (weights.size - 1)
        var x = l
        return weights.map { wgt -> val w = room * wgt / total; val out = floatArrayOf(x, t, x + w, b); x += w + gutter; out }
    }

    fun rects(k: Layout, w: Float, h: Float, margin: Float, gutter: Float): List<FloatArray> {
        val l = margin; val t = margin; val r = w - margin; val b = h - margin
        return when (k) {
            Layout.ONE -> listOf(floatArrayOf(l, t, r, b))
            Layout.COLS2 -> cols(l, t, r, b, listOf(1f, 1f), gutter)
            Layout.ROWS2 -> rows(l, t, r, b, listOf(1f, 1f), gutter)
            Layout.ROWS3 -> rows(l, t, r, b, listOf(1f, 1f, 1f), gutter)
            Layout.GRID4 -> rows(l, t, r, b, listOf(1f, 1f), gutter).flatMap { cols(it[0], it[1], it[2], it[3], listOf(1f, 1f), gutter) }
            Layout.TOP1_BOTTOM2 -> rows(l, t, r, b, listOf(1.2f, 1f), gutter).let { rr -> listOf(rr[0]) + cols(rr[1][0], rr[1][1], rr[1][2], rr[1][3], listOf(1f, 1f), gutter) }
            Layout.MANGA5 -> {
                val rr = rows(l, t, r, b, listOf(1f, 0.8f, 1f), gutter)
                cols(rr[0][0], rr[0][1], rr[0][2], rr[0][3], listOf(0.9f, 1.1f), gutter) + listOf(rr[1]) +
                    cols(rr[2][0], rr[2][1], rr[2][2], rr[2][3], listOf(1.1f, 0.9f), gutter)
            }
        }
    }
}

/** Speed and focus lines as thin polygons (x,y,x,y,...), ready to fill. Seeded, so the same seed gives the same lines. */
object LineFx {
    /** Lines radiating from (cx, cy): tips near [innerR], wide ends at [outerR]; [maxWidth] is the widest base in pixels. */
    fun focus(cx: Float, cy: Float, innerR: Float, outerR: Float, count: Int, maxWidth: Float, seed: Long): List<FloatArray> {
        val rnd = Random(seed); val step = 2.0 * PI / count
        return (0 until count).map { i ->
            val a = step * i + (rnd.nextDouble() - 0.5) * step * 0.7
            val tipR = innerR * (1f + 0.35f * rnd.nextFloat())
            val w = maxWidth * (0.25f + 0.75f * rnd.nextFloat())
            val ux = cos(a).toFloat(); val uy = sin(a).toFloat()
            val px = -uy; val py = ux
            floatArrayOf(cx + ux * tipR, cy + uy * tipR, cx + ux * outerR + px * w / 2f, cy + uy * outerR + py * w / 2f, cx + ux * outerR - px * w / 2f, cy + uy * outerR - py * w / 2f)
        }
    }

    /** Parallel lines in direction [angleDeg] across a rectangle: each a kite that tapers to a point at both ends. */
    fun speed(l: Float, t: Float, r: Float, b: Float, angleDeg: Float, count: Int, maxWidth: Float, seed: Long): List<FloatArray> {
        val rnd = Random(seed); val a = Math.toRadians(angleDeg.toDouble())
        val dx = cos(a).toFloat(); val dy = sin(a).toFloat(); val nx = -dy; val ny = dx
        val cs = listOf(l to t, r to t, r to b, l to b)
        val dmin = cs.minOf { it.first * dx + it.second * dy }; val dmax = cs.maxOf { it.first * dx + it.second * dy }
        val nmin = cs.minOf { it.first * nx + it.second * ny }; val nmax = cs.maxOf { it.first * nx + it.second * ny }
        return (0 until count).map { i ->
            val off = nmin + (nmax - nmin) * (i + rnd.nextFloat()) / count
            val len = (dmax - dmin) * (0.3f + 0.7f * rnd.nextFloat())
            val start = dmin + rnd.nextFloat() * ((dmax - dmin) - len)
            val w = maxWidth * (0.3f + 0.7f * rnd.nextFloat())
            fun pt(along: Float, side: Float) = floatArrayOf(dx * along + nx * (off + side), dy * along + ny * (off + side))
            val tail = pt(start, 0f); val m1 = pt(start + len * 0.65f, w / 2f); val head = pt(start + len, 0f); val m2 = pt(start + len * 0.65f, -w / 2f)
            floatArrayOf(tail[0], tail[1], m1[0], m1[1], head[0], head[1], m2[0], m2[1])
        }
    }

    @Suppress("unused") private fun unused() = hypot(1f, 1f) + abs(0f) + max(0f, 1f) + min(0f, 1f)
}
