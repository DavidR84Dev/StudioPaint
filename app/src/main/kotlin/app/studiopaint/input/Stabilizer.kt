// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.input

data class StrokePoint(val x: Float, val y: Float, val pressure: Float, val tilt: Float, val timeMs: Long)

/**
 * Stroke smoothing with an exponential moving average. strength 0 = off, 1 = very heavy.
 * Used while drawing; the first point of a stroke is never delayed. finish() flushes the tail so
 * the stroke ends where the pen was lifted.
 */
class Stabilizer(strength: Float) {
    private val alpha: Float = 1f - strength.coerceIn(0f, 0.95f)   // weight of the new sample
    private var last: StrokePoint? = null
    private var raw: StrokePoint? = null

    fun next(p: StrokePoint): StrokePoint {
        raw = p
        val prev = last
        val out = if (prev == null) p else StrokePoint(
            x = prev.x + (p.x - prev.x) * alpha,
            y = prev.y + (p.y - prev.y) * alpha,
            pressure = prev.pressure + (p.pressure - prev.pressure) * alpha,
            tilt = p.tilt,
            timeMs = p.timeMs,
        )
        last = out
        return out
    }

    /** Points that close the gap to the final raw point (none when smoothing is off). */
    fun finish(): List<StrokePoint> {
        val l = last ?: return emptyList()
        val r = raw ?: return emptyList()
        val out = ArrayList<StrokePoint>()
        var cur = l
        var guard = 0
        while (guard++ < 30 && (Math.abs(cur.x - r.x) > 0.5f || Math.abs(cur.y - r.y) > 0.5f)) {
            cur = StrokePoint(cur.x + (r.x - cur.x) * alpha.coerceAtLeast(0.25f),
                cur.y + (r.y - cur.y) * alpha.coerceAtLeast(0.25f), r.pressure, r.tilt, r.timeMs)
            out += cur
        }
        out += r
        last = null; raw = null
        return out
    }
}

object Pressure {
    /** Pressure can be above 1.0 on some devices: divide by the calibrated maximum and clamp. */
    fun normalize(raw: Float, calibratedMax: Float = 1f, calibratedMin: Float = 0f): Float {
        val lo = calibratedMin.coerceIn(0f, 0.9f)
        val hi = calibratedMax.coerceAtLeast(lo + 0.05f)
        return ((raw - lo) / (hi - lo)).coerceIn(0f, 1f)
    }
}
