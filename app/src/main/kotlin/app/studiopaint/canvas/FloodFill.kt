// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

/** Pure flood-fill maths on a w x h grid, so it can be tested without Android. */
object FloodFill {
    /** The 4-connected region of non-barrier cells that contains (sx, sy); null if the start is outside or on a barrier. */
    fun region(barrier: BooleanArray, w: Int, h: Int, sx: Int, sy: Int): BooleanArray? {
        if (sx !in 0 until w || sy !in 0 until h || barrier[sy * w + sx]) return null
        val mask = BooleanArray(w * h)
        var stack = IntArray(1024); var n = 0
        fun push(x: Int, y: Int) { if (n == stack.size) stack = stack.copyOf(n * 2); stack[n++] = y * w + x }
        push(sx, sy)
        while (n > 0) {
            val v = stack[--n]; val x = v % w; val y = v / w
            if (mask[v]) continue
            var xl = x; while (xl > 0 && !barrier[y * w + xl - 1]) xl--
            var xr = x; while (xr < w - 1 && !barrier[y * w + xr + 1]) xr++
            for (i in xl..xr) mask[y * w + i] = true
            for (ny in intArrayOf(y - 1, y + 1)) {
                if (ny < 0 || ny >= h) continue
                var i = xl
                while (i <= xr) {
                    if (!barrier[ny * w + i] && !mask[ny * w + i]) {
                        push(i, ny)
                        while (i <= xr && !barrier[ny * w + i]) i++   // one seed per run
                    } else i++
                }
            }
        }
        return mask
    }

    /** True when two ARGB colours differ by at most [tol] in every channel. */
    fun similar(a: Int, b: Int, tol: Int): Boolean =
        kotlin.math.abs((a ushr 24) - (b ushr 24)) <= tol && kotlin.math.abs(((a shr 16) and 255) - ((b shr 16) and 255)) <= tol &&
        kotlin.math.abs(((a shr 8) and 255) - ((b shr 8) and 255)) <= tol && kotlin.math.abs((a and 255) - (b and 255)) <= tol

    /** Grows the region by [times] cells into barrier cells only, so a fill reaches under anti-aliased line edges. */
    fun underLines(mask: BooleanArray, barrier: BooleanArray, w: Int, h: Int, times: Int): BooleanArray {
        var cur = mask
        repeat(times) {
            val next = cur.copyOf()
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                if (!barrier[i] || next[i]) continue
                if ((x > 0 && cur[i - 1]) || (x < w - 1 && cur[i + 1]) || (y > 0 && cur[i - w]) || (y < h - 1 && cur[i + w])) next[i] = true
            }
            cur = next
        }
        return cur
    }
}
