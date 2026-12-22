// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.input

enum class Tool { STYLUS, ERASER, FINGER, OTHER }
enum class Phase { DOWN, MOVE, UP, CANCEL, HOVER_ENTER, HOVER_MOVE, HOVER_EXIT }

/** One input sample reduced to what the filter needs, so it can be unit tested without Android. */
data class Sample(val tool: Tool, val phase: Phase, val timeMs: Long)

/**
 * Palm rejection. While a pen is touching or hovering (plus a short grace period after it leaves),
 * finger contacts on the canvas are ignored. A finger may draw only if no pen has ever been seen.
 * Cancelled strokes are reported separately by the caller (ACTION_CANCEL / FLAG_CANCELED).
 */
class PalmFilter(private val graceMs: Long = 400L) {
    private var penDown = false
    private var penHover = false
    private var penLastSeenMs = Long.MIN_VALUE
    var penEverSeen = false
        private set

    /** true = pass the sample on to drawing, false = ignore it. */
    fun accept(s: Sample): Boolean {
        val isPen = s.tool == Tool.STYLUS || s.tool == Tool.ERASER
        if (isPen) {
            penEverSeen = true
            penLastSeenMs = s.timeMs
            when (s.phase) {
                Phase.DOWN -> penDown = true
                Phase.UP, Phase.CANCEL -> penDown = false
                Phase.HOVER_ENTER, Phase.HOVER_MOVE -> penHover = true
                Phase.HOVER_EXIT -> penHover = false
                Phase.MOVE -> {}
            }
            return true
        }
        if (s.tool == Tool.OTHER) return false
        // finger
        if (penDown || penHover) return false
        if (penEverSeen && s.timeMs - penLastSeenMs < graceMs) return false
        return true
    }

    /** Fingers may pan and zoom even when a pen exists, but only when the pen is not near. */
    fun fingerMayNavigate(nowMs: Long): Boolean =
        !penDown && !penHover && (!penEverSeen || nowMs - penLastSeenMs >= graceMs)

    fun reset() { penDown = false; penHover = false; penLastSeenMs = Long.MIN_VALUE; penEverSeen = false }
}
