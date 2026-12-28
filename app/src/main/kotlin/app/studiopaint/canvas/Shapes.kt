// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin

/** Auto-shapes: drag a box (or a line) and the shape is drawn with the current brush as one stroke. */
enum class ShapeKind { LINE, ARROW, RECT, ROUNDRECT, ELLIPSE, TRIANGLE, DIAMOND, PENTAGON, HEXAGON, STAR, HEART }

object Shapes {
    fun isClosed(k: ShapeKind) = k != ShapeKind.LINE && k != ShapeKind.ARROW

    /**
     * The corner points actually used for a drag from (x0,y0) to (x1,y1). With [keep], boxes become squares
     * (so a rectangle gives a square and an ellipse a circle) and lines snap to 15 degree steps.
     */
    fun endpoints(k: ShapeKind, x0: Float, y0: Float, x1: Float, y1: Float, keep: Boolean): FloatArray {
        if (!keep) return floatArrayOf(x0, y0, x1, y1)
        val dx = x1 - x0; val dy = y1 - y0
        if (!isClosed(k)) {
            val len = hypot(dx, dy)
            val step = PI / 12
            val a = round(atan2(dy, dx) / step) * step
            return floatArrayOf(x0, y0, x0 + (len * cos(a)).toFloat(), y0 + (len * sin(a)).toFloat())
        }
        val side = max(abs(dx), abs(dy))
        return floatArrayOf(x0, y0, x0 + (if (dx < 0) -side else side), y0 + (if (dy < 0) -side else side))
    }

    /** One continuous polyline x,y,x,y... that traces the shape (closed shapes end where they started). */
    fun path(k: ShapeKind, x0: Float, y0: Float, x1: Float, y1: Float, keep: Boolean = false): FloatArray {
        val e = endpoints(k, x0, y0, x1, y1, keep)
        val ax = e[0]; val ay = e[1]; val bx = e[2]; val by = e[3]
        val l = min(ax, bx); val r = max(ax, bx); val t = min(ay, by); val b = max(ay, by)
        val w = r - l; val h = b - t; val cx = (l + r) / 2f; val cy = (t + b) / 2f
        val out = ArrayList<Float>()
        fun p(x: Float, y: Float) { out += x; out += y }
        fun ring(n: Int, start: Double, inner: Float = 1f, alt: Boolean = false) {
            val total = if (alt) n * 2 else n
            for (i in 0..total) {
                val a = start + 2 * PI * (i % total) / total
                val f = if (alt && i % 2 == 1) inner else 1f
                p(cx + (cos(a) * w / 2f * f).toFloat(), cy + (sin(a) * h / 2f * f).toFloat())
            }
        }
        when (k) {
            ShapeKind.LINE -> { p(ax, ay); p(bx, by) }
            ShapeKind.ARROW -> {
                val dx = bx - ax; val dy = by - ay; val len = hypot(dx, dy)
                p(ax, ay); p(bx, by)
                if (len > 1f) {
                    val head = min(len * 0.4f, 26f + len * 0.08f); val a = atan2(dy, dx); val spread = 0.5
                    val w1x = bx - (head * cos(a - spread)).toFloat(); val w1y = by - (head * sin(a - spread)).toFloat()
                    val w2x = bx - (head * cos(a + spread)).toFloat(); val w2y = by - (head * sin(a + spread)).toFloat()
                    p(w1x, w1y); p(bx, by); p(w2x, w2y)
                }
            }
            ShapeKind.RECT -> { p(l, t); p(r, t); p(r, b); p(l, b); p(l, t) }
            ShapeKind.ROUNDRECT -> {
                val rad = min(w, h) * 0.22f
                val corners = arrayOf(floatArrayOf(r - rad, t + rad, -90f), floatArrayOf(r - rad, b - rad, 0f), floatArrayOf(l + rad, b - rad, 90f), floatArrayOf(l + rad, t + rad, 180f))
                for (c in corners) for (s in 0..6) {
                    val a = Math.toRadians((c[2] + 90f * s / 6f).toDouble())
                    p(c[0] + (rad * cos(a)).toFloat(), c[1] + (rad * sin(a)).toFloat())
                }
                p(r - rad, t)
            }
            ShapeKind.ELLIPSE -> ring(72, 0.0)
            ShapeKind.TRIANGLE -> { p(cx, t); p(r, b); p(l, b); p(cx, t) }
            ShapeKind.DIAMOND -> { p(cx, t); p(r, cy); p(cx, b); p(l, cy); p(cx, t) }
            ShapeKind.PENTAGON -> ring(5, -PI / 2)
            ShapeKind.HEXAGON -> ring(6, -PI / 2)
            ShapeKind.STAR -> ring(5, -PI / 2, 0.42f, alt = true)
            ShapeKind.HEART -> {
                val n = 64
                val xs = FloatArray(n + 1); val ys = FloatArray(n + 1)
                for (i in 0..n) {
                    val a = 2 * PI * i / n
                    xs[i] = (16 * sin(a).pow(3)).toFloat()
                    ys[i] = -(13 * cos(a) - 5 * cos(2 * a) - 2 * cos(3 * a) - cos(4 * a)).toFloat()
                }
                val mnx = xs.min(); val mxx = xs.max(); val mny = ys.min(); val mxy = ys.max()
                for (i in 0..n) p(l + (xs[i] - mnx) / (mxx - mnx) * w, t + (ys[i] - mny) / (mxy - mny) * h)
            }
        }
        return out.toFloatArray()
    }
}
