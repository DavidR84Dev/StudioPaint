// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import app.studiopaint.input.*

enum class SelectMode { RECT, ELLIPSE, LASSO, WAND }

/**
 * M0 canvas: a Bitmap-backed View. It exists to prove pen input, palm rejection, stabilization,
 * undo and export on a real tablet. M1 swaps drawing to GLFrontBufferedRenderer behind the same
 * DrawingState / InputPipeline, as architecture.md describes.
 */
class CanvasView(context: Context) : View(context) {
    var state: DrawingState? = null
        private set
    var onChanged: (() -> Unit)? = null
    var brushColor: Int = Color.BLACK
    var brushSize: Float = 14f
    var brushKind: BrushKind = BrushKind.INK
    var brushAlpha: Float = 1f
    var brushSpacing: Float = 0f
    private var lastMoveTime = 0L
    var eraserMode: Boolean = false
    var stabilization: Float = 0.5f
    var pressureMax: Float = 1f
    /** Colouring page to create when the first layout gives the document its size. */
    var pendingTemplate: String? = null
    /** Paint-bucket mode: a tap fills the region under it instead of drawing. */
    var fillMode = false
    private var fillId = -1
    /** Auto-shape tool: a drag draws this shape with the current brush; null = freehand. */
    var shapeKind: ShapeKind? = null
    var shapeKeepRatio = false
    var shapeFilled = false
    private var shpId = -1
    private var shpX0 = 0f; private var shpY0 = 0f; private var shpX1 = 0f; private var shpY1 = 0f
    /** Eyedropper mode: a tap reports the colour under it through [onPicked]. */
    var pickMode = false
    var onPicked: ((Int) -> Unit)? = null
    var showGrid = false
    /** Selection tool: drag to select; with floating pixels, drag to move or use the corner handle to scale and rotate. */
    var selectMode: SelectMode? = null
    var wandTolerance = 32
    var wandAllLayers = false
    /** Gradient tool: drag from the start colour to the end colour (restricted to the selection when there is one). */
    var gradientMode = false
    /** Line effects: 1 = focus lines (tap the centre, drag to set the clear zone), 2 = speed lines (drag sets the direction). */
    var lineFx = 0
    var fxCount = 90
    var fxWidth = 14f
    var gradientRadial = false
    var gradientEnd: Int = Color.WHITE
    var gradientEndTransparent = false
    /** When set, a paint-bucket tap fills the region with this paint (a pattern) instead of the flat colour. */
    var fillPaint: android.graphics.Paint? = null
    private var gId = -1
    private var gx0 = 0f; private var gy0 = 0f; private var gx1 = 0f; private var gy1 = 0f
    private val tint = android.graphics.Paint().apply { colorFilter = android.graphics.PorterDuffColorFilter(Color.argb(110, 0, 120, 255), android.graphics.PorterDuff.Mode.SRC_IN) }
    private var selId = -1
    private var selDrag = 0           // 1 = defining, 2 = moving, 3 = scale/rotate handle
    private var sx0 = 0f; private var sy0 = 0f; private var sx1 = 0f; private var sy1 = 0f
    private var lastX = 0f; private var lastY = 0f
    private var h0Dist = 1f; private var h0Ang = 0f; private var h0Scale = 1f; private var h0Rot = 0f
    private val lasso = android.graphics.Path()
    private val selPath = android.graphics.Path()
    private val antsBlack = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; color = Color.BLACK }
    private val antsWhite = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; color = Color.WHITE }
    private val shapePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE; strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND
    }
    private val shapePath = android.graphics.Path()
    var pressureMin: Float = 0f
    var symKind: SymKind = SymKind.OFF
    var symSegments: Int = 6
    /** The ruler line, or null when the ruler is off. Strokes are projected onto it. */
    var ruler: Ruler? = null
        private set
    private var symCx = Float.NaN
    private var symCy = Float.NaN
    private var grab = -1
    private val guidePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE }
    private val guideFill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.FILL }
    private val snapTmp = FloatArray(2)

    fun setRuler(on: Boolean) {
        if (!on) { ruler = null; invalidate(); return }
        if (ruler != null) return
        tmp[0] = width / 2f; tmp[1] = height / 2f; inverse.mapPoints(tmp)
        val half = 200f / scaleOf(matrix).coerceAtLeast(0.01f)
        ruler = Ruler(tmp[0] - half, tmp[1], tmp[0] + half, tmp[1]); invalidate()
    }

    // ---- ellipse and isometric guides ----
    var ellipse: EllipseGuide? = null
        private set
    var isoOn = false
        set(v) { field = v; invalidate() }

    fun setEllipse(on: Boolean) {
        if (!on) { ellipse = null; invalidate(); return }
        if (ellipse != null) return
        tmp[0] = width / 2f; tmp[1] = height / 2f; inverse.mapPoints(tmp)
        val sc = scaleOf(matrix).coerceAtLeast(0.01f)
        ellipse = EllipseGuide(tmp[0], tmp[1], 220f / sc, 130f / sc, 0f); invalidate()
    }

    private fun snapIso(p: StrokePoint): StrokePoint {
        if (!pHave) { pSx = p.x; pSy = p.y; pHave = true; return p }
        val dx = p.x - pSx; val dy = p.y - pSy
        if (pIdx < 0 && Math.hypot(dx.toDouble(), dy.toDouble()) >= 14f / scaleOf(matrix).coerceAtLeast(0.01f)) pIdx = Iso.pickAxis(dx, dy)
        val a = Iso.axis(if (pIdx >= 0) pIdx else Iso.pickAxis(dx, dy))
        val t = dx * a[0] + dy * a[1]
        return p.copy(x = pSx + a[0] * t, y = pSy + a[1] * t)
    }

    // ---- pen (Bezier) tool ----
    val pen = BezierPath()
    var penMode = false
    private var penId = -1
    private var penDragging = false

    fun penUndo() { if (pen.pts.isNotEmpty()) pen.pts.removeAt(pen.pts.size - 1); if (pen.pts.size < 3) pen.closed = false; invalidate() }
    fun penClear() { pen.pts.clear(); pen.closed = false; invalidate() }
    fun penClose() { if (pen.pts.size >= 3) { pen.closed = true; invalidate() } }

    /** Paints the path with the current brush; true if something was drawn. */
    fun penStroke(): Boolean {
        val st = state ?: return false
        val f = pen.flatten(); if (f.size < 4) return false
        if (symCx.isNaN()) { symCx = st.width / 2f; symCy = st.height / 2f }
        st.symmetry = Symmetry(symKind, symSegments, symCx, symCy)
        var t = android.os.SystemClock.uptimeMillis()
        st.begin(brushColor, brushSize, eraserMode, brushKind, brushAlpha, StrokePoint(f[0], f[1], 1f, 0f, t), brushSpacing)
        var i = 2
        while (i < f.size) { t += 8; st.extend(StrokePoint(f[i], f[i + 1], 1f, 0f, t)); i += 2 }
        st.commit(); invalidate(); onChanged?.invoke()
        return true
    }

    /** Fills the closed shape of the path with the current colour. */
    fun penFill(): Boolean {
        val st = state ?: return false
        if (pen.pts.size < 3) return false
        val f = pen.flatten()
        val done = st.fillPolygons(listOf(f), brushColor, brushAlpha)
        if (done) { invalidate(); onChanged?.invoke() }
        return done
    }

    private fun handlePenTouch(e: MotionEvent, phase: Phase, idx: Int): Boolean {
        val sc = scaleOf(matrix).coerceAtLeast(0.01f)
        when (phase) {
            Phase.DOWN -> if (penId == -1) {
                penId = e.getPointerId(idx)
                tmp[0] = e.getX(idx); tmp[1] = e.getY(idx); inverse.mapPoints(tmp)
                if (pen.closed) { pen.closed = false }
                val first = pen.pts.firstOrNull()
                if (first != null && pen.pts.size >= 3 && Math.hypot((tmp[0] - first.x).toDouble(), (tmp[1] - first.y).toDouble()) < 24f / sc) { pen.closed = true; penId = -1; invalidate(); return true }
                pen.pts += Anchor(tmp[0], tmp[1]); penDragging = true
                parent?.requestDisallowInterceptTouchEvent(true); invalidate()
            }
            Phase.MOVE -> if (penId != -1 && penDragging) {
                val i = e.findPointerIndex(penId)
                if (i >= 0) {
                    tmp[0] = e.getX(i); tmp[1] = e.getY(i); inverse.mapPoints(tmp)
                    val a = pen.pts.last(); val dx = tmp[0] - a.x; val dy = tmp[1] - a.y
                    if (Math.hypot(dx.toDouble(), dy.toDouble()) > 6f / sc) { a.outDx = dx; a.outDy = dy; a.inDx = -dx; a.inDy = -dy }
                    invalidate()
                }
            }
            Phase.UP -> if (e.getPointerId(idx) == penId) { penId = -1; penDragging = false; invalidate() }
            else -> {}
        }
        return true
    }

    private fun drawPen(c: Canvas) {
        if (!penMode && pen.pts.isEmpty()) return
        val sc = scaleOf(matrix).coerceAtLeast(0.01f)
        val f = pen.flatten()
        if (f.size >= 4) {
            shapePath.rewind(); shapePath.moveTo(f[0], f[1]); var i = 2
            while (i < f.size) { shapePath.lineTo(f[i], f[i + 1]); i += 2 }
            if (pen.closed) shapePath.close()
            guidePaint.color = Color.argb(230, 255, 90, 120); guidePaint.strokeWidth = 2.5f / sc
            c.drawPath(shapePath, guidePaint)
        }
        for (a in pen.pts) {
            if (a.hasOut || a.hasIn) {
                guidePaint.color = Color.argb(200, 0, 120, 255); guidePaint.strokeWidth = 1.5f / sc
                c.drawLine(a.x + a.inDx, a.y + a.inDy, a.x + a.outDx, a.y + a.outDy, guidePaint)
                guideFill.color = Color.argb(230, 0, 120, 255)
                c.drawCircle(a.x + a.outDx, a.y + a.outDy, 7f / sc, guideFill); c.drawCircle(a.x + a.inDx, a.y + a.inDy, 7f / sc, guideFill)
            }
            guideFill.color = Color.WHITE; c.drawCircle(a.x, a.y, 11f / sc, guideFill)
            guidePaint.color = Color.argb(255, 255, 90, 120); guidePaint.strokeWidth = 2.5f / sc; c.drawCircle(a.x, a.y, 11f / sc, guidePaint)
        }
    }

    private fun snap(p: StrokePoint): StrokePoint {
        ellipse?.let { it.project(p.x, p.y, snapTmp); return p.copy(x = snapTmp[0], y = snapTmp[1]) }
        if (isoOn) return snapIso(p)
        val r = ruler ?: return persp?.let { snapPersp(it, p) } ?: p
        r.project(p.x, p.y, snapTmp)
        return p.copy(x = snapTmp[0], y = snapTmp[1])
    }

    // ---- perspective ----
    /** The perspective guides, or null when off. */
    var persp: Perspective? = null
        private set
    private var pHave = false
    private var pSx = 0f; private var pSy = 0f
    private var pIdx = -1

    /** mode 0 = off, 1..3 = that many vanishing points (two-point adds true verticals). */
    fun setPerspective(mode: Int) {
        if (mode <= 0) { persp = null; invalidate(); return }
        val sc = scaleOf(matrix).coerceAtLeast(0.01f)
        tmp[0] = width / 2f; tmp[1] = height / 2f; inverse.mapPoints(tmp)
        val cx = tmp[0]; val cy = tmp[1]
        val vw = width / sc; val vh = height / sc
        persp = Perspective(when (mode) {
            1 -> listOf(VanishingPoint(cx, cy))
            2 -> listOf(VanishingPoint(cx - vw * 0.9f, cy), VanishingPoint(cx + vw * 0.9f, cy), VanishingPoint(0f, 1f, infinite = true))
            else -> listOf(VanishingPoint(cx - vw * 0.9f, cy), VanishingPoint(cx + vw * 0.9f, cy), VanishingPoint(cx, cy - vh * 1.3f))
        })
        invalidate()
    }

    private fun perspBegin() { pHave = false; pIdx = -1 }

    private fun snapPersp(g: Perspective, p: StrokePoint): StrokePoint {
        if (!pHave) { pSx = p.x; pSy = p.y; pHave = true; return p }
        val lockDist = 14f / scaleOf(matrix).coerceAtLeast(0.01f)
        if (pIdx < 0) {
            val idx = g.pick(pSx, pSy, p.x, p.y)
            if (Math.hypot((p.x - pSx).toDouble(), (p.y - pSy).toDouble()) >= lockDist) pIdx = idx
            g.project(idx, pSx, pSy, p.x, p.y, snapTmp)
        } else g.project(pIdx, pSx, pSy, p.x, p.y, snapTmp)
        return p.copy(x = snapTmp[0], y = snapTmp[1])
    }

    private class Handle(val x: Float, val y: Float, val move: (Float, Float) -> Unit)

    private fun handles(): List<Handle> {
        val l = ArrayList<Handle>()
        ruler?.let { r ->
            l += Handle(r.ax, r.ay) { x, y -> r.ax = x; r.ay = y }
            l += Handle(r.bx, r.by) { x, y -> r.bx = x; r.by = y }
        }
        persp?.points?.filter { !it.infinite }?.forEach { v -> l += Handle(v.x, v.y) { x, y -> v.x = x; v.y = y } }
        ellipse?.let { g ->
            val ca = Math.cos(g.rot.toDouble()).toFloat(); val sa = Math.sin(g.rot.toDouble()).toFloat()
            l += Handle(g.cx, g.cy) { x, y -> g.cx = x; g.cy = y }
            l += Handle(g.cx + g.rx * ca, g.cy + g.rx * sa) { x, y ->
                g.rx = Math.hypot((x - g.cx).toDouble(), (y - g.cy).toDouble()).toFloat().coerceAtLeast(20f)
                g.rot = Math.atan2((y - g.cy).toDouble(), (x - g.cx).toDouble()).toFloat()
            }
            l += Handle(g.cx - g.ry * sa, g.cy + g.ry * ca) { x, y -> g.ry = Math.hypot((x - g.cx).toDouble(), (y - g.cy).toDouble()).toFloat().coerceAtLeast(20f) }
        }
        return l
    }

    /** A finger drag on a ruler end or a vanishing point moves it; returns true when the event was used. */
    private fun handleRulerTouch(e: MotionEvent): Boolean {
        if (ruler == null && persp == null && ellipse == null) return false
        val hs = handles()
        if (grab < 0) {
            if (e.actionMasked != MotionEvent.ACTION_DOWN || e.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER) return false
            val rad = 30f * resources.displayMetrics.density
            var best = -1; var bestD = Double.MAX_VALUE
            for (i in hs.indices) {
                tmp[0] = hs[i].x; tmp[1] = hs[i].y; matrix.mapPoints(tmp)
                val dd = Math.hypot((e.x - tmp[0]).toDouble(), (e.y - tmp[1]).toDouble())
                if (dd <= rad && dd < bestD) { best = i; bestD = dd }
            }
            if (best < 0) return false
            grab = best
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                tmp[0] = e.x; tmp[1] = e.y; inverse.mapPoints(tmp)
                hs.getOrNull(grab)?.move?.invoke(tmp[0], tmp[1])
                invalidate()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> grab = -1
        }
        return true
    }

    private fun previewSelection(): android.graphics.Path? {
        if (selId == -1 || selDrag != 1) return null
        selPath.rewind()
        when (selectMode) {
            SelectMode.RECT -> selPath.addRect(minOf(sx0, sx1), minOf(sy0, sy1), maxOf(sx0, sx1), maxOf(sy0, sy1), android.graphics.Path.Direction.CW)
            SelectMode.ELLIPSE -> selPath.addOval(minOf(sx0, sx1), minOf(sy0, sy1), maxOf(sx0, sx1), maxOf(sy0, sy1), android.graphics.Path.Direction.CW)
            SelectMode.LASSO -> selPath.addPath(lasso)
            SelectMode.WAND, null -> return null
        }
        return selPath
    }

    private fun drawSelection(c: Canvas, st: DrawingState) {
        if (selectMode == null) return
        val sc = scaleOf(matrix).coerceAtLeast(0.01f)
        fun ants(p: android.graphics.Path) {
            antsBlack.strokeWidth = 1.6f / sc
            antsWhite.strokeWidth = 1.6f / sc
            antsWhite.pathEffect = android.graphics.DashPathEffect(floatArrayOf(7f / sc, 7f / sc), 0f)
            c.drawPath(p, antsBlack); c.drawPath(p, antsWhite)
        }
        previewSelection()?.let { ants(it) }
        st.selectionBitmap?.let { bm -> if (st.floating == null) c.drawBitmap(bm, st.selectionBounds.left, st.selectionBounds.top, tint) }
        st.selection?.let { sp ->
            val f = st.floating
            if (f == null) ants(sp)
            else {
                val mm = android.graphics.Matrix(); mm.setTranslate(-f.originX, -f.originY); mm.postConcat(f.matrix())
                val moved = android.graphics.Path(sp); moved.transform(mm); ants(moved)
            }
        }
        st.floating?.let { f ->
            val m = f.matrix(); val w = f.bitmap.width.toFloat(); val h = f.bitmap.height.toFloat()
            val pts = floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h); m.mapPoints(pts)
            val box = android.graphics.Path()
            box.moveTo(pts[0], pts[1]); box.lineTo(pts[2], pts[3]); box.lineTo(pts[4], pts[5]); box.lineTo(pts[6], pts[7]); box.close()
            ants(box)
            guideFill.color = Color.argb(240, 255, 255, 255); c.drawCircle(pts[2], pts[3], 15f / sc, guideFill)
            guidePaint.color = Color.argb(255, 0, 120, 255); guidePaint.strokeWidth = 3f / sc; c.drawCircle(pts[2], pts[3], 15f / sc, guidePaint)
        }
    }

    private fun handleDoc(f: DrawingState.Floating): FloatArray {
        val p = floatArrayOf(f.bitmap.width.toFloat(), 0f); f.matrix().mapPoints(p); return p
    }
    private fun hitHandle(f: DrawingState.Floating, vx: Float, vy: Float): Boolean {
        val p = handleDoc(f); matrix.mapPoints(p)
        return Math.hypot((vx - p[0]).toDouble(), (vy - p[1]).toDouble()) <= 34f * resources.displayMetrics.density
    }
    private fun insideFloat(f: DrawingState.Floating, x: Float, y: Float): Boolean {
        val inv = android.graphics.Matrix(); if (!f.matrix().invert(inv)) return false
        val p = floatArrayOf(x, y); inv.mapPoints(p)
        return p[0] >= 0f && p[1] >= 0f && p[0] <= f.bitmap.width && p[1] <= f.bitmap.height
    }

    private fun finishSelection(st: DrawingState) {
        val p = previewSelection()
        if (p == null || Math.abs(sx1 - sx0) < 4f && Math.abs(sy1 - sy0) < 4f && selectMode != SelectMode.LASSO) { st.clearSelection(); return }
        if (selectMode == SelectMode.LASSO) {
            lasso.close()
            val b = android.graphics.RectF(); lasso.computeBounds(b, true)
            if (b.width() < 4f && b.height() < 4f) { st.clearSelection(); return }
            st.setSelection(lasso)
        } else st.setSelection(p)
    }

    private fun handleSelectTouch(e: MotionEvent, st: DrawingState, phase: Phase, idx: Int): Boolean {
        when (phase) {
            Phase.DOWN -> if (selId == -1) {
                selId = e.getPointerId(idx)
                tmp[0] = e.getX(idx); tmp[1] = e.getY(idx); val vx = tmp[0]; val vy = tmp[1]; inverse.mapPoints(tmp)
                val x = tmp[0]; val y = tmp[1]; lastX = x; lastY = y
                val f = st.floating
                if (f != null) {
                    selDrag = if (hitHandle(f, vx, vy)) 3 else if (insideFloat(f, x, y)) 2 else 0
                    if (selDrag == 3) {
                        h0Dist = Math.hypot((x - f.cx).toDouble(), (y - f.cy).toDouble()).toFloat().coerceAtLeast(1f)
                        h0Ang = Math.toDegrees(Math.atan2((y - f.cy).toDouble(), (x - f.cx).toDouble())).toFloat()
                        h0Scale = f.scale; h0Rot = f.rot
                    }
                } else {
                    selDrag = 1; sx0 = x; sy0 = y; sx1 = x; sy1 = y; lasso.rewind(); lasso.moveTo(x, y)
                }
                parent?.requestDisallowInterceptTouchEvent(true); invalidate()
            }
            Phase.MOVE -> if (selId != -1) {
                val i = e.findPointerIndex(selId)
                if (i >= 0) {
                    tmp[0] = e.getX(i); tmp[1] = e.getY(i); inverse.mapPoints(tmp)
                    val x = tmp[0]; val y = tmp[1]; val f = st.floating
                    when (selDrag) {
                        1 -> { sx1 = x; sy1 = y; if (selectMode == SelectMode.LASSO) lasso.lineTo(x, y) }
                        2 -> if (f != null) { f.cx += x - lastX; f.cy += y - lastY }
                        3 -> if (f != null) {
                            val d = Math.hypot((x - f.cx).toDouble(), (y - f.cy).toDouble()).toFloat().coerceAtLeast(1f)
                            val a = Math.toDegrees(Math.atan2((y - f.cy).toDouble(), (x - f.cx).toDouble())).toFloat()
                            f.scale = (h0Scale * d / h0Dist).coerceIn(0.05f, 20f); f.rot = h0Rot + (a - h0Ang)
                        }
                    }
                    lastX = x; lastY = y; invalidate()
                }
            }
            Phase.UP -> if (e.getPointerId(idx) == selId) {
                tmp[0] = e.getX(idx); tmp[1] = e.getY(idx); inverse.mapPoints(tmp)
                if (selDrag == 1) {
                    sx1 = tmp[0]; sy1 = tmp[1]
                    if (selectMode == SelectMode.WAND) st.wand(tmp[0].toInt(), tmp[1].toInt(), wandTolerance, wandAllLayers)
                    else { if (selectMode == SelectMode.LASSO) lasso.lineTo(tmp[0], tmp[1]); finishSelection(st) }
                }
                selId = -1; selDrag = 0
                invalidate(); onChanged?.invoke()
            }
            else -> {}
        }
        return true
    }

    private fun shapePoints(k: ShapeKind) = Shapes.path(k, shpX0, shpY0, shpX1, shpY1, shapeKeepRatio)

    private fun applyLineFx(st: DrawingState) {
        val b = st.effectBounds(); val seed = System.nanoTime()
        val dist = Math.hypot((gx1 - gx0).toDouble(), (gy1 - gy0).toDouble()).toFloat()
        val polys = if (lineFx == 1) {
            val inner = if (dist >= 6f) dist else minOf(b.width(), b.height()) * 0.12f
            val far = listOf(b.left to b.top, b.right to b.top, b.right to b.bottom, b.left to b.bottom).maxOf { Math.hypot((it.first - gx0).toDouble(), (it.second - gy0).toDouble()) }.toFloat()
            LineFx.focus(gx0, gy0, inner, far + 20f, fxCount, fxWidth, seed)
        } else {
            val ang = if (dist >= 10f) Math.toDegrees(Math.atan2((gy1 - gy0).toDouble(), (gx1 - gx0).toDouble())).toFloat() else 0f
            LineFx.speed(b.left, b.top, b.right, b.bottom, ang, fxCount, fxWidth, seed)
        }
        if (st.fillPolygons(polys, brushColor, brushAlpha)) onChanged?.invoke()
    }

    private fun drawGradientPreview(c: Canvas) {
        if (gId == -1) return
        val sc = scaleOf(matrix).coerceAtLeast(0.01f)
        guidePaint.color = Color.argb(240, 0, 200, 220); guidePaint.strokeWidth = 2.5f / sc
        c.drawLine(gx0, gy0, gx1, gy1, guidePaint)
        if (gradientRadial && lineFx == 0 || lineFx == 1) c.drawCircle(gx0, gy0, Math.hypot((gx1 - gx0).toDouble(), (gy1 - gy0).toDouble()).toFloat(), guidePaint)
        guideFill.color = brushColor; c.drawCircle(gx0, gy0, 9f / sc, guideFill)
        guideFill.color = if (gradientEndTransparent) Color.argb(60, 255, 255, 255) else gradientEnd; c.drawCircle(gx1, gy1, 9f / sc, guideFill)
        guidePaint.color = Color.WHITE; guidePaint.strokeWidth = 1.5f / sc
        c.drawCircle(gx0, gy0, 9f / sc, guidePaint); c.drawCircle(gx1, gy1, 9f / sc, guidePaint)
    }

    private fun drawShapePreview(c: Canvas) {
        val k = shapeKind ?: return
        if (shpId == -1) return
        val pts = shapePoints(k)
        shapePath.rewind()
        var i = 0
        while (i < pts.size) { if (i == 0) shapePath.moveTo(pts[0], pts[1]) else shapePath.lineTo(pts[i], pts[i + 1]); i += 2 }
        val sc = scaleOf(matrix).coerceAtLeast(0.01f)
        shapePaint.color = brushColor; shapePaint.alpha = 110
        shapePaint.strokeWidth = maxOf(2f / sc, brushSize * when (brushKind) { BrushKind.PENCIL -> 0.5f; BrushKind.MARKER -> 1.6f; BrushKind.AIRBRUSH -> 1.5f; BrushKind.WATERCOLOR -> 1.8f; else -> 1f })
        c.drawPath(shapePath, shapePaint)
        shapePaint.color = Color.argb(230, 0, 200, 220); shapePaint.strokeWidth = 1.5f / sc
        c.drawPath(shapePath, shapePaint)
    }

    private fun commitShape(st: DrawingState, k: ShapeKind) {
        if (Math.hypot((shpX1 - shpX0).toDouble(), (shpY1 - shpY0).toDouble()) < 4.0) { invalidate(); return }
        val pts = shapePoints(k)
        if (symCx.isNaN()) { symCx = st.width / 2f; symCy = st.height / 2f }
        st.symmetry = Symmetry(symKind, symSegments, symCx, symCy)
        val t = android.os.SystemClock.uptimeMillis()
        st.begin(brushColor, brushSize, false, brushKind, brushAlpha, StrokePoint(pts[0], pts[1], 1f, 0f, t), brushSpacing)
        var i = 2
        while (i < pts.size) { st.extend(StrokePoint(pts[i], pts[i + 1], 1f, 0f, t)); i += 2 }
        st.commit()
        if (shapeFilled && Shapes.isClosed(k)) {
            val e = Shapes.endpoints(k, shpX0, shpY0, shpX1, shpY1, shapeKeepRatio)
            val cx = (e[0] + e[2]) / 2f; val cy = (e[1] + e[3]) / 2f
            val xy = FloatArray(2)
            for (n in 0 until st.symmetry.count) { st.symmetry.map(n, cx, cy, xy); st.fill(xy[0].toInt(), xy[1].toInt(), brushColor) }
        }
        invalidate(); onChanged?.invoke()
    }

    /** The composited colour at a document point, or null outside the page. */
    private fun sampleColour(st: DrawingState, x: Float, y: Float): Int? {
        if (x < 0f || y < 0f || x >= st.width || y >= st.height) return null
        val b = android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888)
        val cv = Canvas(b)
        cv.drawColor(Color.WHITE)
        cv.translate(-x.toInt().toFloat(), -y.toInt().toFloat())
        st.composite(cv)
        val px = b.getPixel(0, 0); b.recycle()
        return px or (0xFF shl 24)
    }

    private fun drawGrid(c: Canvas, st: DrawingState, sc: Float) {
        var step = 64f
        while (step * sc < 24f) step *= 2f
        guidePaint.strokeWidth = 1f / sc
        guidePaint.color = Color.argb(70, 90, 110, 140)
        var x = step
        while (x < st.width) { c.drawLine(x, 0f, x, st.height.toFloat(), guidePaint); x += step }
        var y = step
        while (y < st.height) { c.drawLine(0f, y, st.width.toFloat(), y, guidePaint); y += step }
    }

    private fun drawGuides(c: Canvas, st: DrawingState) {
        val sc = scaleOf(matrix).coerceAtLeast(0.01f)
        if (showGrid) drawGrid(c, st, sc)
        guidePaint.strokeWidth = 2f / sc
        guidePaint.color = Color.argb(170, 0, 200, 220)
        val w = st.width.toFloat(); val h = st.height.toFloat()
        if (symKind != SymKind.OFF) {
            val cx = symCx.takeUnless { it.isNaN() } ?: (w / 2f); val cy = symCy.takeUnless { it.isNaN() } ?: (h / 2f)
            if (symKind == SymKind.MIRROR_V || symKind == SymKind.QUAD) c.drawLine(cx, 0f, cx, h, guidePaint)
            if (symKind == SymKind.MIRROR_H || symKind == SymKind.QUAD) c.drawLine(0f, cy, w, cy, guidePaint)
            if (symKind == SymKind.RADIAL) {
                val len = Math.hypot(w.toDouble(), h.toDouble()).toFloat()
                for (i in 0 until symSegments.coerceIn(2, 16)) {
                    val a = 2.0 * Math.PI * i / symSegments.coerceIn(2, 16)
                    c.drawLine(cx, cy, cx + (len * Math.cos(a)).toFloat(), cy + (len * Math.sin(a)).toFloat(), guidePaint)
                }
            }
        }
        persp?.let { g ->
            guidePaint.color = Color.argb(110, 170, 90, 255)
            val len = Math.hypot(w.toDouble(), h.toDouble()).toFloat() * 2f + 4000f
            for (v in g.points) {
                if (v.infinite) {
                    val n = 8
                    for (k in 0..n) { val x = w * k / n; c.drawLine(x, -len, x, len, guidePaint) }
                } else {
                    for (k in 0 until 36) {
                        val a = Math.PI * 2 * k / 36
                        c.drawLine(v.x, v.y, v.x + (len * Math.cos(a)).toFloat(), v.y + (len * Math.sin(a)).toFloat(), guidePaint)
                    }
                }
            }
            guideFill.color = Color.argb(235, 150, 70, 255)
            for (v in g.points) if (!v.infinite) c.drawCircle(v.x, v.y, 16f / sc, guideFill)
            if (g.points.size >= 2 && !g.points[0].infinite && !g.points[1].infinite) {
                guidePaint.strokeWidth = 3f / sc; guidePaint.color = Color.argb(200, 150, 70, 255)
                c.drawLine(g.points[0].x, g.points[0].y, g.points[1].x, g.points[1].y, guidePaint)
            }
        }
        if (isoOn) {
            guidePaint.color = Color.argb(70, 0, 160, 120); guidePaint.strokeWidth = 1.5f / sc
            val step = 120f
            var x = 0f; while (x <= w) { c.drawLine(x, 0f, x, h, guidePaint); x += step }
            for (i in 1..2) {
                val ax = Iso.axis(i); val slope = ax[1] / ax[0]; val reach = Math.abs(slope) * w
                var k = -reach; while (k <= h + reach) { c.drawLine(0f, k, w, k + slope * w, guidePaint); k += step * 1.1547f }
            }
        }
        ellipse?.let { g ->
            guidePaint.color = Color.argb(230, 230, 60, 150); guidePaint.strokeWidth = 2.5f / sc
            c.save(); c.rotate(Math.toDegrees(g.rot.toDouble()).toFloat(), g.cx, g.cy)
            c.drawOval(g.cx - g.rx, g.cy - g.ry, g.cx + g.rx, g.cy + g.ry, guidePaint)
            guidePaint.strokeWidth = 1.2f / sc
            c.drawLine(g.cx - g.rx, g.cy, g.cx + g.rx, g.cy, guidePaint); c.drawLine(g.cx, g.cy - g.ry, g.cx, g.cy + g.ry, guidePaint)
            c.restore()
            guideFill.color = Color.argb(230, 230, 60, 150)
            val ca = Math.cos(g.rot.toDouble()).toFloat(); val sa = Math.sin(g.rot.toDouble()).toFloat()
            c.drawCircle(g.cx, g.cy, 14f / sc, guideFill); c.drawCircle(g.cx + g.rx * ca, g.cy + g.rx * sa, 14f / sc, guideFill); c.drawCircle(g.cx - g.ry * sa, g.cy + g.ry * ca, 14f / sc, guideFill)
        }
        ruler?.let { r ->
            guidePaint.strokeWidth = 2f / sc
            guidePaint.color = Color.argb(220, 255, 140, 0)
            val dx = r.bx - r.ax; val dy = r.by - r.ay; val l = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1e-3f)
            val ux = dx / l * 20000f; val uy = dy / l * 20000f
            c.drawLine(r.ax - ux, r.ay - uy, r.bx + ux, r.by + uy, guidePaint)
            guideFill.color = Color.argb(230, 255, 140, 0)
            c.drawCircle(r.ax, r.ay, 14f / sc, guideFill); c.drawCircle(r.bx, r.by, 14f / sc, guideFill)
        }
    }
    var pressureCurve: PressureCurve = PressureCurve.LINEAR

    private val palm = PalmFilter()
    private val matrix = android.graphics.Matrix()      // document -> view
    private val inverse = android.graphics.Matrix()     // view -> document
    private val tmp = FloatArray(2)
    private var navigating = false
    private var navIds = intArrayOf(-1, -1)
    private var navValid = false
    private var pcx = 0f; private var pcy = 0f; private var pdist = 1f; private var pang = 0f
    private val surround = Color.rgb(0x10, 0x12, 0x15)
    private val paper = android.graphics.Paint().apply { color = Color.WHITE }
    private val shadow = android.graphics.Paint().apply { color = Color.argb(60, 0, 0, 0) }
    private var stabilizer: Stabilizer? = null
    private var activePointerId = -1

    /** Open an existing document. Called before the first layout; grows to the view size if needed. */
    fun setDocument(s: DrawingState) {
        state = s; symCx = Float.NaN; symCy = Float.NaN
        if (width > 0 && height > 0) s.ensureSize(width, height)
        invalidate(); onChanged?.invoke()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w <= 0 || h <= 0) return
        val s = state
        if (s == null) {
            state = pendingTemplate?.let { Templates.createState(it, w, h) } ?: DrawingState(w, h)
            onChanged?.invoke()
        } else s.ensureSize(w, h)
    }

    override fun onDraw(c: Canvas) {
        // Never paint outside this view: inside Compose the canvas clip can be the whole window, and a bare
        // drawColor would cover the toolbar drawn before it.
        c.clipRect(0, 0, width, height)
        c.drawColor(surround)
        val st = state ?: return
        c.save()
        c.concat(matrix)
        c.drawRect(6f, 6f, st.width + 6f, st.height + 6f, shadow)
        c.drawRect(0f, 0f, st.width.toFloat(), st.height.toFloat(), paper)
        st.composite(c)
        drawShapePreview(c)
        drawGradientPreview(c)
        drawSelection(c, st)
        drawGuides(c, st)
        drawPen(c)
        c.restore()
        if (lastMoveTime != 0L) {   // pen event -> end of our drawing, a software-side latency figure
            val ms = android.os.SystemClock.uptimeMillis() - lastMoveTime
            if (ms in 0..1000) LatencyStats.global.add(ms)
            lastMoveTime = 0L
        }
    }

    /** The page point at the middle of the view. */
    fun viewCentreDoc(): FloatArray { val p = floatArrayOf(width / 2f, height / 2f); inverse.mapPoints(p); return p }

    /** Back to 100 percent, no rotation, document at the top-left corner. */
    fun resetView() { matrix.reset(); matrix.invert(inverse); invalidate() }

    /** Scale and centre the whole document in the view, without rotation. */
    fun fitView() {
        val st = state ?: return
        if (width <= 0 || height <= 0) return
        val m = 16f
        val sc = minOf((width - 2 * m) / st.width, (height - 2 * m) / st.height).coerceIn(0.02f, 8f)
        matrix.reset()
        matrix.postScale(sc, sc)
        matrix.postTranslate((width - st.width * sc) / 2f, (height - st.height * sc) / 2f)
        updateInverse(); invalidate()
    }

    private fun updateInverse() { matrix.invert(inverse) }

    override fun onHoverEvent(e: MotionEvent): Boolean {
        val phase = when (e.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER -> Phase.HOVER_ENTER
            MotionEvent.ACTION_HOVER_MOVE -> Phase.HOVER_MOVE
            MotionEvent.ACTION_HOVER_EXIT -> Phase.HOVER_EXIT
            else -> return false
        }
        palm.accept(Sample(toolOf(e, 0), phase, e.eventTime))
        return true
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val st = state ?: return false
        if (handleRulerTouch(e)) return true
        if (handleNavigation(e, st)) return true
        val idx = e.actionIndex
        val tool = toolOf(e, idx)
        val phase = when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> Phase.DOWN
            MotionEvent.ACTION_MOVE -> Phase.MOVE
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> Phase.UP
            MotionEvent.ACTION_CANCEL -> Phase.CANCEL
            else -> return true
        }

        if (phase == Phase.CANCEL || isCanceledFlag(e)) {
            // Palm or gesture: drop the stroke that was in progress.
            if (activePointerId == -1 || e.getPointerId(idx) == activePointerId || phase == Phase.CANCEL) {
                st.cancelCurrent(); stabilizer = null; activePointerId = -1; shpId = -1; selId = -1; selDrag = 0; gId = -1; penId = -1; penDragging = false; invalidate(); onChanged?.invoke()
            }
            return true
        }
        if (!palm.accept(Sample(tool, phase, e.eventTime))) return true

        if (pickMode) {
            if (phase == Phase.DOWN && fillId == -1) fillId = e.getPointerId(idx)
            else if (phase == Phase.UP && e.getPointerId(idx) == fillId) {
                fillId = -1
                tmp[0] = e.getX(idx); tmp[1] = e.getY(idx); inverse.mapPoints(tmp)
                sampleColour(st, tmp[0], tmp[1])?.let { onPicked?.invoke(it) }
            }
            return true
        }

        if (selectMode != null && !fillMode) return handleSelectTouch(e, st, phase, idx)
        if (penMode && !fillMode) return handlePenTouch(e, phase, idx)

        if ((gradientMode || lineFx != 0) && !fillMode) {
            when (phase) {
                Phase.DOWN -> if (gId == -1) {
                    gId = e.getPointerId(idx)
                    tmp[0] = e.getX(idx); tmp[1] = e.getY(idx); inverse.mapPoints(tmp)
                    gx0 = tmp[0]; gy0 = tmp[1]; gx1 = gx0; gy1 = gy0
                    parent?.requestDisallowInterceptTouchEvent(true); invalidate()
                }
                Phase.MOVE -> if (gId != -1) {
                    val i = e.findPointerIndex(gId)
                    if (i >= 0) { tmp[0] = e.getX(i); tmp[1] = e.getY(i); inverse.mapPoints(tmp); gx1 = tmp[0]; gy1 = tmp[1]; invalidate() }
                }
                Phase.UP -> if (e.getPointerId(idx) == gId) {
                    tmp[0] = e.getX(idx); tmp[1] = e.getY(idx); inverse.mapPoints(tmp); gx1 = tmp[0]; gy1 = tmp[1]
                    gId = -1
                    if (lineFx != 0) applyLineFx(st)
                    else if (Math.hypot((gx1 - gx0).toDouble(), (gy1 - gy0).toDouble()) >= 6.0) {
                        val c1 = brushColor or (0xFF shl 24)
                        val c2 = if (gradientEndTransparent) (c1 and 0x00FFFFFF) else gradientEnd or (0xFF shl 24)
                        if (st.fillGradient(Fills.gradient(gradientRadial, gx0, gy0, gx1, gy1, c1, c2, brushAlpha))) onChanged?.invoke()
                    }
                    invalidate()
                }
                else -> {}
            }
            return true
        }

        val sk = shapeKind
        if (sk != null && !eraserMode && !fillMode) {
            when (phase) {
                Phase.DOWN -> if (shpId == -1) {
                    shpId = e.getPointerId(idx)
                    tmp[0] = e.getX(idx); tmp[1] = e.getY(idx); inverse.mapPoints(tmp)
                    shpX0 = tmp[0]; shpY0 = tmp[1]; shpX1 = tmp[0]; shpY1 = tmp[1]
                    parent?.requestDisallowInterceptTouchEvent(true); invalidate()
                }
                Phase.MOVE -> if (shpId != -1) {
                    val i = e.findPointerIndex(shpId)
                    if (i >= 0) { tmp[0] = e.getX(i); tmp[1] = e.getY(i); inverse.mapPoints(tmp); shpX1 = tmp[0]; shpY1 = tmp[1]; invalidate() }
                }
                Phase.UP -> if (e.getPointerId(idx) == shpId) {
                    tmp[0] = e.getX(idx); tmp[1] = e.getY(idx); inverse.mapPoints(tmp); shpX1 = tmp[0]; shpY1 = tmp[1]
                    shpId = -1
                    commitShape(st, sk)
                }
                else -> {}
            }
            return true
        }

        if (fillMode) {
            if (phase == Phase.DOWN && fillId == -1) fillId = e.getPointerId(idx)
            else if (phase == Phase.UP && e.getPointerId(idx) == fillId) {
                fillId = -1
                tmp[0] = e.getX(idx); tmp[1] = e.getY(idx); inverse.mapPoints(tmp)
                val fp = fillPaint
                val done = if (fp != null) st.fillRegionPaint(tmp[0].toInt(), tmp[1].toInt(), fp) else st.fill(tmp[0].toInt(), tmp[1].toInt(), brushColor)
                if (done) { invalidate(); onChanged?.invoke() }
            }
            return true
        }

        when (phase) {
            Phase.DOWN -> if (activePointerId == -1) {
                activePointerId = e.getPointerId(idx)
                stabilizer = Stabilizer(stabilization)
                perspBegin()
                val p = snap(stabilizer!!.next(point(e, idx, -1)))
                if (symCx.isNaN()) { symCx = st.width / 2f; symCy = st.height / 2f }
                st.symmetry = Symmetry(symKind, symSegments, symCx, symCy)
                st.begin(brushColor, brushSize, eraserMode || tool == Tool.ERASER, brushKind, brushAlpha, p, brushSpacing)
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            Phase.MOVE -> if (activePointerId != -1) {
                val i = e.findPointerIndex(activePointerId)
                if (i >= 0) {
                    for (h in 0 until e.historySize) st.extend(snap(stabilizer!!.next(point(e, i, h))))
                    st.extend(snap(stabilizer!!.next(point(e, i, -1))))
                    lastMoveTime = e.eventTime
                    invalidate()
                }
            }
            Phase.UP -> if (e.getPointerId(idx) == activePointerId) {
                stabilizer?.finish()?.forEach { st.extend(snap(it)) }
                st.commit(); stabilizer = null; activePointerId = -1
                invalidate(); onChanged?.invoke()
            }
            else -> {}
        }
        return true
    }

    private fun isCanceledFlag(e: MotionEvent): Boolean =
        android.os.Build.VERSION.SDK_INT >= 33 && (e.flags and MotionEvent.FLAG_CANCELED) == MotionEvent.FLAG_CANCELED

    private fun toolOf(e: MotionEvent, i: Int) = when (e.getToolType(i)) {
        MotionEvent.TOOL_TYPE_STYLUS -> Tool.STYLUS
        MotionEvent.TOOL_TYPE_ERASER -> Tool.ERASER
        MotionEvent.TOOL_TYPE_FINGER -> Tool.FINGER
        else -> Tool.OTHER
    }

    /** h = history index, or -1 for the current sample. Coordinates are mapped into document space. */
    private fun point(e: MotionEvent, i: Int, h: Int): StrokePoint {
        val x = if (h < 0) e.getX(i) else e.getHistoricalX(i, h)
        val y = if (h < 0) e.getY(i) else e.getHistoricalY(i, h)
        tmp[0] = x; tmp[1] = y
        inverse.mapPoints(tmp)
        return if (h < 0) StrokePoint(tmp[0], tmp[1], pressureCurve.apply(Pressure.normalize(e.getPressure(i), pressureMax, pressureMin)),
            e.getAxisValue(MotionEvent.AXIS_TILT, i), e.eventTime)
        else StrokePoint(tmp[0], tmp[1], pressureCurve.apply(Pressure.normalize(e.getHistoricalPressure(i, h), pressureMax, pressureMin)),
            e.getHistoricalAxisValue(MotionEvent.AXIS_TILT, i, h), e.getHistoricalEventTime(h))
    }

    /**
     * Two fingers pan, zoom and rotate the document, but only when no pen is near.
     * A finger stroke that was already started is cancelled when the second finger lands.
     */
    private fun handleNavigation(e: MotionEvent, st: DrawingState): Boolean {
        val fingers = e.pointerCount >= 2 && e.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER &&
            e.getToolType(1) == MotionEvent.TOOL_TYPE_FINGER
        if (!navigating && fingers && palm.fingerMayNavigate(e.eventTime)) {
            st.cancelCurrent(); stabilizer = null; activePointerId = -1; shpId = -1; selId = -1; selDrag = 0; gId = -1
            navigating = true; navValid = false; invalidate(); onChanged?.invoke()
        }
        if (!navigating) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { navigating = false; navValid = false; return true }
            MotionEvent.ACTION_POINTER_UP -> { navValid = false; return true }
        }
        if (e.pointerCount < 2) return true
        val x0 = e.getX(0); val y0 = e.getY(0); val x1 = e.getX(1); val y1 = e.getY(1)
        val cx = (x0 + x1) / 2f; val cy = (y0 + y1) / 2f
        val dx = x1 - x0; val dy = y1 - y0
        val dist = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
        val ang = Math.toDegrees(Math.atan2(dy.toDouble(), dx.toDouble())).toFloat()
        val ids = intArrayOf(e.getPointerId(0), e.getPointerId(1))
        if (!navValid || ids[0] != navIds[0] || ids[1] != navIds[1]) {
            navIds = ids; navValid = true
        } else {
            val scale = dist / pdist
            val current = scaleOf(matrix)
            val limited = if (current * scale < 0.2f) 0.2f / current else if (current * scale > 8f) 8f / current else scale
            matrix.postTranslate(cx - pcx, cy - pcy)
            matrix.postScale(limited, limited, cx, cy)
            matrix.postRotate(ang - pang, cx, cy)
            updateInverse(); invalidate()
        }
        pcx = cx; pcy = cy; pdist = dist; pang = ang
        return true
    }

    private fun scaleOf(m: android.graphics.Matrix): Float {
        val v = FloatArray(9); m.getValues(v)
        return Math.hypot(v[android.graphics.Matrix.MSCALE_X].toDouble(), v[android.graphics.Matrix.MSKEW_Y].toDouble()).toFloat()
    }
}
