// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Matrix
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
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

enum class BrushKind(val label: String) { PENCIL("Pencil"), INK("Ink"), GPEN("G-pen"), MARKER("Marker"), AIRBRUSH("Airbrush"), WATERCOLOR("Watercolor") }

/** The stroke being drawn right now. Only the parameters and the last point are kept: undo uses tile diffs, not replay. */
class Stroke(
    val layerId: Int, val color: Int, val baseSize: Float, val erase: Boolean,
    val brush: BrushKind, val alpha: Float, var last: StrokePoint, val lock: Boolean = false,
    /** Distance between dabs as a fraction of the brush width; 0 = a continuous line. */
    val spacing: Float = 0f,
) {
    var carry = 0f
    /** Watercolor only: this stroke's own "how much paint" per tile (grey = amount), merged with the max rule so a stroke never builds up on itself. */
    val wash = HashMap<Long, Tile>()
}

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
    /** Colouring-page outlines: the paint bucket treats this layer's pixels as walls. */
    var lineArt = false
    /** Clipped to the layer below: only shows where that layer has paint (fabric on a garment, tone inside a shape). */
    var clip = false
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
    val canUndo get() = done.isNotEmpty() || floating != null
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

    /** Adds a line-art layer on top (colouring pages); the active layer stays the one below. */
    fun addLineArtLayer(bitmap: Bitmap) {
        val l = Layer(nextId++, "Lines"); l.lineArt = true; l.adopt(bitmap)
        layers += l
    }
    /** Puts an image (already document-sized) in a new layer above the active one, without changing which layer is active. */
    fun addImageLayer(name: String, bitmap: Bitmap, opacity: Float) {
        val l = Layer(nextId++, name); l.opacity = opacity; l.adopt(bitmap)
        layers.add(activeIndex + 1, l)
    }
    val hasLineArt: Boolean get() = layers.any { it.lineArt }

    /**
     * Paint bucket: fills the region around (x, y) of the active layer, stopping at the line-art layer's lines.
     * Returns false if there is nothing to fill there (outside, on a line, no line art, or the active layer is the lines).
     */
    fun fill(x: Int, y: Int, color: Int): Boolean {
        val target = active
        if (target.lineArt) return false
        val w = width; val h = height
        val solid = color or (0xFF shl 24)
        val mask = regionAt(x, y, 40, false, solid) ?: return false
        val px = IntArray(TileGrid.SIZE * TileGrid.SIZE)
        val edit = Edit(target.id)
        for (ty in 0 until TileGrid.count(h)) for (tx in 0 until TileGrid.count(w)) {
            val ox = tx * TileGrid.SIZE; val oy = ty * TileGrid.SIZE
            var any = false
            loop@ for (j in 0 until TileGrid.SIZE) { val yy = oy + j; if (yy >= h) break
                for (i in 0 until TileGrid.SIZE) { val xx = ox + i; if (xx >= w) break
                    if (mask[yy * w + xx]) { any = true; break@loop } } }
            if (!any) continue
            val k = TileGrid.key(tx, ty)
            val existing = target.tiles[k]
            edit.tiles[k] = existing?.copy()
            val t = existing ?: target.tile(k, true)!!
            t.bitmap.getPixels(px, 0, TileGrid.SIZE, 0, 0, TileGrid.SIZE, TileGrid.SIZE)
            for (j in 0 until TileGrid.SIZE) { val yy = oy + j; if (yy >= h) break
                for (i in 0 until TileGrid.SIZE) { val xx = ox + i; if (xx >= w) break
                    if (mask[yy * w + xx]) px[j * TileGrid.SIZE + i] = solid } }
            t.bitmap.setPixels(px, 0, TileGrid.SIZE, 0, 0, TileGrid.SIZE, TileGrid.SIZE)
            target.changed += k
        }
        pending = edit
        redoStack.forEach { historyBytes -= it.bytes }; redoStack.clear()
        commit()
        return true
    }

    private fun layerPixels(l: Layer): IntArray {
        val w = width; val h = height
        val argb = IntArray(w * h)
        val px = IntArray(TileGrid.SIZE * TileGrid.SIZE)
        for ((k, t) in l.tiles) {
            val ox = TileGrid.tx(k) * TileGrid.SIZE; val oy = TileGrid.ty(k) * TileGrid.SIZE
            t.bitmap.getPixels(px, 0, TileGrid.SIZE, 0, 0, TileGrid.SIZE, TileGrid.SIZE)
            for (j in 0 until TileGrid.SIZE) { val yy = oy + j; if (yy >= h) break
                for (i in 0 until TileGrid.SIZE) { val xx = ox + i; if (xx >= w) break
                    argb[yy * w + xx] = px[j * TileGrid.SIZE + i] } }
        }
        return argb
    }

    /**
     * The connected region around (x, y): with line-art layers present (and the active layer not one of them) the region is
     * bounded by their lines; otherwise it is every connected pixel within [tol] of the tapped colour, on the active layer or,
     * with [allLayers], on what is visible. Null when outside, on a wall, or when the tapped colour equals [skipSeed].
     */
    private fun regionAt(x: Int, y: Int, tol: Int, allLayers: Boolean, skipSeed: Int?): BooleanArray? {
        if (x !in 0 until width || y !in 0 until height) return null
        val target = active
        val w = width; val h = height
        val walls = if (allLayers || target.lineArt) emptyList() else layers.filter { it.lineArt }
        val barrier = BooleanArray(w * h)
        val px = IntArray(TileGrid.SIZE * TileGrid.SIZE)
        if (walls.isEmpty()) {
            val argb = if (allLayers) { val f = flatten(); val a = IntArray(w * h); f.getPixels(a, 0, w, 0, 0, w, h); f.recycle(); a } else layerPixels(target)
            val seed = argb[y * w + x]
            if (skipSeed != null && seed == skipSeed) return null
            for (i in barrier.indices) barrier[i] = !FloodFill.similar(argb[i], seed, tol)
        }
        for (l in walls) for ((k, t) in l.tiles) {
            val ox = TileGrid.tx(k) * TileGrid.SIZE; val oy = TileGrid.ty(k) * TileGrid.SIZE
            t.bitmap.getPixels(px, 0, TileGrid.SIZE, 0, 0, TileGrid.SIZE, TileGrid.SIZE)
            for (j in 0 until TileGrid.SIZE) { val yy = oy + j; if (yy >= h) break
                for (i in 0 until TileGrid.SIZE) { val xx = ox + i; if (xx >= w) break
                    if ((px[j * TileGrid.SIZE + i] ushr 24) > 60) barrier[yy * w + xx] = true } }
        }
        val region = FloodFill.region(barrier, w, h, x, y) ?: return null
        return FloodFill.underLines(region, barrier, w, h, if (walls.isEmpty()) 1 else 2)
    }

    /** Alpha mask (ALPHA_8) of a region, sized to its bounding box; fills [bounds] with that box. Null if the region is empty. */
    private fun maskFromRegion(region: BooleanArray, bounds: RectF): Bitmap? {
        val w = width; val h = height
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) for (x in 0 until w) if (region[y * w + x]) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y }
        if (x1 < 0) return null
        val bw = x1 - x0 + 1; val bh = y1 - y0 + 1
        val bytes = ByteArray(bw * bh)
        for (y in 0 until bh) for (x in 0 until bw) if (region[(y0 + y) * w + x0 + x]) bytes[y * bw + x] = -1
        val m = Bitmap.createBitmap(bw, bh, Bitmap.Config.ALPHA_8)
        m.copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(bytes))
        bounds.set(x0.toFloat(), y0.toFloat(), (x1 + 1).toFloat(), (y1 + 1).toFloat())
        return m
    }

    /** Paint bucket with a pattern (or any paint) instead of a flat colour: same region rules as [fill]. */
    fun fillRegionPaint(x: Int, y: Int, paint: Paint): Boolean {
        if (active.lineArt) return false
        commitFloat()
        val region = regionAt(x, y, 40, false, null) ?: return false
        val b = RectF(); val mask = maskFromRegion(region, b) ?: return false
        val ok = paintThroughMask(mask, b, paint); mask.recycle()
        return ok
    }

    /** Magic wand: selects the region around (x, y) (see [regionAt]); false and no selection when there is none. */
    fun wand(x: Int, y: Int, tol: Int, allLayers: Boolean): Boolean {
        commitFloat()
        val region = regionAt(x, y, tol, allLayers, null)
        val b = RectF()
        val m = if (region == null) null else maskFromRegion(region, b)
        if (m == null) { clearSelection(); return false }
        selBitmap?.recycle(); selBitmap = m; selection = null; selectionBounds.set(b)
        return true
    }

    /** Draws [paint] over [b] (the whole page when there is no mask) through [mask], onto the active layer: one undo step. */
    private fun paintThroughMask(mask: Bitmap?, b: RectF, paint: Paint): Boolean {
        commitFloat()
        val l = active
        val bw = b.width().toInt(); val bh = b.height().toInt()
        if (bw < 1 || bh < 1) return false
        return paintCanvasThroughMask(mask, b) { it.drawRect(b, paint) }
    }

    private fun paintCanvasThroughMask(mask: Bitmap?, b: RectF, draw: (Canvas) -> Unit): Boolean {
        val l = active
        val bw = b.width().toInt(); val bh = b.height().toInt()
        if (bw < 1 || bh < 1) return false
        val out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.translate(-b.left, -b.top); draw(c); c.setMatrix(null)
        if (mask != null) c.drawBitmap(mask, 0f, 0f, dstIn)
        val e = Edit(l.id); val m = Matrix(); m.postTranslate(b.left, b.top)
        pasteBitmap(l, out, m, e, if (l.alphaLock) srcAtopPaint else smooth, !l.alphaLock)
        out.recycle(); pushEdit(e)
        return true
    }

    /** The area effects like speed lines work on: the selection's box, or the whole page. */
    fun effectBounds(): RectF = if (hasSelection) RectF(selectionBounds) else RectF(0f, 0f, width.toFloat(), height.toFloat())

    /** Fills polygons (x,y,x,y,... each) with a colour on the active layer, inside the selection if there is one. One undo step. */
    fun fillPolygons(polys: List<FloatArray>, color: Int, alpha: Float): Boolean {
        commitFloat()
        val b = effectBounds()
        val mask = if (hasSelection) selMask() else null
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color or (0xFF shl 24); this.alpha = (alpha.coerceIn(0f, 1f) * 255f).toInt(); style = Paint.Style.FILL }
        val path = Path()
        for (poly in polys) {
            path.moveTo(poly[0], poly[1]); var i = 2
            while (i < poly.size) { path.lineTo(poly[i], poly[i + 1]); i += 2 }
            path.close()
        }
        val ok = paintCanvasThroughMask(mask, b) { it.drawPath(path, p) }
        mask?.recycle()
        return ok
    }

    /** Adds a bottom layer with white panels framed in black; art layers above can be clipped to it. The active layer stays active. */
    fun addPanelLayer(rects: List<FloatArray>, border: Float): Layer {
        commitFloat()
        val l = Layer(nextId++, "Panels")
        val fill = Paint().apply { color = Color.WHITE; style = Paint.Style.FILL }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeWidth = border; strokeJoin = Paint.Join.MITER }
        for (r in rects) {
            val bounds = RectF(r[0] - border, r[1] - border, r[2] + border, r[3] + border)
            for (k in keysIn(bounds)) {
                val t = l.tile(k, true) ?: continue
                t.canvas.save(); t.canvas.translate(-(TileGrid.tx(k) * TileGrid.SIZE).toFloat(), -(TileGrid.ty(k) * TileGrid.SIZE).toFloat())
                t.canvas.drawRect(r[0], r[1], r[2], r[3], fill)
                t.canvas.drawRect(r[0] + border / 2f, r[1] + border / 2f, r[2] - border / 2f, r[3] - border / 2f, line)
                t.canvas.restore(); l.changed += k
            }
        }
        layers.add(0, l); activeIndex++
        return l
    }

    /** Fills the selection with [paint] (pattern or gradient). */
    fun fillSelectionWith(paint: Paint): Boolean {
        commitFloat()
        if (!hasSelection) return false
        val b = RectF(selectionBounds); val mask = selMask()
        val ok = paintThroughMask(mask, b, paint); mask.recycle()
        return ok
    }

    /** Applies a gradient paint to the selection, or to the whole page when nothing is selected. */
    fun fillGradient(paint: Paint): Boolean =
        if (hasSelection) fillSelectionWith(paint) else paintThroughMask(null, RectF(0f, 0f, width.toFloat(), height.toFloat()), paint)

    // ---- layers ----
    fun select(i: Int) { if (i in layers.indices) { commitFloat(); activeIndex = i } }
    fun addLayer() {
        commitFloat()
        val l = Layer(nextId, "Layer " + nextId); nextId++
        layers.add(activeIndex + 1, l); activeIndex++
    }
    fun deleteActive(): Boolean {
        if (layers.size <= 1) return false
        commitFloat()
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
        commitFloat()
        val l = layers.removeAt(activeIndex); layers.add(to, l); activeIndex = to
    }

    /** The view got bigger (rotation, insets): grow the document so the whole view can be drawn on. Layers are sparse, so nothing is copied and undo is kept. */
    fun ensureSize(w: Int, h: Int) {
        width = maxOf(w, width); height = maxOf(h, height)
    }

    // ---- selection and floating pixels ----
    /** Pixels lifted from the active layer, shown on top of it until applied. [matrix] maps bitmap pixels to the page. */
    class Floating(val bitmap: Bitmap, var cx: Float, var cy: Float, val originX: Float, val originY: Float) {
        var scale = 1f; var rot = 0f; var flipH = false; var flipV = false
        fun matrix(): Matrix {
            val m = Matrix()
            m.postTranslate(-bitmap.width / 2f, -bitmap.height / 2f)
            m.postScale(scale * (if (flipH) -1f else 1f), scale * (if (flipV) -1f else 1f))
            m.postRotate(rot)
            m.postTranslate(cx, cy)
            return m
        }
    }
    /** The selection outline in page coordinates, or null. */
    var selection: Path? = null
        private set
    private var selBitmap: Bitmap? = null
    /** The wand's selection mask (ALPHA_8, sized to [selectionBounds]); the lasso, rectangle and oval use [selection] instead. */
    val selectionBitmap: Bitmap? get() = selBitmap
    val hasSelection: Boolean get() = selection != null || selBitmap != null
    private fun selMask(): Bitmap = selBitmap?.copy(Bitmap.Config.ALPHA_8, false) ?: maskOf(selection!!, selectionBounds)
    val selectionBounds = RectF()
    var floating: Floating? = null
        private set
    private var floatEdit: Edit? = null
    private var floatLayerId = -1
    private val dstIn = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
    private val dstOut = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)
    private val srcAtopPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }

    private fun pushEdit(e: Edit) {
        if (e.tiles.isEmpty()) return
        redoStack.forEach { historyBytes -= it.bytes }; redoStack.clear()
        done += e; historyBytes += e.bytes
        while (historyBytes > HISTORY_BYTES && done.size > 1) historyBytes -= done.removeAt(0).bytes
    }

    fun setSelection(p: Path?) {
        commitFloat()
        selBitmap?.recycle(); selBitmap = null
        if (p == null) { selection = null; return }
        val b = RectF(); p.computeBounds(b, true)
        if (!b.intersect(0f, 0f, width.toFloat(), height.toFloat()) || b.width() < 2f || b.height() < 2f) { selection = null; return }
        selectionBounds.set(Math.floor(b.left.toDouble()).toFloat(), Math.floor(b.top.toDouble()).toFloat(),
            Math.ceil(b.right.toDouble()).toFloat(), Math.ceil(b.bottom.toDouble()).toFloat())
        selection = Path(p)
    }
    fun clearSelection() { commitFloat(); selection = null; selBitmap?.recycle(); selBitmap = null }

    private fun maskOf(p: Path, b: RectF): Bitmap {
        val m = Bitmap.createBitmap(b.width().toInt().coerceAtLeast(1), b.height().toInt().coerceAtLeast(1), Bitmap.Config.ALPHA_8)
        val c = Canvas(m); c.translate(-b.left, -b.top)
        c.drawPath(p, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.FILL })
        return m
    }

    private fun keysIn(b: RectF): List<Long> {
        val r = TileGrid.range(b.left, b.top, b.right - 0.5f, b.bottom - 0.5f, width, height) ?: return emptyList()
        val out = ArrayList<Long>()
        for (ty in r[1]..r[3]) for (tx in r[0]..r[2]) out += TileGrid.key(tx, ty)
        return out
    }
    private fun remember(e: Edit, l: Layer, keys: List<Long>) {
        for (k in keys) if (!e.tiles.containsKey(k)) { e.tiles[k] = l.tiles[k]?.copy(); l.changed += k }
    }

    private fun extract(l: Layer, mask: Bitmap, b: RectF): Bitmap {
        val out = Bitmap.createBitmap(mask.width, mask.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out); c.translate(-b.left, -b.top)
        val n = TileGrid.SIZE.toFloat()
        for ((k, t) in l.tiles) {
            val x = (TileGrid.tx(k) * TileGrid.SIZE).toFloat(); val y = (TileGrid.ty(k) * TileGrid.SIZE).toFloat()
            if (!c.quickReject(x, y, x + n, y + n)) c.drawBitmap(t.bitmap, x, y, null)
        }
        c.setMatrix(null)
        c.drawBitmap(mask, 0f, 0f, dstIn)
        return out
    }

    private fun eraseMask(l: Layer, mask: Bitmap, b: RectF, e: Edit) {
        val keys = keysIn(b)
        remember(e, l, keys)
        for (k in keys) {
            val t = l.tiles[k] ?: continue
            t.canvas.save(); t.canvas.translate(-(TileGrid.tx(k) * TileGrid.SIZE).toFloat(), -(TileGrid.ty(k) * TileGrid.SIZE).toFloat())
            t.canvas.drawBitmap(mask, b.left, b.top, dstOut); t.canvas.restore()
            l.changed += k
        }
    }

    private fun pasteBitmap(l: Layer, bmp: Bitmap, m: Matrix, e: Edit, paint: Paint = smooth, create: Boolean = true) {
        val r = RectF(0f, 0f, bmp.width.toFloat(), bmp.height.toFloat()); m.mapRect(r)
        r.inset(-2f, -2f)
        val keys = keysIn(r)
        remember(e, l, keys)
        for (k in keys) {
            val t = (if (create) l.tile(k, true) else l.tiles[k]) ?: continue
            t.canvas.save(); t.canvas.translate(-(TileGrid.tx(k) * TileGrid.SIZE).toFloat(), -(TileGrid.ty(k) * TileGrid.SIZE).toFloat())
            t.canvas.concat(m); t.canvas.drawBitmap(bmp, 0f, 0f, paint); t.canvas.restore()
            l.changed += k
        }
    }

    /** Removes the selected pixels from the active layer (one undo step). */
    fun deleteSelection(): Boolean {
        commitFloat()
        if (!hasSelection) return false; val b = RectF(selectionBounds); val l = active
        val mask = selMask(); val e = Edit(l.id)
        eraseMask(l, mask, b, e); mask.recycle(); pushEdit(e)
        return true
    }

    /** Paints the selection with a flat colour on the active layer (one undo step). */
    fun fillSelection(color: Int): Boolean {
        commitFloat()
        if (!hasSelection) return false; val b = RectF(selectionBounds); val l = active
        val mask = selMask(); val e = Edit(l.id)
        val keys = keysIn(b); remember(e, l, keys)
        val paint = Paint().apply { colorFilter = android.graphics.PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN) }
        for (k in keys) {
            val t = l.tile(k, true) ?: continue
            t.canvas.save(); t.canvas.translate(-(TileGrid.tx(k) * TileGrid.SIZE).toFloat(), -(TileGrid.ty(k) * TileGrid.SIZE).toFloat())
            t.canvas.drawBitmap(mask, b.left, b.top, paint); t.canvas.restore()
            l.changed += k
        }
        mask.recycle(); pushEdit(e)
        return true
    }

    /** Puts a copy (or, with [cut], the pixels themselves) of the selection on a new layer above, in the same place. */
    fun selectionToNewLayer(cut: Boolean): Boolean {
        commitFloat()
        if (!hasSelection) return false; val b = RectF(selectionBounds); val src = active
        val mask = selMask(); val bmp = extract(src, mask, b)
        if (cut) { val e = Edit(src.id); eraseMask(src, mask, b, e); pushEdit(e) }
        mask.recycle()
        addLayer()
        val e2 = Edit(active.id)
        val m = Matrix(); m.postTranslate(b.left, b.top)
        pasteBitmap(active, bmp, m, e2); bmp.recycle(); pushEdit(e2)
        return true
    }

    /** Lifts the selected pixels so they can be moved, scaled, rotated and flipped; [cut] = leave a hole, otherwise a copy floats. */
    fun lift(cut: Boolean): Boolean {
        commitFloat()
        if (!hasSelection) return false; val b = RectF(selectionBounds); val l = active
        val mask = selMask(); val bmp = extract(l, mask, b)
        val e = Edit(l.id)
        if (cut) eraseMask(l, mask, b, e)
        mask.recycle()
        floating = Floating(bmp, b.centerX(), b.centerY(), b.left, b.top); floatEdit = e; floatLayerId = l.id
        return true
    }

    /** Starts floating a ready-made image (text, balloon) centred at (cx, cy); with [newLayer] it goes on a layer of its own. */
    fun floatBitmap(bmp: Bitmap, cx: Float, cy: Float, newLayer: Boolean) {
        commitFloat()
        if (newLayer) addLayer()
        val l = active
        selBitmap?.recycle(); selBitmap = null
        val f = Floating(bmp, cx, cy, cx - bmp.width / 2f, cy - bmp.height / 2f)
        floating = f; floatEdit = Edit(l.id); floatLayerId = l.id
        val p = Path(); p.addRect(f.originX, f.originY, f.originX + bmp.width, f.originY + bmp.height, Path.Direction.CW)
        selection = p; selectionBounds.set(f.originX, f.originY, f.originX + bmp.width, f.originY + bmp.height)
    }

    /** Puts the floating pixels down where they are (one undo step covering the hole and the paste). */
    fun commitFloat() {
        val f = floating ?: return
        val e = floatEdit ?: Edit(floatLayerId)
        val l = layers.firstOrNull { it.id == floatLayerId }
        floating = null; floatEdit = null
        if (l != null) {
            val m = f.matrix()
            pasteBitmap(l, f.bitmap, m, e)
            selection?.let { sp ->
                val mm = Matrix(); mm.setTranslate(-f.originX, -f.originY); mm.postConcat(m)
                val np = Path(sp); np.transform(mm)
                setSelectionRaw(np)
            }
            if (selection == null) { selBitmap?.recycle(); selBitmap = null }
            pushEdit(e)
        }
        f.bitmap.recycle()
    }
    private fun setSelectionRaw(p: Path) {
        val b = RectF(); p.computeBounds(b, true)
        if (!b.intersect(0f, 0f, width.toFloat(), height.toFloat()) || b.width() < 2f || b.height() < 2f) { selection = null; return }
        selectionBounds.set(Math.floor(b.left.toDouble()).toFloat(), Math.floor(b.top.toDouble()).toFloat(),
            Math.ceil(b.right.toDouble()).toFloat(), Math.ceil(b.bottom.toDouble()).toFloat())
        selection = p
    }

    /** Drops the floating pixels and restores the hole they left. */
    fun cancelFloat() {
        val f = floating ?: return
        val e = floatEdit
        floating = null; floatEdit = null
        if (e != null && e.tiles.isNotEmpty()) swap(e)
        f.bitmap.recycle()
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
            strokes += Stroke(active.id, color, size, erase, brush, alpha, p.copy(x = xy[0], y = xy[1]), lock = lock,
                spacing = if (brush == BrushKind.WATERCOLOR && !erase && spacing <= 0f) 0.12f else spacing)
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
        refreshWash()
    }

    fun commit() {
        val e = pending
        if (e != null && e.tiles.isNotEmpty()) {
            done += e; historyBytes += e.bytes
            while (historyBytes > HISTORY_BYTES && done.size > 1) historyBytes -= done.removeAt(0).bytes
        }
        washDirty.clear(); strokes.clear(); pending = null; current = null
    }

    /** Palm rejection or a gesture cancelled the stroke: put its tiles back as they were. */
    fun cancelCurrent() {
        pending?.let { swap(it) }
        washDirty.clear(); strokes.clear(); pending = null; current = null
    }

    fun undo() { if (floating != null) { cancelFloat(); return }; if (done.isNotEmpty()) { val e = done.removeAt(done.lastIndex); swap(e); redoStack += e } }
    fun redo() { if (redoStack.isNotEmpty()) { val e = redoStack.removeAt(redoStack.lastIndex); swap(e); done += e } }
    fun clearAll() {
        floating?.bitmap?.recycle(); floating = null; floatEdit = null; selection = null; selBitmap?.recycle(); selBitmap = null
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
        for ((idx, l) in layers.withIndex()) if (l.visible) {
            val base = if (l.clip) layers.subList(0, idx).lastOrNull { !it.clip } else null
            if (base != null) { drawClipped(c, l, base); continue }
            layerPaint.alpha = (l.opacity.coerceIn(0f, 1f) * 255f).toInt()
            layerPaint.xfermode = l.blend.xfer
            for ((k, t) in l.tiles) {
                val x = (TileGrid.tx(k) * TileGrid.SIZE).toFloat(); val y = (TileGrid.ty(k) * TileGrid.SIZE).toFloat()
                if (!c.quickReject(x, y, x + n, y + n)) c.drawBitmap(t.bitmap, x, y, layerPaint)
            }
            floating?.let { f -> if (l.id == floatLayerId) { c.save(); c.concat(f.matrix()); c.drawBitmap(f.bitmap, 0f, 0f, layerPaint); c.restore() } }
        }
        c.restore()
    }

    private val clipComposite = Paint(Paint.FILTER_BITMAP_FLAG)
    private val plainPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val maskPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }

    /** A clipped layer: drawn into its own surface, cut to where [base] has paint, then mixed in with its opacity and blend mode. */
    private fun drawClipped(c: Canvas, l: Layer, base: Layer) {
        if (base.tiles.isEmpty()) return
        val n = TileGrid.SIZE.toFloat()
        val region = Path()
        for (k in base.tiles.keys) {
            val x = (TileGrid.tx(k) * TileGrid.SIZE).toFloat(); val y = (TileGrid.ty(k) * TileGrid.SIZE).toFloat()
            region.addRect(x, y, x + n, y + n, Path.Direction.CW)
        }
        clipComposite.alpha = (l.opacity.coerceIn(0f, 1f) * 255f).toInt()
        clipComposite.xfermode = l.blend.xfer
        val sc = c.saveLayer(RectF(0f, 0f, width.toFloat(), height.toFloat()), clipComposite)
        c.clipPath(region)
        for ((k, t) in l.tiles) {
            val x = (TileGrid.tx(k) * TileGrid.SIZE).toFloat(); val y = (TileGrid.ty(k) * TileGrid.SIZE).toFloat()
            if (!c.quickReject(x, y, x + n, y + n)) c.drawBitmap(t.bitmap, x, y, plainPaint)
        }
        floating?.let { f -> if (l.id == floatLayerId) { c.save(); c.concat(f.matrix()); c.drawBitmap(f.bitmap, 0f, 0f, plainPaint); c.restore() } }
        for ((k, t) in base.tiles) {
            val x = (TileGrid.tx(k) * TileGrid.SIZE).toFloat(); val y = (TileGrid.ty(k) * TileGrid.SIZE).toFloat()
            c.drawBitmap(t.bitmap, x, y, maskPaint)
        }
        c.restoreToCount(sc)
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
            BrushKind.PENCIL -> { w = s.baseSize * 0.5f * (0.3f + 0.7f * pr); alpha *= 0.8f + 0.2f * pr }
            BrushKind.INK -> w = s.baseSize * (0.3f + 0.7f * pr)
            BrushKind.GPEN -> w = s.baseSize * (0.04f + 0.96f * pr * pr)
            BrushKind.MARKER -> { w = s.baseSize * 1.6f; paint.strokeCap = Paint.Cap.SQUARE }
            BrushKind.WATERCOLOR -> w = widthOf(s, pr)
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
        paint.strokeWidth = maxOf(1.5f, w)
        return w
    }

    private class Dab(val x: Float, val y: Float, val pressure: Float)
    private val dabs = ArrayList<Dab>()

    private fun drawSegment(s: Stroke, a: StrokePoint, b: StrokePoint) {
        val layer = layers.firstOrNull { it.id == s.layerId } ?: return
        val w = configure(s, (a.pressure + b.pressure) / 2f)
        val keys = touch(layer, a, b, w * 1.5f + (if (paint.maskFilter != null) w * 1.5f else 0f) + 2f, !s.erase && !s.lock)
        if (keys.isEmpty()) { if (s.spacing > 0f) advanceDabs(s, a, b); return }
        if (s.brush == BrushKind.WATERCOLOR && !s.erase) { drawWash(s, a, b, keys); return }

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

    // ---- watercolor ----
    private val washDirty = HashSet<Long>()
    private val washPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.LIGHTEN) }
    private val srcPaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
    private val clearPaint = Paint().apply { xfermode = clear }
    private val noise: Bitmap by lazy {
        val n = 128; val rnd = java.util.Random(7)
        val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val px = IntArray(n * n) { val g = 175 + rnd.nextInt(81); Color.rgb(g, g, g) }
        b.setPixels(px, 0, n, 0, 0, n, n); b
    }
    private val noiseShader by lazy { android.graphics.BitmapShader(noise, android.graphics.Shader.TileMode.REPEAT, android.graphics.Shader.TileMode.REPEAT) }
    private val shaderM = android.graphics.Matrix()

    /** Stamp soft, grainy dabs of "amount of paint" into the stroke's own wash tiles. */
    private fun drawWash(s: Stroke, a: StrokePoint, b: StrokePoint, keys: List<Long>) {
        val list = advanceDabs(s, a, b)
        for (k in keys) {
            val wash = s.wash.getOrPut(k) { Tile.blank().also { it.bitmap.eraseColor(Color.BLACK) } }
            val ox = (TileGrid.tx(k) * TileGrid.SIZE).toFloat(); val oy = (TileGrid.ty(k) * TileGrid.SIZE).toFloat()
            shaderM.setTranslate(-ox, -oy); noiseShader.setLocalMatrix(shaderM)
            washPaint.shader = noiseShader
            for (d in list) {
                val w = widthOf(s, d.pressure)
                val r = w * 0.55f + 2f
                if (d.x + r < ox || d.x - r > ox + TileGrid.SIZE || d.y + r < oy || d.y - r > oy + TileGrid.SIZE) continue
                val v = (s.alpha * (0.2f + 0.5f * d.pressure)).coerceIn(0f, 1f)
                val g = (v * 255f).toInt()
                washPaint.colorFilter = android.graphics.LightingColorFilter(Color.rgb(g, g, g), 0)
                val br = maxOf(1f, w * 0.12f)
                if (blur == null || kotlin.math.abs(br - blurR) > 0.5f) { blur = BlurMaskFilter(br, BlurMaskFilter.Blur.NORMAL); blurR = br }
                washPaint.maskFilter = blur
                wash.canvas.drawCircle(d.x - ox, d.y - oy, maxOf(1f, w / 2f), washPaint)
            }
            washDirty += k
        }
    }

    /** Layer tile = what it was before the stroke + every stroke's wash coloured and laid over it. */
    private fun refreshWash() {
        if (washDirty.isEmpty()) return
        val layer = strokes.firstOrNull()?.let { s -> layers.firstOrNull { it.id == s.layerId } }
        if (layer != null) for (k in washDirty) {
            val t = layer.tiles[k] ?: continue
            t.canvas.drawRect(0f, 0f, TileGrid.SIZE.toFloat(), TileGrid.SIZE.toFloat(), clearPaint)
            pending?.tiles?.get(k)?.let { t.canvas.drawBitmap(it.bitmap, 0f, 0f, srcPaint) }
            for (s in strokes) {
                val w = s.wash[k] ?: continue
                val r = Color.red(s.color).toFloat(); val gg = Color.green(s.color).toFloat(); val bb = Color.blue(s.color).toFloat()
                val p = Paint().apply {
                    colorFilter = android.graphics.ColorMatrixColorFilter(floatArrayOf(
                        0f, 0f, 0f, 0f, r,
                        0f, 0f, 0f, 0f, gg,
                        0f, 0f, 0f, 0f, bb,
                        1f, 0f, 0f, 0f, 0f))
                    if (s.lock) xfermode = srcAtop
                }
                t.canvas.drawBitmap(w.bitmap, 0f, 0f, p)
            }
        }
        washDirty.clear()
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
        BrushKind.PENCIL -> s.baseSize * 0.5f * (0.3f + 0.7f * pr)
        BrushKind.INK -> s.baseSize * (0.3f + 0.7f * pr)
        BrushKind.GPEN -> s.baseSize * (0.04f + 0.96f * pr * pr)
        BrushKind.MARKER -> s.baseSize * 1.6f
        BrushKind.AIRBRUSH -> s.baseSize * 1.5f * (0.3f + 0.7f * pr)
        BrushKind.WATERCOLOR -> s.baseSize * 1.8f * (0.5f + 0.5f * pr)
    }

    companion object { const val HISTORY_BYTES = 96L * 1024 * 1024 }
}
