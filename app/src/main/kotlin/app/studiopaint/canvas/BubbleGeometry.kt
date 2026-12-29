// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

enum class BubbleKind { TEXT, SPEECH, THOUGHT, SHOUT, CAPTION, ROUNDBOX }
enum class TailDir { NONE, BL, BR, TL, TR }

/** Shapes of speech balloons, in plain numbers so they can be tested. Screen coordinates: y grows downward. */
object BubbleGeometry {
    fun tailAngle(d: TailDir): Double = when (d) {
        TailDir.BR -> PI / 4; TailDir.BL -> 3 * PI / 4; TailDir.TL -> 5 * PI / 4; TailDir.TR -> 7 * PI / 4; TailDir.NONE -> 0.0
    }

    /** A triangle (x0,y0,x1,y1,x2,y2): two corners on the ellipse boundary and the tip beyond it; null for no tail. */
    fun tail(d: TailDir, cx: Float, cy: Float, rx: Float, ry: Float): FloatArray? {
        if (d == TailDir.NONE) return null
        val a = tailAngle(d); val spread = 0.24
        val len = min(rx, ry) * 0.8f
        fun on(t: Double) = floatArrayOf(cx + rx * cos(t).toFloat(), cy + ry * sin(t).toFloat())
        val p1 = on(a - spread); val p2 = on(a + spread)
        val tip = floatArrayOf(cx + (rx + len) * cos(a).toFloat(), cy + (ry + len) * sin(a).toFloat())
        return floatArrayOf(p1[0], p1[1], tip[0], tip[1], p2[0], p2[1])
    }

    /** A jagged burst: [points] outer and [points] inner vertices, alternating (x,y pairs). */
    fun burst(cx: Float, cy: Float, rx: Float, ry: Float, points: Int, seed: Long): FloatArray {
        val rnd = Random(seed); val out = FloatArray(points * 4)
        for (i in 0 until points * 2) {
            val a = PI * i / points
            val f = if (i % 2 == 0) 1.22f + 0.1f * (rnd.nextFloat() - 0.5f) else 0.95f + 0.08f * (rnd.nextFloat() - 0.5f)
            out[i * 2] = cx + rx * f * cos(a).toFloat(); out[i * 2 + 1] = cy + ry * f * sin(a).toFloat()
        }
        return out
    }

    /** Circles (x, y, r) whose union is a cloud around an ellipse of radii rx, ry. */
    fun cloud(cx: Float, cy: Float, rx: Float, ry: Float): List<FloatArray> {
        val perimeter = (PI * (3 * (rx + ry) - sqrt((3 * rx + ry) * (rx + 3 * ry)))).toFloat()
        val n = (perimeter / (min(rx, ry) * 0.55f)).toInt().coerceIn(10, 28)
        val r = perimeter / n * 0.75f
        return (0 until n).map { i ->
            val a = 2 * PI * i / n
            floatArrayOf(cx + (rx - r * 0.6f) * cos(a).toFloat(), cy + (ry - r * 0.6f) * sin(a).toFloat(), r)
        }
    }

    /** Three shrinking dots leading from the cloud toward the tail direction (x, y, r). */
    fun thoughtDots(d: TailDir, cx: Float, cy: Float, rx: Float, ry: Float): List<FloatArray> {
        if (d == TailDir.NONE) return emptyList()
        val a = tailAngle(d); val base = min(rx, ry) * 0.2f
        return (0 until 3).map { i ->
            val dist = 1.12f + 0.3f * i; val r = base * (1f - 0.28f * i)
            floatArrayOf(cx + rx * dist * cos(a).toFloat(), cy + ry * dist * sin(a).toFloat(), r)
        }
    }
}
