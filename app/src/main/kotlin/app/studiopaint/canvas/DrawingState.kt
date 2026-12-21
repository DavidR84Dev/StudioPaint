// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import app.studiopaint.input.StrokePoint

/** A finished or in-progress stroke. Kept so undo and palm-cancel can replay the layer. */
class Stroke(val color: Int, val baseSize: Float, val erase: Boolean) {
    val points = ArrayList<StrokePoint>()
}

/**
 * One raster layer (M0 has a single layer) plus the stroke history.
 * Undo replays the remaining strokes onto a cleared bitmap. M1 replaces this with tile diffs.
 */
class DrawingState(val width: Int, val height: Int) {
    val bitmap: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    private val canvas = Canvas(bitmap)
    private val done = ArrayList<Stroke>()
    private val redoStack = ArrayList<Stroke>()
    var current: Stroke? = null
        private set

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; style = Paint.Style.STROKE
    }
    private val clear = PorterDuffXfermode(PorterDuff.Mode.CLEAR)

    val canUndo get() = done.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()

    fun begin(color: Int, size: Float, erase: Boolean, p: StrokePoint) {
        current = Stroke(color, size, erase).also { it.points += p }
        redoStack.clear()
    }

    fun extend(p: StrokePoint) {
        val s = current ?: return
        val prev = s.points.last()
        s.points += p
        drawSegment(s, prev, p)
    }

    fun commit() { current?.let { done += it }; current = null }

    /** Palm rejection or system gesture cancelled the stroke: remove it and redraw the rest. */
    fun cancelCurrent() { current = null; replay() }

    fun undo() { if (done.isNotEmpty()) { redoStack += done.removeAt(done.lastIndex); replay() } }
    fun redo() { if (redoStack.isNotEmpty()) { done += redoStack.removeAt(redoStack.lastIndex); replay() } }
    fun clearAll() { done.clear(); redoStack.clear(); current = null; bitmap.eraseColor(0) }

    private fun replay() {
        bitmap.eraseColor(0)
        for (s in done) for (i in 1 until s.points.size) drawSegment(s, s.points[i - 1], s.points[i])
    }

    private fun drawSegment(s: Stroke, a: StrokePoint, b: StrokePoint) {
        paint.xfermode = if (s.erase) clear else null
        paint.color = s.color
        val pr = (a.pressure + b.pressure) / 2f
        paint.strokeWidth = s.baseSize * (0.15f + 0.85f * pr)
        canvas.drawLine(a.x, a.y, b.x, b.y, paint)
    }
}
