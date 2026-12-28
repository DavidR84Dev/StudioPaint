// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import app.studiopaint.R

/**
 * Colouring pages, drawn from scratch as simple closed shapes in a 100 x 100 box (original artwork).
 * Every region is closed so the paint bucket cannot leak.
 */
object Templates {
    class Page(val id: String, val nameRes: Int)

    val pages = listOf(
        Page("sun", R.string.tpl_sun), Page("house", R.string.tpl_house), Page("flower", R.string.tpl_flower),
        Page("fish", R.string.tpl_fish), Page("tree", R.string.tpl_tree), Page("rocket", R.string.tpl_rocket),
    )

    /** A document with a colour layer (active) and a locked-by-convention line-art layer on top. */
    fun createState(id: String, w: Int, h: Int): DrawingState {
        val st = DrawingState(w, h)
        val lines = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        draw(id, Canvas(lines), w, h)
        st.addLineArtLayer(lines)
        return st
    }

    fun thumbnail(id: String, size: Int): Bitmap {
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.WHITE); draw(id, c, size, size)
        return b
    }

    fun draw(id: String, c: Canvas, w: Int, h: Int) {
        val side = minOf(w, h) * 0.9f
        val s = side / 100f
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; color = Color.BLACK; strokeWidth = maxOf(2f, s * 0.75f)
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        c.save(); c.translate((w - side) / 2f, (h - side) / 2f); c.scale(s, s)
        p.strokeWidth = p.strokeWidth / s
        when (id) {
            "sun" -> sun(c, p)
            "house" -> house(c, p)
            "flower" -> flower(c, p)
            "fish" -> fish(c, p)
            "tree" -> tree(c, p)
            "rocket" -> rocket(c, p)
        }
        c.restore()
    }

    private fun poly(c: Canvas, p: Paint, vararg xy: Float) {
        val path = Path(); path.moveTo(xy[0], xy[1])
        var i = 2; while (i < xy.size) { path.lineTo(xy[i], xy[i + 1]); i += 2 }
        path.close(); c.drawPath(path, p)
    }

    private fun sun(c: Canvas, p: Paint) {
        c.drawCircle(50f, 50f, 20f, p)
        for (i in 0 until 12) {
            val a = Math.PI * 2 * i / 12; val da = 0.16
            fun px(r: Float, ang: Double) = (50 + r * Math.cos(ang)).toFloat()
            fun py(r: Float, ang: Double) = (50 + r * Math.sin(ang)).toFloat()
            poly(c, p, px(25f, a - da), py(25f, a - da), px(40f, a), py(40f, a), px(25f, a + da), py(25f, a + da))
        }
        c.drawCircle(43f, 45f, 2.6f, p); c.drawCircle(57f, 45f, 2.6f, p)
        c.drawArc(RectF(40f, 44f, 60f, 62f), 20f, 140f, false, p)
    }

    private fun house(c: Canvas, p: Paint) {
        c.drawRect(20f, 45f, 80f, 86f, p)
        poly(c, p, 14f, 46f, 50f, 14f, 86f, 46f)
        c.drawRect(44f, 60f, 58f, 86f, p)
        c.drawRect(25f, 54f, 38f, 67f, p); c.drawLine(31.5f, 54f, 31.5f, 67f, p); c.drawLine(25f, 60.5f, 38f, 60.5f, p)
        c.drawRect(65f, 56f, 75f, 66f, p)
        c.drawRect(66f, 20f, 76f, 38f, p)
    }

    private fun flower(c: Canvas, p: Paint) {
        for (i in 0 until 6) {
            val a = Math.PI * 2 * i / 6
            c.drawCircle((50 + 17 * Math.cos(a)).toFloat(), (36 + 17 * Math.sin(a)).toFloat(), 10f, p)
        }
        c.drawCircle(50f, 36f, 9f, p)
        c.drawRect(46f, 56f, 54f, 90f, p)
        c.drawOval(RectF(24f, 68f, 46f, 80f), p); c.drawOval(RectF(54f, 62f, 76f, 74f), p)
    }

    private fun fish(c: Canvas, p: Paint) {
        c.drawOval(RectF(12f, 32f, 74f, 68f), p)
        poly(c, p, 74f, 50f, 92f, 32f, 92f, 68f)
        poly(c, p, 40f, 33f, 50f, 18f, 58f, 34f)
        c.drawCircle(28f, 46f, 3.2f, p)
        c.drawArc(RectF(18f, 48f, 36f, 60f), 10f, 120f, false, p)
        c.drawCircle(52f, 52f, 5f, p); c.drawCircle(62f, 46f, 3.5f, p)
    }

    private fun tree(c: Canvas, p: Paint) {
        c.drawRect(44f, 58f, 56f, 90f, p)
        c.drawCircle(50f, 34f, 21f, p)
        c.drawCircle(32f, 50f, 15f, p); c.drawCircle(68f, 50f, 15f, p)
        c.drawCircle(46f, 30f, 3f, p); c.drawCircle(58f, 42f, 3f, p)
    }

    private fun rocket(c: Canvas, p: Paint) {
        val body = Path().apply {
            moveTo(50f, 8f); quadTo(72f, 28f, 70f, 62f); lineTo(30f, 62f); quadTo(28f, 28f, 50f, 8f); close()
        }
        c.drawPath(body, p)
        c.drawCircle(50f, 36f, 8f, p)
        poly(c, p, 31f, 46f, 14f, 74f, 31f, 68f)
        poly(c, p, 69f, 46f, 86f, 74f, 69f, 68f)
        c.drawRect(40f, 62f, 60f, 68f, p)
        poly(c, p, 42f, 68f, 58f, 68f, 50f, 90f)
    }
}
