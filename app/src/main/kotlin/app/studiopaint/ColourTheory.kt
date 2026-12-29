// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Hue 0..360, saturation and value 0..1. Pure maths (no Android classes) so it can be unit-tested. */
class Hsv(val h: Float, val s: Float, val v: Float) {
    fun with(h: Float = this.h, s: Float = this.s, v: Float = this.v) = Hsv(ColourTheory.wrap(h), s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))
}

object ColourTheory {
    enum class Harmony { COMPLEMENT, ANALOGOUS, TRIAD, SPLIT, TETRAD, MONO }

    fun wrap(h: Float): Float { val r = h % 360f; return if (r < 0f) r + 360f else r }

    /** Signed shortest turn from a to b, in -180..180. */
    fun turn(a: Float, b: Float): Float { var d = wrap(b - a); if (d > 180f) d -= 360f; return d }

    fun toArgb(c: Hsv): Int {
        val h = wrap(c.h) / 60f; val i = floor(h).toInt() % 6; val f = h - floor(h)
        val p = c.v * (1f - c.s); val q = c.v * (1f - c.s * f); val t = c.v * (1f - c.s * (1f - f))
        val (r, g, b) = when (i) { 0 -> Triple(c.v, t, p); 1 -> Triple(q, c.v, p); 2 -> Triple(p, c.v, t); 3 -> Triple(p, q, c.v); 4 -> Triple(t, p, c.v); else -> Triple(c.v, p, q) }
        return (0xFF shl 24) or ((r * 255f).roundToInt() shl 16) or ((g * 255f).roundToInt() shl 8) or (b * 255f).roundToInt()
    }

    fun fromArgb(argb: Int): Hsv {
        val r = ((argb shr 16) and 255) / 255f; val g = ((argb shr 8) and 255) / 255f; val b = (argb and 255) / 255f
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b)); val d = mx - mn
        val h = when {
            d == 0f -> 0f
            mx == r -> 60f * (((g - b) / d) % 6f)
            mx == g -> 60f * ((b - r) / d + 2f)
            else -> 60f * ((r - g) / d + 4f)
        }
        return Hsv(wrap(h), if (mx == 0f) 0f else d / mx, mx)
    }

    fun hex(argb: Int) = "#" + Integer.toHexString(argb and 0xFFFFFF).padStart(6, '0').uppercase()

    /** The colours of a harmony, base first. */
    fun harmony(b: Hsv, k: Harmony): List<Hsv> = when (k) {
        Harmony.COMPLEMENT -> listOf(b, b.with(h = b.h + 180f))
        Harmony.ANALOGOUS -> listOf(b.with(h = b.h - 30f), b, b.with(h = b.h + 30f))
        Harmony.TRIAD -> listOf(b, b.with(h = b.h + 120f), b.with(h = b.h + 240f))
        Harmony.SPLIT -> listOf(b, b.with(h = b.h + 150f), b.with(h = b.h + 210f))
        Harmony.TETRAD -> listOf(b, b.with(h = b.h + 90f), b.with(h = b.h + 180f), b.with(h = b.h + 270f))
        Harmony.MONO -> listOf(b.with(v = b.v * 0.45f), b.with(v = b.v * 0.75f), b, b.with(s = b.s * 0.5f, v = min(1f, b.v + 0.15f)), b.with(s = b.s * 0.22f, v = min(1f, b.v + 0.25f)))
    }

    /**
     * Light and shadow steps for one colour, darkest first, base in the middle. Shadows move toward cool violet-blue and gain
     * saturation, lights move toward warm yellow and lose some; this keeps shaded colour lively instead of just greyer.
     */
    fun shading(b: Hsv, steps: Int = 3): List<Hsv> {
        fun toward(target: Float, t: Float): Float { val d = turn(b.h, target); return b.h + (if (d >= 0f) 1f else -1f) * min(abs(d), 24f * t) }
        val shadows = (steps downTo 1).map { i -> val t = i / steps.toFloat(); b.with(h = toward(250f, t), s = b.s + 0.14f * t, v = b.v * (1f - 0.34f * t)) }
        val lights = (1..steps).map { i -> val t = i / steps.toFloat(); b.with(h = toward(50f, t), s = b.s * (1f - 0.28f * t), v = b.v + (1f - b.v) * 0.4f * t) }
        return shadows + listOf(b) + lights
    }

    /** Most recent first, no repeats, at most [max] entries. */
    fun pushRecent(list: List<Int>, c: Int, max: Int = 12): List<Int> = (listOf(c) + list.filter { it != c }).take(max)
}
