// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** A pen-tool point. Handle offsets are relative to the point; both zero = a corner. */
class Anchor(var x: Float, var y: Float, var inDx: Float = 0f, var inDy: Float = 0f, var outDx: Float = 0f, var outDy: Float = 0f) {
    val hasIn: Boolean get() = inDx != 0f || inDy != 0f
    val hasOut: Boolean get() = outDx != 0f || outDy != 0f
}

/** An editable cubic Bézier path: anchors with handles, open or closed. */
class BezierPath {
    val pts = ArrayList<Anchor>()
    var closed = false

    /** The path as a polyline (x,y,x,y,...); closed paths end where they started. */
    fun flatten(): FloatArray {
        if (pts.isEmpty()) return FloatArray(0)
        val out = ArrayList<Float>()
        out += pts[0].x; out += pts[0].y
        val n = pts.size
        val segs = if (closed && n > 1) n else n - 1
        for (i in 0 until segs) {
            val a = pts[i]; val b = pts[(i + 1) % n]
            if (!a.hasOut && !b.hasIn) { out += b.x; out += b.y; continue }
            val x1 = a.x + a.outDx; val y1 = a.y + a.outDy; val x2 = b.x + b.inDx; val y2 = b.y + b.inDy
            val len = hypot(x1 - a.x, y1 - a.y) + hypot(x2 - x1, y2 - y1) + hypot(b.x - x2, b.y - y2)
            var steps = (len / 6f).toInt().coerceIn(4, 64); steps -= steps % 2
            for (s in 1..steps) {
                val t = s / steps.toFloat(); val u = 1f - t
                out += u * u * u * a.x + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * b.x
                out += u * u * u * a.y + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * b.y
            }
        }
        return out.toFloatArray()
    }
}

/** An ellipse the pen can be snapped to: centre, radii and rotation in radians. */
class EllipseGuide(var cx: Float, var cy: Float, var rx: Float, var ry: Float, var rot: Float) {
    /** The nearest point of the ellipse to (px, py), into out[0], out[1]. */
    fun project(px: Float, py: Float, out: FloatArray) {
        val c = cos(rot.toDouble()); val s = sin(rot.toDouble())
        val dx = px - cx; val dy = py - cy
        val lx = dx * c + dy * s; val ly = -dx * s + dy * c
        fun d2(t: Double): Double { val x = rx * cos(t) - lx; val y = ry * sin(t) - ly; return x * x + y * y }
        val n = 96
        var bestT = 0.0; var best = Double.MAX_VALUE
        for (i in 0 until n) { val t = 2 * PI * i / n; val d = d2(t); if (d < best) { best = d; bestT = t } }
        var lo = bestT - 2 * PI / n; var hi = bestT + 2 * PI / n
        repeat(30) { val m1 = lo + (hi - lo) / 3; val m2 = hi - (hi - lo) / 3; if (d2(m1) < d2(m2)) hi = m2 else lo = m1 }
        val t = (lo + hi) / 2
        val x = rx * cos(t); val y = ry * sin(t)
        out[0] = (cx + x * c - y * s).toFloat(); out[1] = (cy + x * s + y * c).toFloat()
    }
}

/** Isometric drawing axes: vertical and the two lines at 30 degrees to the horizontal. */
object Iso {
    private val c30 = cos(PI / 6).toFloat()
    fun axis(i: Int): FloatArray = when (i) { 0 -> floatArrayOf(0f, 1f); 1 -> floatArrayOf(c30, -0.5f); else -> floatArrayOf(c30, 0.5f) }
    /** The axis a drag (dx, dy) is closest to. */
    fun pickAxis(dx: Float, dy: Float): Int {
        val len = hypot(dx, dy).coerceAtLeast(1e-6f)
        var best = 0; var bv = -1f
        for (i in 0..2) { val a = axis(i); val v = abs((dx * a[0] + dy * a[1]) / len); if (v > bv) { bv = v; best = i } }
        return best
    }
    @Suppress("unused") private fun unused() = atan2(0f, 1f)
}
