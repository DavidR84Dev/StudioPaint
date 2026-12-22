// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import app.studiopaint.input.StrokePoint

enum class BrushKind(val label: String) { PENCIL("Pencil"), INK("Ink"), MARKER("Marker"), AIRBRUSH("Airbrush") }

/** A finished or in-progress stroke. Kept so undo, resize and palm-cancel can replay its layer. */
class Stroke(
    val layerId: Int, val color: Int, val baseSize: Float, val erase: Boolean,
    val brush: BrushKind, val alpha: Float,
) { val points = ArrayList<StrokePoint>() }

class Layer(val id: Int, var name: String, w: Int, h: Int) {
    var visible = true
    var opacity = 1f
    var bitmap: Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); private set
    var canvas = Canvas(bitmap); private set
    fun resize(w: Int, h: Int) { bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); canvas = Canvas(bitmap) }
    /** Use a decoded bitmap (must be mutable) as this layer's pixels. */
    fun adopt(b: Bitmap) { bitmap = if (b.isMutable) b else b.copy(Bitmap.Config.ARGB_8888, true); canvas = Canvas(bitmap) }
}

/**
 * The document: a stack of raster layers (index 0 = bottom) plus one global stroke history.
 * Undo and redo are global and replay only the layer the stroke belonged to.
 * Layer add / delete / reorder are not undoable yet. M1 will replace replay with tile diffs.
 */
class DrawingState(width: Int, height: Int) {
    var width: Int = width; private set
    var height: Int = height; private set
    val layers = ArrayList<Layer>()
    var activeIndex = 0
        private set
    private var nextId = 1
    private val done = ArrayList<Stroke>()
    private val redoStack = ArrayList<Stroke>()
    var current: Stroke? = null
        private set

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND; style = Paint.Style.STROKE }
    private val clear = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    private val layerPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    init { layers += Layer(nextId++, "Layer 1", width, height) }

    val active: Layer get() = layers[activeIndex]
    val canUndo get() = done.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()

    /** Replace the layers with loaded ones (project open). History starts empty. */
    fun restore(loaded: List<Layer>, active: Int) {
        if (loaded.isEmpty()) return
        layers.clear(); layers.addAll(loaded)
        nextId = loaded.maxOf { it.id } + 1
        activeIndex = active.coerceIn(0, layers.size - 1)
        done.clear(); redoStack.clear(); current = null
    }

    // ---- layers ----
    fun select(i: Int) { if (i in layers.indices) activeIndex = i }
    fun addLayer() {
        val l = Layer(nextId, "Layer " + nextId, width, height); nextId++
        layers.add(activeIndex + 1, l); activeIndex++
    }
    fun deleteActive(): Boolean {
        if (layers.size <= 1) return false
        val id = active.id
        layers.removeAt(activeIndex)
        done.removeAll { it.layerId == id }; redoStack.removeAll { it.layerId == id }
        activeIndex = activeIndex.coerceAtMost(layers.size - 1)
        return true
    }
    fun moveActive(up: Boolean) {
        val to = if (up) activeIndex + 1 else activeIndex - 1
        if (to !in layers.indices) return
        val l = layers.removeAt(activeIndex); layers.add(to, l); activeIndex = to
    }

    /** The view got bigger (rotation, insets): grow every layer so the whole view can be drawn on. */
    fun ensureSize(w: Int, h: Int) {
        if (w <= width && h <= height) return
        width = maxOf(w, width); height = maxOf(h, height)
        layers.forEach { it.resize(width, height); replay(it) }
    }

    // ---- drawing ----
    fun begin(color: Int, size: Float, erase: Boolean, brush: BrushKind, alpha: Float, p: StrokePoint) {
        current = Stroke(active.id, color, size, erase, brush, alpha).also { it.points += p }
        redoStack.clear()
    }

    fun extend(p: StrokePoint) {
        val s = current ?: return
        val prev = s.points.last()
        s.points += p
        drawSegment(s, prev, p)
    }

    fun commit() { current?.let { done += it }; current = null }

    /** Palm rejection or a gesture cancelled the stroke: remove it and redraw its layer. */
    fun cancelCurrent() {
        val s = current ?: return
        current = null
        layers.firstOrNull { it.id == s.layerId }?.let { replay(it) }
    }

    fun undo() { if (done.isNotEmpty()) { val s = done.removeAt(done.lastIndex); redoStack += s; replayOf(s) } }
    fun redo() { if (redoStack.isNotEmpty()) { val s = redoStack.removeAt(redoStack.lastIndex); done += s; replayOf(s) } }
    fun clearAll() { done.clear(); redoStack.clear(); current = null; layers.forEach { it.bitmap.eraseColor(0) } }

    private fun replayOf(s: Stroke) { layers.firstOrNull { it.id == s.layerId }?.let { replay(it) } }

    private fun replay(l: Layer) {
        l.bitmap.eraseColor(0)
        for (s in done) if (s.layerId == l.id) for (i in 1 until s.points.size) drawSegment(s, s.points[i - 1], s.points[i])
        current?.let { s -> if (s.layerId == l.id) for (i in 1 until s.points.size) drawSegment(s, s.points[i - 1], s.points[i]) }
    }

    // ---- output ----
    /** Draw the visible layers, bottom to top, with their opacity. */
    fun composite(c: Canvas) {
        for (l in layers) if (l.visible) {
            layerPaint.alpha = (l.opacity.coerceIn(0f, 1f) * 255f).toInt()
            c.drawBitmap(l.bitmap, 0f, 0f, layerPaint)
        }
    }

    fun flatten(): Bitmap {
        val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.drawColor(Color.WHITE); composite(c)
        return out
    }

    private fun drawSegment(s: Stroke, a: StrokePoint, b: StrokePoint) {
        val target = layers.firstOrNull { it.id == s.layerId }?.canvas ?: return
        val pr = (a.pressure + b.pressure) / 2f
        val width: Float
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
        target.drawLine(a.x, a.y, b.x, b.y, paint)
    }
}
