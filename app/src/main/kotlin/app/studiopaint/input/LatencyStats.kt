// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.input

import kotlin.math.roundToInt

/** Rolling record of the last [capacity] measurements, in milliseconds. */
class LatencyStats(private val capacity: Int = 600) {
    private val buf = LongArray(capacity)
    private var n = 0
    private var head = 0

    @Synchronized fun add(ms: Long) {
        buf[head] = ms; head = (head + 1) % capacity
        if (n < capacity) n++
    }

    @Synchronized fun count(): Int = n

    /** p in 0..100; 0 when there are no samples. */
    @Synchronized fun percentile(p: Int): Long {
        if (n == 0) return 0L
        val sorted = buf.copyOf(n).also { it.sort() }
        return sorted[((p.coerceIn(0, 100) / 100.0) * (n - 1)).roundToInt()]
    }

    @Synchronized fun clear() { n = 0; head = 0 }

    companion object { val global = LatencyStats() }
}
