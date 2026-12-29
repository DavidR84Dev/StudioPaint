// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import kotlin.math.ceil
import kotlin.math.max

enum class FontKind(val family: String) { SANS("sans-serif"), SERIF("serif"), CONDENSED("sans-serif-condensed"), CASUAL("casual"), CURSIVE("cursive"), MONO("monospace") }

class TextSpec(
    val text: String, val kind: BubbleKind, val font: FontKind, val size: Float, val widthEm: Float, val vertical: Boolean,
    val bold: Boolean, val italic: Boolean, val textColor: Int, val fill: Int, val line: Int, val tail: TailDir, val halo: Boolean,
)

/** Draws a text block, optionally inside a speech balloon, into a transparent bitmap sized to fit. */
object BubbleRender {
    private class Block(val w: Float, val h: Float, val draw: (Canvas, Float, Float, Boolean) -> Unit)

    private fun typeface(s: TextSpec): Typeface {
        val style = when { s.bold && s.italic -> Typeface.BOLD_ITALIC; s.bold -> Typeface.BOLD; s.italic -> Typeface.ITALIC; else -> Typeface.NORMAL }
        return Typeface.create(s.font.family, style)
    }

    private fun paint(s: TextSpec, halo: Boolean): TextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = s.size; typeface = typeface(s)
        if (halo) { style = Paint.Style.STROKE; strokeWidth = s.size * 0.22f; strokeJoin = Paint.Join.ROUND; color = haloColour(s.textColor) } else color = s.textColor
    }
    private fun haloColour(c: Int): Int = if ((android.graphics.Color.red(c) * 299 + android.graphics.Color.green(c) * 587 + android.graphics.Color.blue(c) * 114) / 1000 < 128) 0xFFFFFFFF.toInt() else 0xFF000000.toInt()

    private fun horizontal(s: TextSpec, text: String): Block {
        val wpx = (s.size * s.widthEm).toInt().coerceAtLeast(40)
        fun layout(p: TextPaint) = StaticLayout.Builder.obtain(text, 0, text.length, p, wpx).setAlignment(Layout.Alignment.ALIGN_CENTER).setIncludePad(false).build()
        val base = layout(paint(s, false)); val halo = layout(paint(s, true))
        var maxLine = 0f
        for (i in 0 until base.lineCount) maxLine = max(maxLine, base.getLineWidth(i))
        val w = ceil(maxLine); val h = base.height.toFloat()
        return Block(w, h) { c, left, top, withHalo ->
            c.save(); c.translate(left - (wpx - maxLine) / 2f, top)
            if (withHalo) halo.draw(c)
            base.draw(c); c.restore()
        }
    }

    private fun vertical(s: TextSpec, text: String): Block {
        val cell = s.size * 1.1f; val perCol = s.widthEm.toInt().coerceAtLeast(1)
        val cols = ArrayList<List<String>>()
        for (para in text.split('\n')) {
            val chars = para.codePoints().toArray().map { String(Character.toChars(it)) }
            if (chars.isEmpty()) cols += emptyList<String>() else chars.chunked(perCol).forEach { cols += it }
        }
        val rows = max(1, cols.maxOf { it.size })
        val w = cols.size * cell; val h = rows * cell
        val base = paint(s, false).apply { textAlign = Paint.Align.CENTER }; val halo = paint(s, true).apply { textAlign = Paint.Align.CENTER }
        val fm = base.fontMetrics
        return Block(w, h) { c, left, top, withHalo ->
            for ((ci, col) in cols.withIndex()) for ((ri, ch) in col.withIndex()) {
                val x = left + w - (ci + 0.5f) * cell
                val y = top + (ri + 0.5f) * cell - (fm.ascent + fm.descent) / 2f
                if (withHalo) c.drawText(ch, x, y, halo)
                c.drawText(ch, x, y, base)
            }
        }
    }

    fun render(s: TextSpec): Bitmap {
        val text = s.text.ifBlank { "…" }
        val block = if (s.vertical) vertical(s, text) else horizontal(s, text)
        val lw = max(3f, s.size * 0.07f)
        val body = Path(); val extra = ArrayList<FloatArray>()      // extra circles drawn on their own (thought dots)
        val cx: Float; val cy: Float
        val hasBody = s.kind != BubbleKind.TEXT
        val bounds = RectF()
        if (!hasBody) {
            cx = block.w / 2f + s.size * 0.15f; cy = block.h / 2f + s.size * 0.15f
            bounds.set(0f, 0f, block.w + s.size * 0.3f, block.h + s.size * 0.3f)
        } else {
            val ellipse = s.kind == BubbleKind.SPEECH || s.kind == BubbleKind.THOUGHT || s.kind == BubbleKind.SHOUT
            val pad = s.size * (if (ellipse) 0.6f else 0.45f)
            val k = if (ellipse) 1.41f else 1f
            val rx = block.w / 2f * k + pad; val ry = block.h / 2f * k + pad
            cx = rx + lw + s.size * 2f; cy = ry + lw + s.size * 2f
            when (s.kind) {
                BubbleKind.SPEECH -> {
                    body.addOval(cx - rx, cy - ry, cx + rx, cy + ry, Path.Direction.CW)
                    BubbleGeometry.tail(s.tail, cx, cy, rx, ry)?.let { t -> val tp = Path(); tp.moveTo(t[0], t[1]); tp.lineTo(t[2], t[3]); tp.lineTo(t[4], t[5]); tp.close(); body.op(tp, Path.Op.UNION) }
                }
                BubbleKind.THOUGHT -> {
                    body.addOval(cx - rx * 0.9f, cy - ry * 0.9f, cx + rx * 0.9f, cy + ry * 0.9f, Path.Direction.CW)
                    for (c in BubbleGeometry.cloud(cx, cy, rx, ry)) { val cp = Path(); cp.addCircle(c[0], c[1], c[2], Path.Direction.CW); body.op(cp, Path.Op.UNION) }
                    extra += BubbleGeometry.thoughtDots(s.tail, cx, cy, rx, ry)
                }
                BubbleKind.SHOUT -> {
                    val v = BubbleGeometry.burst(cx, cy, rx, ry, 16, s.text.hashCode().toLong())
                    body.moveTo(v[0], v[1]); var i = 2; while (i < v.size) { body.lineTo(v[i], v[i + 1]); i += 2 }; body.close()
                }
                BubbleKind.CAPTION -> body.addRect(cx - rx, cy - ry, cx + rx, cy + ry, Path.Direction.CW)
                else -> body.addRoundRect(cx - rx, cy - ry, cx + rx, cy + ry, s.size * 0.5f, s.size * 0.5f, Path.Direction.CW)
            }
            body.computeBounds(bounds, true)
            for (e in extra) bounds.union(e[0] - e[2], e[1] - e[2], e[0] + e[2], e[1] + e[2])
            bounds.inset(-(lw + 3f), -(lw + 3f))
        }
        val bw = ceil(bounds.width()).toInt().coerceAtLeast(2); val bh = ceil(bounds.height()).toInt().coerceAtLeast(2)
        val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.translate(-bounds.left, -bounds.top)
        if (hasBody) {
            val fillP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = s.fill; style = Paint.Style.FILL }
            val lineP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = s.line; style = Paint.Style.STROKE; strokeWidth = lw; strokeJoin = Paint.Join.ROUND }
            c.drawPath(body, fillP); c.drawPath(body, lineP)
            for (e in extra) { c.drawCircle(e[0], e[1], e[2], fillP); c.drawCircle(e[0], e[1], e[2], lineP) }
        }
        block.draw(c, cx - block.w / 2f, cy - block.h / 2f, s.halo && !hasBody)
        return bmp
    }
}
