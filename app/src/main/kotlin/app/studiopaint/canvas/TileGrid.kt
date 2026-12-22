// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

import kotlin.math.floor

/** Pure maths for the 256 px tile grid that undo diffs and project files are built on. */
object TileGrid {
    const val SIZE = 256

    fun key(tx: Int, ty: Int): Long = (ty.toLong() shl 32) or (tx.toLong() and 0xFFFFFFFFL)
    fun tx(key: Long): Int = (key and 0xFFFFFFFFL).toInt()
    fun ty(key: Long): Int = (key shr 32).toInt()

    /** How many tiles are needed to cover [px] pixels. */
    fun count(px: Int): Int = (px + SIZE - 1) / SIZE

    /**
     * Inclusive tile range [x0, y0, x1, y1] touched by a rectangle, clamped to a w x h surface;
     * null when the rectangle is completely outside it.
     */
    fun range(l: Float, t: Float, r: Float, b: Float, w: Int, h: Int): IntArray? {
        val x0 = floor(l / SIZE).toInt().coerceAtLeast(0)
        val y0 = floor(t / SIZE).toInt().coerceAtLeast(0)
        val x1 = floor(r / SIZE).toInt().coerceAtMost(count(w) - 1)
        val y1 = floor(b / SIZE).toInt().coerceAtMost(count(h) - 1)
        return if (x0 > x1 || y0 > y1) null else intArrayOf(x0, y0, x1, y1)
    }
}
