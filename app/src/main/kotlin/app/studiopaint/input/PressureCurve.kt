// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.input

/**
 * Maps the pen pressure (0..1) to the pressure the brush uses, with a cubic Bezier from (0,0) to (1,1)
 * and two control points, like a CSS cubic-bezier. Control x values stay in 0..1 so the curve is a function of x;
 * y1 <= y2 keeps it rising (it never makes more pressure give less ink).
 */
class PressureCurve(x1: Float, y1: Float, x2: Float, y2: Float) {
    val x1 = x1.coerceIn(0f, 1f)
    val x2 = x2.coerceIn(0f, 1f)
    val y1 = y1.coerceIn(0f, 1f).coerceAtMost(y2.coerceIn(0f, 1f))
    val y2 = y2.coerceIn(0f, 1f).coerceAtLeast(y1.coerceIn(0f, 1f))

    val isLinear: Boolean get() = this == LINEAR

    private fun bez(t: Float, a: Float, b: Float): Float {
        val u = 1f - t
        return 3f * u * u * t * a + 3f * u * t * t * b + t * t * t
    }

    fun apply(p: Float): Float {
        val x = p.coerceIn(0f, 1f)
        if (x <= 0f) return 0f
        if (x >= 1f) return 1f
        var lo = 0f; var hi = 1f
        repeat(24) { val m = (lo + hi) / 2f; if (bez(m, x1, x2) < x) lo = m else hi = m }
        return bez((lo + hi) / 2f, y1, y2).coerceIn(0f, 1f)
    }

    override fun toString() = "$x1,$y1,$x2,$y2"
    override fun equals(other: Any?) = other is PressureCurve && other.x1 == x1 && other.y1 == y1 && other.x2 == x2 && other.y2 == y2
    override fun hashCode() = toString().hashCode()
    fun with(x1: Float = this.x1, y1: Float = this.y1, x2: Float = this.x2, y2: Float = this.y2) = PressureCurve(x1, y1, x2, y2)

    companion object {
        val LINEAR = PressureCurve(1f / 3f, 1f / 3f, 2f / 3f, 2f / 3f)
        /** Light touches already give plenty of ink. */
        val SOFT = PressureCurve(0.15f, 0.5f, 0.45f, 0.95f)
        /** Needs a firm press to reach full strength. */
        val FIRM = PressureCurve(0.55f, 0.05f, 0.85f, 0.5f)

        fun parse(s: String?): PressureCurve {
            val v = s?.split(",")?.mapNotNull { it.trim().toFloatOrNull() } ?: return LINEAR
            return if (v.size == 4) PressureCurve(v[0], v[1], v[2], v[3]) else LINEAR
        }
    }
}
