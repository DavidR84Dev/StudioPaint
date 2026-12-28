// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.input

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

enum class SymKind { OFF, MIRROR_V, MIRROR_H, QUAD, RADIAL }

/**
 * Drawing symmetry around a centre point. Every stroke is repeated [count] times; copy 0 is the stroke itself.
 * MIRROR_V reflects left/right (a vertical axis), MIRROR_H reflects top/bottom, QUAD does both, RADIAL repeats
 * the stroke rotated around the centre in [segments] equal steps.
 */
class Symmetry(val kind: SymKind = SymKind.OFF, segments: Int = 6, val cx: Float = 0f, val cy: Float = 0f) {
    val segments = segments.coerceIn(2, 16)
    val count: Int get() = when (kind) {
        SymKind.OFF -> 1
        SymKind.MIRROR_V, SymKind.MIRROR_H -> 2
        SymKind.QUAD -> 4
        SymKind.RADIAL -> segments
    }

    /** Position of copy [i] of the point (x, y), written to out[0], out[1]. */
    fun map(i: Int, x: Float, y: Float, out: FloatArray) {
        when (kind) {
            SymKind.OFF -> { out[0] = x; out[1] = y }
            SymKind.MIRROR_V -> { out[0] = if (i == 0) x else 2f * cx - x; out[1] = y }
            SymKind.MIRROR_H -> { out[0] = x; out[1] = if (i == 0) y else 2f * cy - y }
            SymKind.QUAD -> {
                out[0] = if (i and 1 == 0) x else 2f * cx - x
                out[1] = if (i and 2 == 0) y else 2f * cy - y
            }
            SymKind.RADIAL -> {
                val a = 2.0 * PI * i / segments
                val dx = x - cx; val dy = y - cy
                out[0] = (cx + dx * cos(a) - dy * sin(a)).toFloat()
                out[1] = (cy + dx * sin(a) + dy * cos(a)).toFloat()
            }
        }
    }
}

/** A straight ruler: strokes are projected onto the infinite line through (ax, ay) and (bx, by). */
class Ruler(var ax: Float, var ay: Float, var bx: Float, var by: Float) {
    /** Closest point of the line to (x, y), written to out. A degenerate ruler (both ends equal) leaves the point alone. */
    fun project(x: Float, y: Float, out: FloatArray) {
        val dx = bx - ax; val dy = by - ay
        val len2 = dx * dx + dy * dy
        if (len2 < 1e-6f) { out[0] = x; out[1] = y; return }
        val t = ((x - ax) * dx + (y - ay) * dy) / len2
        out[0] = ax + t * dx; out[1] = ay + t * dy
    }
    val length: Float get() = hypot(bx - ax, by - ay)
}

/**
 * A vanishing point. Finite: lines run from the stroke's start to (x, y). Infinite: (x, y) is a fixed direction
 * (for example (0, 1) keeps verticals vertical in two-point perspective).
 */
class VanishingPoint(var x: Float, var y: Float, val infinite: Boolean = false)

/** Perspective guides: a stroke is straightened onto the line from its start towards the best-matching vanishing point. */
class Perspective(val points: List<VanishingPoint>) {
    /** Unit direction of guide [i] for a stroke that starts at (sx, sy); false if it is undefined (start on the point). */
    fun direction(i: Int, sx: Float, sy: Float, out: FloatArray): Boolean {
        val v = points[i]
        var dx = if (v.infinite) v.x else v.x - sx
        var dy = if (v.infinite) v.y else v.y - sy
        val l = hypot(dx, dy)
        if (l < 1e-3f) return false
        dx /= l; dy /= l
        out[0] = dx; out[1] = dy
        return true
    }

    /** The guide whose line best follows the movement from (sx, sy) to (tx, ty). */
    fun pick(sx: Float, sy: Float, tx: Float, ty: Float): Int {
        val mx = tx - sx; val my = ty - sy
        val ml = hypot(mx, my)
        if (ml < 1e-3f || points.isEmpty()) return 0
        val d = FloatArray(2)
        var best = 0; var bestScore = -1f
        for (i in points.indices) {
            if (!direction(i, sx, sy, d)) continue
            val score = kotlin.math.abs(mx * d[0] + my * d[1]) / ml
            if (score > bestScore) { bestScore = score; best = i }
        }
        return best
    }

    /** Projects (x, y) onto guide [i] through the stroke start; leaves the point alone if the guide is undefined. */
    fun project(i: Int, sx: Float, sy: Float, x: Float, y: Float, out: FloatArray) {
        val d = FloatArray(2)
        if (!direction(i, sx, sy, d)) { out[0] = x; out[1] = y; return }
        val t = (x - sx) * d[0] + (y - sy) * d[1]
        out[0] = sx + t * d[0]; out[1] = sy + t * d[1]
    }
}
