// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import app.studiopaint.input.StrokePoint

enum class BrushKind(val label: String) { PENCIL("Pencil"), INK("Ink"), MARKER("Marker"), AIRBRUSH("Airbrush") }

/** The stroke being drawn right now. Only the parameters and the last point are kept: undo uses tile diffs, not replay. */
class Stroke(
    val layerId: Int, val color: Int, val baseSize: Float, val erase: Boolean,
    val brush: BrushKind, val alpha: Float, var last: StrokePoint,
    /** Distance between dabs as a fraction of the brush width; 0 = a continuous line. */
    val spacing: Float = 0f,
) { var carry = 0f }

/**
 * One raster layer: a single bitmap in memory, tracked as a grid of 256 px tiles.
 * [changed] lists the tiles modified since the last snapshot, so saving only handles what changed.
 */
class Layer(val id: Int, var name: String, w: Int, h: Int) {
    var visible = true
    var opacity = 1f
    var bitmap: Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); private set
    var canvas = Canvas(bitmap); private set
    val changed = HashSet<Long>()
    private val srcPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }

    /** Grow the layer keeping its pixels. */
    fun resize(w: Int, h: Int) {
        val nb = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(nb); c.drawBitmap(bitmap, 0f, 0f, null)
        bitmap = nb; canvas = c
        markAllChanged()
    }
    /** Use a decoded bitmap (must be mutable) as this layer's pixels. */
    fun adopt(b: Bitmap) { bitmap = if (b.isMutable) b else b.copy(Bitmap.Config.ARGB_8888, true); canvas = Canvas(bitmap); markAllChanged() }

    fun allKeys(): List<Long> =
        ArrayList<Long>().also { for (ty in 0 until TileGrid.count(bitmap.height)) for (tx in 0 until TileGrid.count(bitmap.width)) it += TileGrid.key(tx, ty) }
    fun markAllChanged() { changed.clear(); changed.addAll(allKeys()) }

    private fun rect(key: Long): Rect {
        val l = TileGrid.tx(key) * TileGrid.SIZE; val t = TileGrid.ty(key) * TileGrid.SIZE
        return Rect(l, t, minOf(l + TileGrid.SIZE, bitmap.width), minOf(t + TileGrid.SIZE, bitmap.height))
    }
    /** An independent copy of one tile's pixels. */
    fun copyTile(key: Long): Bitmap {
        val r = rect(key)
        val out = Bitmap.createBitmap(r.width(), r.height(), Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(bitmap, r, Rect(0, 0, r.width(), r.height()), null)
        return out
    }
    /** Replace one tile's pixels exactly (transparent pixels included). */
    fun pasteTile(key: Long, tile: Bitmap) {
        val r = rect(key)
        canvas.drawBitmap(tile, r.left.toFloat(), r.top.toFloat(), srcPaint)
    }
    /** Copies of the tiles to save (everything when [full]); clears the change list. */
    fun takeTiles(full: Boolean): List<Pair<Long, Bitmap>> {
        val keys = if (full) allKeys() else changed.toList()
        changed.clear()
        return keys.map { it to copyTile(it) }
    }
}

/**
 * The document: a stack of raster layers (index 0 = bottom).
 * Undo and redo are global. Each finished stroke stores the tiles it touched as they were before it
 * (a tile diff); undo and redo swap those tiles back, so they cost the same however long the history is.
 * History is capped at [HISTORY_BYTES]; the oldest strokes are forgotten first.
 * Layer add / delete / reorder are not undoable yet.
 */
class DrawingState(width: Int, height: Int) {
    var width: Int = width; private set
    var height: Int = height; private set
    val layers = ArrayList<Layer>()
    var activeIndex = 0
        private set
    private var nextId = 1

    private class Edit(val layerId: Int, val tiles: HashMap<Long, Bitmap> = HashMap()) {
        val bytes: Long get() = tiles.values.sumOf { it.byteCount.toLong() }
    }
    private val done = ArrayList<Edit>()
    private val redoStack = ArrayList<Edit>()
    private var historyBytes = 0L
    private var pending: Edit? = null
    var current: Stroke? = null
        private set

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND; style = Paint.Style.STROKE }
    private val clear = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    private val layerPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    init { layers += Layer(nextId++, "Layer 1", width, height) }

    val active: Layer get() = layers[activeIndex]
    val canUndo get() = done.isNotEmpty()
    val canRedo get() = redoStack.isNotEmpty()

    private fun dropHistory() { done.clear(); redoStack.clear(); historyBytes = 0L }

    /** Replace the layers with loaded ones (project open). History starts empty. */
    fun restore(loaded: List<Layer>, active: Int) {
        if (loaded.isEmpty()) return
        layers.clear(); layers.addAll(loaded)
        nextId = loaded.maxOf { it.id } + 1
        activeIndex = active.coerceIn(0, layers.size - 1)
        dropHistory(); current = null; pending = null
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
        done.removeAll { if (it.layerId == id) { historyBytes -= it.bytes; true } else false }
        redoStack.removeAll { if (it.layerId == id) { historyBytes -= it.bytes; true } else false }
        activeIndex = activeIndex.coerceAtMost(layers.size - 1)
        return true
    }
    fun moveActive(up: Boolean) {
        val to = if (up) activeIndex + 1 else activeIndex - 1
        if (to !in layers.indices) return
        val l = layers.removeAt(activeIndex); layers.add(to, l); activeIndex = to
    }

    /** The view got bigger (rotation, insets): grow every layer so the whole view can be drawn on. Clears undo history. */
    fun ensureSize(w: Int, h: Int) {
        if (w <= width && h <= height) return
        width = maxOf(w, width); height = maxOf(h, height)
        layers.forEach { it.resize(width, height) }
        dropHistory()
        if (current != null) pending = Edit(current!!.layerId)
    }

    // ---- drawing ----
    fun begin(color: Int, size: Float, erase: Boolean, brush: BrushKind, alpha: Float, p: StrokePoint, spacing: Float = 0f) {
        current = Stroke(active.id, color, size, erase, brush, alpha, p, spacing)
        pending = Edit(active.id)
        redoStack.forEach { historyBytes -= it.bytes }; redoStack.clear()
    }

    fun extend(p: StrokePoint) {
        val s = current ?: return
        val prev = s.last
        s.last = p
        drawSegment(s, prev, p)
    }

    fun commit() {
        val e = pending
        if (e != null && e.tiles.isNotEmpty()) {
            done += e; historyBytes += e.bytes
            while (historyBytes > HISTORY_BYTES && done.size > 1) historyBytes -= done.removeAt(0).bytes
        }
        pending = null; current = null
    }

    /** Palm rejection or a gesture cancelled the stroke: put its tiles back as they were. */
    fun cancelCurrent() {
        pending?.let { swap(it) }
        pending = null; current = null
    }

    fun undo() { if (done.isNotEmpty()) { val e = done.removeAt(done.lastIndex); swap(e); redoStack += e } }
    fun redo() { if (redoStack.isNotEmpty()) { val e = redoStack.removeAt(redoStack.lastIndex); swap(e); done += e } }
    fun clearAll() {
        dropHistory(); current = null; pending = null
        layers.forEach { it.bitmap.eraseColor(0); it.markAllChanged() }
    }

    /** Exchange the stored tiles with the layer's current ones: the same step serves undo and redo. */
    private fun swap(e: Edit) {
        val l = layers.firstOrNull { it.id == e.layerId } ?: return
        for (k in e.tiles.keys.toList()) {
            val now = l.copyTile(k)
            l.pasteTile(k, e.tiles.getValue(k))
            e.tiles[k] = now
            l.changed += k
        }
    }

    /** Remember the tiles a segment is about to touch (first touch only), and mark them for saving. */
    private fun touch(l: Layer, a: StrokePoint, b: StrokePoint, pad: Float) {
        val r = TileGrid.range(minOf(a.x, b.x) - pad, minOf(a.y, b.y) - pad, maxOf(a.x, b.x) + pad, maxOf(a.y, b.y) + pad,
            l.bitmap.width, l.bitmap.height) ?: return
        val edit = pending
        for (ty in r[1]..r[3]) for (tx in r[0]..r[2]) {
            val k = TileGrid.key(tx, ty)
            if (edit != null && !edit.tiles.containsKey(k)) edit.tiles[k] = l.copyTile(k)
            l.changed += k
        }
    }

    /** A small preview of the visible layers on white, for the gallery. */
    fun thumbnail(maxDim: Int): Bitmap {
        val scale = maxDim.toFloat() / maxOf(width, height)
        val out = Bitmap.createBitmap(maxOf(1, (width * scale).toInt()), maxOf(1, (height * scale).toInt()), Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.drawColor(Color.WHITE); c.scale(scale, scale)
        composite(c)
        return out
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

    private var blurR = -1f
    private var blur: BlurMaskFilter? = null

    /** Sets up [paint] for one pressure value and returns the brush width. */
    private fun configure(s: Stroke, pr: Float): Float {
        val w: Float
        var alpha = s.alpha
        paint.maskFilter = null
        paint.strokeCap = Paint.Cap.ROUND
        if (s.erase) {
            w = s.baseSize * (0.4f + 0.6f * pr) * 1.5f
        } else when (s.brush) {
            BrushKind.PENCIL -> { w = s.baseSize * 0.5f * (0.2f + 0.8f * pr); alpha *= 0.55f + 0.45f * pr }
            BrushKind.INK -> w = s.baseSize * (0.1f + 0.9f * pr)
            BrushKind.MARKER -> { w = s.baseSize * 1.6f; paint.strokeCap = Paint.Cap.SQUARE }
            BrushKind.AIRBRUSH -> {
                w = s.baseSize * 1.5f * (0.3f + 0.7f * pr); alpha *= 0.3f
                val r = maxOf(1f, w * 0.6f)
                if (blur == null || kotlin.math.abs(r - blurR) > 0.5f) { blur = BlurMaskFilter(r, BlurMaskFilter.Blur.NORMAL); blurR = r }
                paint.maskFilter = blur
            }
        }
        paint.xfermode = if (s.erase) clear else null
        paint.color = s.color
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255f).toInt()
        paint.strokeWidth = maxOf(1f, w)
        return w
    }

    private fun drawSegment(s: Stroke, a: StrokePoint, b: StrokePoint) {
        val layer = layers.firstOrNull { it.id == s.layerId } ?: return
        val canvas = layer.canvas
        val w = configure(s, (a.pressure + b.pressure) / 2f)
        touch(layer, a, b, w * 1.5f + (if (paint.maskFilter != null) w * 1.5f else 0f) + 2f)
        if (s.spacing <= 0f) { canvas.drawLine(a.x, a.y, b.x, b.y, paint); return }

        // dabs along the segment; s.carry keeps the distance to the next dab across segments
        paint.style = Paint.Style.FILL
        val dx = b.x - a.x; val dy = b.y - a.y
        val dist = kotlin.math.hypot(dx, dy)
        var d = s.carry
        while (d <= dist) {
            val t = if (dist > 0f) d / dist else 0f
            val ww = configure(s, a.pressure + (b.pressure - a.pressure) * t)
            val x = a.x + dx * t; val y = a.y + dy * t
            if (s.brush == BrushKind.MARKER && !s.erase) canvas.drawRect(x - ww / 2f, y - ww / 2f, x + ww / 2f, y + ww / 2f, paint)
            else canvas.drawCircle(x, y, maxOf(0.5f, ww / 2f), paint)
            d += maxOf(1f, ww * s.spacing)
        }
        s.carry = d - dist
        paint.style = Paint.Style.STROKE
    }

    companion object { const val HISTORY_BYTES = 96L * 1024 * 1024 }
}
