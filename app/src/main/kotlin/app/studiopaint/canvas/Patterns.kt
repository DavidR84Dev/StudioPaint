// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sqrt

/** Tone patterns for fills (screentones in manga, fabric prints in outfits). All repeat every [Patterns.inks] period in x and y. */
enum class PatternKind { DOTS, HALFTONE, LINES, DIAGONAL, CROSSHATCH, CHECKER }

object Patterns {
    private fun mod(a: Float, p: Float): Float { val r = a % p; return if (r < 0f) r + p else r }

    /** Whether the point (x, y) is inked in a pattern with this period (pixels) and ink density (share of the area covered, 0..1). */
    fun inks(k: PatternKind, x: Float, y: Float, period: Int, density: Float): Boolean {
        val p = period.toFloat()
        val u = mod(x, p); val v = mod(y, p)
        return when (k) {
            PatternKind.DOTS -> {
                val d = density.coerceIn(0.02f, 0.78f)
                val r2 = p * p * d / PI.toFloat()
                val dx = u - p / 2f; val dy = v - p / 2f
                dx * dx + dy * dy <= r2
            }
            PatternKind.HALFTONE -> {
                val d = density.coerceIn(0.02f, 0.78f)
                val r2 = p * p * d / (2f * PI.toFloat())
                val ax = min(u, p - u); val ay = min(v, p - v)
                val bx = abs(u - p / 2f); val by = abs(v - p / 2f)
                ax * ax + ay * ay <= r2 || bx * bx + by * by <= r2
            }
            PatternKind.LINES -> v < p * density.coerceIn(0.02f, 0.9f)
            PatternKind.DIAGONAL -> mod(u + v, p) < p * density.coerceIn(0.02f, 0.9f)
            PatternKind.CROSSHATCH -> {
                val t = p * (1f - sqrt(1f - density.coerceIn(0.02f, 0.9f)))
                mod(u + v, p) < t || mod(u - v, p) < t
            }
            PatternKind.CHECKER -> (u < p / 2f) != (v < p / 2f)
        }
    }

    /** Share of a large area that [inks] covers; used by tests and to label densities honestly. */
    fun coverage(k: PatternKind, period: Int, density: Float): Float {
        var n = 0; val steps = period * 8
        for (j in 0 until steps) for (i in 0 until steps) if (inks(k, (i + 0.5f) / 8f, (j + 0.5f) / 8f, period, density)) n++
        return n / (steps * steps).toFloat()
    }
}
