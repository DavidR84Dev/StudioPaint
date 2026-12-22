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
    var eraserMode: Boolean = false
    var stabilization: Float = 0.5f
    var pressureMax: Float = 1f

    private val palm = PalmFilter()
    private var stabilizer: Stabilizer? = null
    private var activePointerId = -1

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w <= 0 || h <= 0) return
        val s = state
        if (s == null) state = DrawingState(w, h) else s.ensureSize(w, h)
    }

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.WHITE)
        state?.let { c.drawBitmap(it.bitmap, 0f, 0f, null) }
    }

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
                st.begin(brushColor, brushSize, eraserMode || tool == Tool.ERASER, brushKind, brushAlpha, p)
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            Phase.MOVE -> if (activePointerId != -1) {
                val i = e.findPointerIndex(activePointerId)
                if (i >= 0) {
                    for (h in 0 until e.historySize) st.extend(stabilizer!!.next(point(e, i, h)))
                    st.extend(stabilizer!!.next(point(e, i, -1)))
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

    /** h = history index, or -1 for the current sample. */
    private fun point(e: MotionEvent, i: Int, h: Int): StrokePoint =
        if (h < 0) StrokePoint(e.getX(i), e.getY(i), Pressure.normalize(e.getPressure(i), pressureMax),
            e.getAxisValue(MotionEvent.AXIS_TILT, i), e.eventTime)
        else StrokePoint(e.getHistoricalX(i, h), e.getHistoricalY(i, h),
            Pressure.normalize(e.getHistoricalPressure(i, h), pressureMax),
            e.getHistoricalAxisValue(MotionEvent.AXIS_TILT, i, h), e.getHistoricalEventTime(h))
}
