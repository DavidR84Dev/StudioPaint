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
import app.studiopaint.input.Symmetry

/** How a layer mixes with what is under it. Normal = null. */
enum class LayerBlend(val mode: PorterDuff.Mode?) {
    NORMAL(null), MULTIPLY(PorterDuff.Mode.MULTIPLY), SCREEN(PorterDuff.Mode.SCREEN), OVERLAY(PorterDuff.Mode.OVERLAY),
    DARKEN(PorterDuff.Mode.DARKEN), LIGHTEN(PorterDuff.Mode.LIGHTEN), ADD(PorterDuff.Mode.ADD);
    val xfer: PorterDuffXfermode? by lazy { mode?.let { PorterDuffXfermode(it) } }
    fun next(): LayerBlend = values()[(ordinal + 1) % values().size]
    companion object { fun of(name: String?): LayerBlend = values().firstOrNull { it.name == name } ?: NORMAL }
}

enum class BrushKind(val label: String) { PENCIL("Pencil"), INK("Ink"), MARKER("Marker"), AIRBRUSH("Airbrush") }

/** The stroke being drawn right now. Only the parameters and the last point are kept: undo uses tile diffs, not replay. */
class Stroke(
    val layerId: Int, val color: Int, val baseSize: Float, val erase: Boolean,
    val brush: BrushKind, val alpha: Float, var last: StrokePoint, val lock: Boolean = false,
    /** Distance between dabs as a fraction of the brush width; 0 = a continuous line. */
    val spacing: Float = 0f,
) { var carry = 0f }

/** One 256 x 256 block of pixels with the Canvas that draws into it. */
class Tile(val bitmap: Bitmap) {
    val canvas = Canvas(bitmap)
    companion object {
        fun blank() = Tile(Bitmap.createBitmap(TileGrid.SIZE, TileGrid.SIZE, Bitmap.Config.ARGB_8888))
    }
    fun copy() = Tile(bitmap.copy(Bitmap.Config.ARGB_8888, true))
    val bytes: Long get() = bitmap.byteCount.toLong()
}

/**
 * One raster layer, stored sparsely as 256 px tiles: a tile only exists once something was drawn on it,
 * so an empty layer costs nothing and a big canvas costs only what is painted.
 * [changed] lists the tiles modified since the last snapshot, so saving only handles what changed.
 */
class Layer(val id: Int, var name: String) {
    var visible = true
    var opacity = 1f
    var blend = LayerBlend.NORMAL
    /** When on, painting only changes pixels that already have colour (their transparency is kept). */
    var alphaLock = false
    val tiles = HashMap<Long, Tile>()
    val changed = HashSet<Long>()
    private val srcPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }

    fun allKeys(): List<Long> = tiles.keys.toList()
    fun markAllChanged() { changed.clear(); changed.addAll(tiles.keys) }
    fun tile(key: Long, create: Boolean): Tile? = tiles[key] ?: if (create) Tile.blank().also { tiles[key] = it } else null

    /** Put a decoded tile (any size up to 256 px) at [key], replacing what was there. */
    fun pasteTile(key: Long, bmp: Bitmap) {
        val t = Tile.blank()
        t.canvas.drawBitmap(bmp, 0f, 0f, srcPaint)
        tiles[key] = t
    }
    /** Use a decoded full-size bitmap (old project format) as this layer's pixels, keeping only tiles with content. */
    fun adopt(b: Bitmap) {
        tiles.clear()
        for (ty in 0 until TileGrid.count(b.height)) for (tx in 0 until TileGrid.count(b.width)) {
            val t = Tile.blank()
            t.canvas.drawBitmap(b, -(tx * TileGrid.SIZE).toFloat(), -(ty * TileGrid.SIZE).toFloat(), srcPaint)
            if (!isBlank(t.bitmap)) tiles[TileGrid.key(tx, ty)] = t else t.bitmap.recycle()
        }
        b.recycle()
        markAllChanged()
    }
    /** Copies of the tiles to save (everything when [full]); a null bitmap means the tile is now empty. Clears the change list. */
    fun takeTiles(full: Boolean): List<Pair<Long, Bitmap?>> {
        val keys = if (full) allKeys() else changed.toList()
        changed.clear()
        return keys.map { k -> k to tiles[k]?.bitmap?.copy(Bitmap.Config.ARGB_8888, false) }
    }

    companion object {
        fun isBlank(b: Bitmap): Boolean {
            val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
            return px.all { it == 0 }
        }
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

    /** Tiles as they were before a stroke; null = the tile did not exist (it was empty). */
    private class Edit(val layerId: Int, val tiles: HashMap<Long, Tile?> = HashMap()) {
        val bytes: Long get() = tiles.values.sumOf { it?.bytes ?: 0L }
    }
    private val done = ArrayList<Edit>()
    private val redoStack = ArrayList<Edit>()
    private var historyBytes = 0L
    private var pending: Edit? = null
    var current: Stroke? = null
        private set

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = Paint.Join.ROUND; style = Paint.Style.STROKE }
    private val clear = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
    private val srcAtop = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    // no anti-aliasing: tiles are drawn edge to edge and AA on their borders would show hairline seams when zoomed or rotated
    private val layerPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    init { layers += Layer(nextId++, "Layer 1") }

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
        val l = Layer(nextId, "Layer " + nextId); nextId++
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

    /** The view got bigger (rotation, insets): grow the document so the whole view can be drawn on. Layers are sparse, so nothing is copied and undo is kept. */
    fun ensureSize(w: Int, h: Int) {
        width = maxOf(w, width); height = maxOf(h, height)
    }

    // ---- drawing ----
    /** Set before [begin]: every stroke is repeated by the symmetry (one copy when off). */
    var symmetry = Symmetry()
    private val strokes = ArrayList<Stroke>()
    private val xy = FloatArray(2)

    fun begin(color: Int, size: Float, erase: Boolean, brush: BrushKind, alpha: Float, p: StrokePoint, spacing: Float = 0f) {
        val lock = active.alphaLock && !erase
        strokes.clear()
        for (i in 0 until symmetry.count) {
            symmetry.map(i, p.x, p.y, xy)
            strokes += Stroke(active.id, color, size, erase, brush, alpha, p.copy(x = xy[0], y = xy[1]), lock = lock, spacing = spacing)
        }
        current = strokes[0]
        pending = Edit(active.id)
        redoStack.forEach { historyBytes -= it.bytes }; redoStack.clear()
    }

    fun extend(p: StrokePoint) {
        if (current == null) return
        for (i in strokes.indices) {
            val s = strokes[i]
            symmetry.map(i, p.x, p.y, xy)
            val q = p.copy(x = xy[0], y = xy[1])
            val prev = s.last
            s.last = q
            drawSegment(s, prev, q)
        }
    }

    fun commit() {
        val e = pending
        if (e != null && e.tiles.isNotEmpty()) {
            done += e; historyBytes += e.bytes
            while (historyBytes > HISTORY_BYTES && done.size > 1) historyBytes -= done.removeAt(0).bytes
        }
        pending = null; current = null; strokes.clear()
    }

    /** Palm rejection or a gesture cancelled the stroke: put its tiles back as they were. */
    fun cancelCurrent() {
        pending?.let { swap(it) }
        pending = null; current = null; strokes.clear()
    }

    fun undo() { if (done.isNotEmpty()) { val e = done.removeAt(done.lastIndex); swap(e); redoStack += e } }
    fun redo() { if (redoStack.isNotEmpty()) { val e = redoStack.removeAt(redoStack.lastIndex); swap(e); done += e } }
    fun clearAll() {
        dropHistory(); current = null; pending = null
        layers.forEach { it.markAllChanged(); it.tiles.values.forEach { t -> t.bitmap.recycle() }; it.tiles.clear() }
    }

    /** Exchange the stored tiles with the layer's current ones: the same step serves undo and redo. No pixels are copied. */
    private fun swap(e: Edit) {
        val l = layers.firstOrNull { it.id == e.layerId } ?: return
        for (k in e.tiles.keys.toList()) {
            val now = l.tiles[k]
            val before = e.tiles[k]
            if (before == null) l.tiles.remove(k) else l.tiles[k] = before
            e.tiles[k] = now
            l.changed += k
        }
    }

    /**
     * Remember the tiles a segment is about to touch (first touch only), mark them for saving, and return their keys.
     * An eraser never creates tiles: where nothing exists there is nothing to erase.
     */
    private fun touch(l: Layer, a: StrokePoint, b: StrokePoint, pad: Float, create: Boolean): List<Long> {
        val r = TileGrid.range(minOf(a.x, b.x) - pad, minOf(a.y, b.y) - pad, maxOf(a.x, b.x) + pad, maxOf(a.y, b.y) + pad,
            width, height) ?: return emptyList()
        val edit = pending
        val keys = ArrayList<Long>()
        for (ty in r[1]..r[3]) for (tx in r[0]..r[2]) {
            val k = TileGrid.key(tx, ty)
            val existing = l.tiles[k]
            if (existing == null && !create) continue
            if (edit != null && !edit.tiles.containsKey(k)) edit.tiles[k] = existing?.copy()
            if (existing == null) l.tile(k, true)
            l.changed += k
            keys += k
        }
        return keys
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
        c.save()
        c.clipRect(0, 0, width, height)
        val n = TileGrid.SIZE.toFloat()
        for (l in layers) if (l.visible) {
            layerPaint.alpha = (l.opacity.coerceIn(0f, 1f) * 255f).toInt()
            layerPaint.xfermode = l.blend.xfer
            for ((k, t) in l.tiles) {
                val x = (TileGrid.tx(k) * TileGrid.SIZE).toFloat(); val y = (TileGrid.ty(k) * TileGrid.SIZE).toFloat()
                if (!c.quickReject(x, y, x + n, y + n)) c.drawBitmap(t.bitmap, x, y, layerPaint)
            }
        }
        c.restore()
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
        paint.xfermode = if (s.erase) clear else if (s.lock) srcAtop else null
        paint.color = s.color
        paint.alpha = (alpha.coerceIn(0f, 1f) * 255f).toInt()
        paint.strokeWidth = maxOf(1f, w)
        return w
    }

    private class Dab(val x: Float, val y: Float, val pressure: Float)
    private val dabs = ArrayList<Dab>()

    private fun drawSegment(s: Stroke, a: StrokePoint, b: StrokePoint) {
        val layer = layers.firstOrNull { it.id == s.layerId } ?: return
        val w = configure(s, (a.pressure + b.pressure) / 2f)
        val keys = touch(layer, a, b, w * 1.5f + (if (paint.maskFilter != null) w * 1.5f else 0f) + 2f, !s.erase && !s.lock)
        if (keys.isEmpty()) { if (s.spacing > 0f) advanceDabs(s, a, b); return }

        if (s.spacing <= 0f) {
            for (k in keys) {
                val t = layer.tiles[k] ?: continue
                val ox = (TileGrid.tx(k) * TileGrid.SIZE).toFloat(); val oy = (TileGrid.ty(k) * TileGrid.SIZE).toFloat()
                t.canvas.drawLine(a.x - ox, a.y - oy, b.x - ox, b.y - oy, paint)
            }
            return
        }
        // dabs along the segment; s.carry keeps the distance to the next dab across segments
        val list = advanceDabs(s, a, b)
        paint.style = Paint.Style.FILL
        for (k in keys) {
            val t = layer.tiles[k] ?: continue
            val ox = (TileGrid.tx(k) * TileGrid.SIZE).toFloat(); val oy = (TileGrid.ty(k) * TileGrid.SIZE).toFloat()
            for (d in list) {
                val ww = configure(s, d.pressure)
                val r = ww * (if (paint.maskFilter != null) 1.6f else 0.8f) + 2f
                if (d.x + r < ox || d.x - r > ox + TileGrid.SIZE || d.y + r < oy || d.y - r > oy + TileGrid.SIZE) continue
                val x = d.x - ox; val y = d.y - oy
                if (s.brush == BrushKind.MARKER && !s.erase) t.canvas.drawRect(x - ww / 2f, y - ww / 2f, x + ww / 2f, y + ww / 2f, paint)
                else t.canvas.drawCircle(x, y, maxOf(0.5f, ww / 2f), paint)
            }
        }
        paint.style = Paint.Style.STROKE
    }

    /** Positions of the dabs along a segment; moves the stroke's carry so spacing is steady across segments. */
    private fun advanceDabs(s: Stroke, a: StrokePoint, b: StrokePoint): List<Dab> {
        dabs.clear()
        val dx = b.x - a.x; val dy = b.y - a.y
        val dist = kotlin.math.hypot(dx, dy)
        var d = s.carry
        while (d <= dist) {
            val t = if (dist > 0f) d / dist else 0f
            val pr = a.pressure + (b.pressure - a.pressure) * t
            dabs += Dab(a.x + dx * t, a.y + dy * t, pr)
            d += maxOf(1f, widthOf(s, pr) * s.spacing)
        }
        s.carry = d - dist
        return dabs
    }

    /** Brush width for a pressure value, without touching the shared paint. */
    private fun widthOf(s: Stroke, pr: Float): Float = if (s.erase) s.baseSize * (0.4f + 0.6f * pr) * 1.5f else when (s.brush) {
        BrushKind.PENCIL -> s.baseSize * 0.5f * (0.2f + 0.8f * pr)
        BrushKind.INK -> s.baseSize * (0.1f + 0.9f * pr)
        BrushKind.MARKER -> s.baseSize * 1.6f
        BrushKind.AIRBRUSH -> s.baseSize * 1.5f * (0.3f + 0.7f * pr)
    }

    companion object { const val HISTORY_BYTES = 96L * 1024 * 1024 }
}
