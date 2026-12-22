// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import app.studiopaint.input.StrokePoint

enum class BrushKind(val label: String) { PENCIL("Pencil"), INK("Ink"), MARKER("Marker"), AIRBRUSH("Airbrush") }

/** A finished or in-progress stroke. Kept so undo, resize and palm-cancel can replay the layer. */
class Stroke(val color: Int, val baseSize: Float, val erase: Boolean, val brush: BrushKind, val alpha: Float) {
    val points = ArrayList<StrokePoint>()
}

/**
 * One raster layer (M0 has a single layer) plus the stroke history.
 * Undo replays the remaining strokes onto a cleared bitmap. M1 replaces this with tile diffs.
 */
class DrawingState(width: Int, height: Int) {
    var width: Int = width; private set
    var height: Int = height; private set
    var bitmap: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888); private set
    private var canvas = Canvas(bitmap)
    private val done = ArrayList<Stroke>()
    private val redoStack = ArrayList<Stroke>()
    var current: Stroke? = null
        private set

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND; style = Paint.Style.STROKE }
    private val clear = PorterDuffXfermode(PorterDuff.Mode.CLEAR)

    val canUndo get() = done.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()

    /** The view got bigger (rotation, insets): grow the bitmap so the whole view can be drawn on. */
    fun ensureSize(w: Int, h: Int) {
        if (w <= width && h <= height) return
        width = maxOf(w, width); height = maxOf(h, height)
        bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        canvas = Canvas(bitmap)
        replay()
        current?.let { s -> for (i in 1 until s.points.size) drawSegment(s, s.points[i - 1], s.points[i]) }
    }

    fun begin(color: Int, size: Float, erase: Boolean, brush: BrushKind, alpha: Float, p: StrokePoint) {
        current = Stroke(color, size, erase, brush, alpha).also { it.points += p }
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
        val pr = (a.pressure + b.pressure) / 2f
        var width: Float
        var alpha = s.alpha
        paint.maskFilter = null
        paint.strokeCap = Paint.Cap.ROUND
        if (s.erase) {
            width = s.baseSize * (0.4f + 0.6f * pr) * 1.5f
        } else when (s.brush) {
            BrushKind.PENCIL -> { width = s.baseSize * 0.5f * (0.2f + 0.8f * pr); alpha *= 0.55f + 0.45f * pr }
            BrushKind.INK -> width = s.baseSize * (0.1f + 0.9f * pr)
            BrushKind.MARKER -> { width = s.baseSize * 1.6f; paint.strokeCap = Paint.Cap.SQUARE }
            BrushKind.AIRBRUSH -> {
                width = s.baseSize * 1.5f * (0.3f + 0.7f * pr); alpha *= 0.3f
                paint.maskFilter = BlurMaskFilter(maxOf(1f, width * 0.6f), BlurMaskFilter.Blur.NORMAL)
            }
        }
        paint.xfermode = if (s.erase) clear else null
        paint.color = s.color
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255f).toInt()
        paint.strokeWidth = maxOf(1f, width)
        canvas.drawLine(a.x, a.y, b.x, b.y, paint)
    }
}
