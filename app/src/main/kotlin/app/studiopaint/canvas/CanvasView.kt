// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.view.MotionEvent
import android.view.View
import app.studiopaint.input.*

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

    private fun snap(p: StrokePoint): StrokePoint {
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
        return l
    }

    /** A finger drag on a ruler end or a vanishing point moves it; returns true when the event was used. */
    private fun handleRulerTouch(e: MotionEvent): Boolean {
        if (ruler == null && persp == null) return false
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

    private fun shapePoints(k: ShapeKind) = Shapes.path(k, shpX0, shpY0, shpX1, shpY1, shapeKeepRatio)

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
        drawGuides(c, st)
        c.restore()
        if (lastMoveTime != 0L) {   // pen event -> end of our drawing, a software-side latency figure
            val ms = android.os.SystemClock.uptimeMillis() - lastMoveTime
            if (ms in 0..1000) LatencyStats.global.add(ms)
            lastMoveTime = 0L
        }
    }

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
                st.cancelCurrent(); stabilizer = null; activePointerId = -1; shpId = -1; invalidate(); onChanged?.invoke()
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
                if (st.fill(tmp[0].toInt(), tmp[1].toInt(), brushColor)) { invalidate(); onChanged?.invoke() }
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
            st.cancelCurrent(); stabilizer = null; activePointerId = -1; shpId = -1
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
