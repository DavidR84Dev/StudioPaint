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
        state = s
        if (width > 0 && height > 0) s.ensureSize(width, height)
        invalidate(); onChanged?.invoke()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w <= 0 || h <= 0) return
        val s = state
        if (s == null) { state = DrawingState(w, h); onChanged?.invoke() } else s.ensureSize(w, h)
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
                st.cancelCurrent(); stabilizer = null; activePointerId = -1; invalidate(); onChanged?.invoke()
            }
            return true
        }
        if (!palm.accept(Sample(tool, phase, e.eventTime))) return true

        when (phase) {
            Phase.DOWN -> if (activePointerId == -1) {
                activePointerId = e.getPointerId(idx)
                stabilizer = Stabilizer(stabilization)
                val p = stabilizer!!.next(point(e, idx, -1))
                st.begin(brushColor, brushSize, eraserMode || tool == Tool.ERASER, brushKind, brushAlpha, p, brushSpacing)
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            Phase.MOVE -> if (activePointerId != -1) {
                val i = e.findPointerIndex(activePointerId)
                if (i >= 0) {
                    for (h in 0 until e.historySize) st.extend(stabilizer!!.next(point(e, i, h)))
                    st.extend(stabilizer!!.next(point(e, i, -1)))
                    lastMoveTime = e.eventTime
                    invalidate()
                }
            }
            Phase.UP -> if (e.getPointerId(idx) == activePointerId) {
                stabilizer?.finish()?.forEach { st.extend(it) }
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
        return if (h < 0) StrokePoint(tmp[0], tmp[1], pressureCurve.apply(Pressure.normalize(e.getPressure(i), pressureMax)),
            e.getAxisValue(MotionEvent.AXIS_TILT, i), e.eventTime)
        else StrokePoint(tmp[0], tmp[1], pressureCurve.apply(Pressure.normalize(e.getHistoricalPressure(i, h), pressureMax)),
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
            st.cancelCurrent(); stabilizer = null; activePointerId = -1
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
