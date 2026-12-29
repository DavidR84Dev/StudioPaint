// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.studiopaint.canvas.ShapeKind
import app.studiopaint.canvas.Shapes

/** The app's own line icons, drawn on a 24 x 24 grid so they need no icon library and follow the text colour. */
enum class Ic {
    PENCIL, INK, MARKER, AIRBRUSH, WATERCOLOR, ERASER, FILL, PICKER,
    BACK, EXPORT, MODE, UNDO, REDO, FIT, CLEAR, LAYERS, GUIDES, CURVE, CALIB, CUBE, MOUNTAIN,
    ADD, UP, DOWN, LEFT, RIGHT, EYE, GRID, PALETTE, STYLE, SYMMETRY, PERSPECTIVE, RULER, SLIDERS, PERSON, SHAPES,
    TOPBAR, SIDEBAR, TOOLS, SEL_RECT, SEL_ELLIPSE, SEL_LASSO, COPY, CHECK, CLOSE, FLIP_V, MOVE, WAND, GRADIENT, PATTERN, CLIP, GPEN, FOCUS, SPEED, PANELS, TEXT, BUBBLE,
}

@Composable
fun SpIcon(ic: Ic, modifier: Modifier = Modifier, size: Dp = 22.dp, tint: Color = LocalContentColor.current) {
    Canvas(modifier.size(size)) { drawIc(ic, tint) }
}

@Composable
fun SpShapeIcon(kind: ShapeKind, modifier: Modifier = Modifier, size: Dp = 22.dp, tint: Color = LocalContentColor.current) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val pts = if (kind == ShapeKind.LINE || kind == ShapeKind.ARROW) Shapes.path(kind, 4f, 20f, 20f, 4f) else Shapes.path(kind, 3.5f, 3.5f, 20.5f, 20.5f)
        val p = Path()
        var i = 0
        while (i < pts.size) { if (i == 0) p.moveTo(pts[i] * s, pts[i + 1] * s) else p.lineTo(pts[i] * s, pts[i + 1] * s); i += 2 }
        drawPath(p, tint, style = Stroke(width = 1.9f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun SpLayoutIcon(layout: app.studiopaint.canvas.PanelLayouts.Layout, modifier: Modifier = Modifier, size: Dp = 22.dp, tint: Color = LocalContentColor.current) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension / 24f
        val rs = app.studiopaint.canvas.PanelLayouts.rects(layout, 18f, 22f, 0f, 2.5f)
        for (r in rs) drawRect(tint, Offset((r[0] + 3f) * s, (r[1] + 1f) * s), Size((r[2] - r[0]) * s, (r[3] - r[1]) * s), style = Stroke(width = 1.6f * s))
    }
}

private class Pen(val d: DrawScope, val color: Color) {
    val s = d.size.minDimension / 24f
    val stroke = Stroke(width = 1.9f * s, cap = StrokeCap.Round, join = StrokeJoin.Round)
    private fun path(closed: Boolean, v: FloatArray): Path {
        val p = Path()
        p.moveTo(v[0] * s, v[1] * s)
        var i = 2
        while (i < v.size) { p.lineTo(v[i] * s, v[i + 1] * s); i += 2 }
        if (closed) p.close()
        return p
    }
    fun line(vararg v: Float) = d.drawPath(path(false, v), color, style = stroke)
    fun poly(vararg v: Float) = d.drawPath(path(true, v), color, style = stroke)
    fun circle(cx: Float, cy: Float, r: Float) = d.drawCircle(color, r * s, Offset(cx * s, cy * s), style = stroke)
    fun dot(cx: Float, cy: Float, r: Float) = d.drawCircle(color, r * s, Offset(cx * s, cy * s))
    fun rect(l: Float, t: Float, r: Float, b: Float) = d.drawRect(color, Offset(l * s, t * s), Size((r - l) * s, (b - t) * s), style = stroke)
    fun curve(build: Path.(Float) -> Unit) { val p = Path(); p.build(s); d.drawPath(p, color, style = stroke) }
}

private fun DrawScope.drawIc(ic: Ic, color: Color) {
    val g = Pen(this, color)
    when (ic) {
        Ic.PENCIL -> { g.poly(4f, 20f, 5f, 15f, 16f, 4f, 20f, 8f, 9f, 19f); g.line(13f, 7f, 17f, 11f) }
        Ic.INK -> { g.poly(12f, 3f, 18f, 11f, 14f, 16f, 10f, 16f, 6f, 11f); g.line(12f, 3f, 12f, 11f); g.dot(12f, 12f, 1.3f); g.line(8f, 20f, 16f, 20f) }
        Ic.MARKER -> { g.poly(8f, 10f, 16f, 10f, 16f, 21f, 8f, 21f); g.poly(9f, 10f, 10f, 4f, 14f, 4f, 15f, 10f) }
        Ic.AIRBRUSH -> listOf(7f to 8f, 12f to 5f, 17f to 8f, 9f to 12f, 15f to 12f, 12f to 16f, 6f to 16f, 18f to 16f, 12f to 20f).forEach { g.dot(it.first, it.second, 1.4f) }
        Ic.WATERCOLOR -> g.curve { s -> moveTo(12 * s, 3 * s); cubicTo(12 * s, 3 * s, 5 * s, 11 * s, 5 * s, 15 * s); cubicTo(5 * s, 19 * s, 8 * s, 21 * s, 12 * s, 21 * s)
            cubicTo(16 * s, 21 * s, 19 * s, 19 * s, 19 * s, 15 * s); cubicTo(19 * s, 11 * s, 12 * s, 3 * s, 12 * s, 3 * s); close() }
        Ic.ERASER -> { g.poly(3f, 16f, 12f, 5f, 19f, 10f, 11f, 20f, 7f, 20f); g.line(8f, 11f, 15f, 16f) }
        Ic.FILL -> { g.poly(5f, 12f, 11f, 5f, 18f, 12f, 11f, 19f); g.line(11f, 5f, 11f, 2.5f); g.dot(20f, 18f, 1.8f) }
        Ic.PICKER -> { g.line(5f, 19f, 13f, 11f); g.line(11f, 9f, 15f, 13f); g.line(14f, 6f, 18f, 10f); g.line(16f, 4f, 20f, 8f) }
        Ic.BACK -> { g.line(19f, 12f, 5f, 12f); g.line(11f, 6f, 5f, 12f, 11f, 18f) }
        Ic.EXPORT -> { g.line(12f, 4f, 12f, 15f); g.line(7f, 10f, 12f, 15f, 17f, 10f); g.line(5f, 15f, 5f, 20f, 19f, 20f, 19f, 15f) }
        Ic.MODE -> { g.line(5f, 8f, 19f, 8f); g.line(15f, 4f, 19f, 8f, 15f, 12f); g.line(19f, 16f, 5f, 16f); g.line(9f, 12f, 5f, 16f, 9f, 20f) }
        Ic.UNDO -> { g.line(8f, 4f, 4f, 8f, 8f, 12f); g.curve { s -> moveTo(4 * s, 8 * s); cubicTo(13 * s, 7 * s, 20 * s, 9 * s, 20 * s, 17 * s) } }
        Ic.REDO -> { g.line(16f, 4f, 20f, 8f, 16f, 12f); g.curve { s -> moveTo(20 * s, 8 * s); cubicTo(11 * s, 7 * s, 4 * s, 9 * s, 4 * s, 17 * s) } }
        Ic.FIT -> { g.line(4f, 9f, 4f, 4f, 9f, 4f); g.line(15f, 4f, 20f, 4f, 20f, 9f); g.line(20f, 15f, 20f, 20f, 15f, 20f); g.line(9f, 20f, 4f, 20f, 4f, 15f) }
        Ic.CLEAR -> { g.line(5f, 7f, 19f, 7f); g.line(9f, 7f, 9f, 4f, 15f, 4f, 15f, 7f); g.poly(7f, 7f, 8f, 20f, 16f, 20f, 17f, 7f); g.line(10f, 10f, 10f, 17f); g.line(14f, 10f, 14f, 17f) }
        Ic.LAYERS -> { g.poly(12f, 3f, 21f, 8f, 12f, 13f, 3f, 8f); g.line(3f, 12f, 12f, 17f, 21f, 12f); g.line(3f, 16f, 12f, 21f, 21f, 16f) }
        Ic.GUIDES -> { g.line(12f, 3f, 12f, 21f); g.line(3f, 12f, 21f, 12f); g.circle(12f, 12f, 5f) }
        Ic.CURVE -> { g.line(4f, 4f, 4f, 20f, 20f, 20f); g.curve { s -> moveTo(4 * s, 20 * s); cubicTo(10 * s, 20 * s, 14 * s, 4 * s, 20 * s, 4 * s) } }
        Ic.CALIB -> { g.circle(12f, 12f, 8f); g.circle(12f, 12f, 4f); g.dot(12f, 12f, 1.2f) }
        Ic.CUBE -> { g.poly(12f, 3f, 20f, 8f, 20f, 16f, 12f, 21f, 4f, 16f, 4f, 8f); g.line(4f, 8f, 12f, 13f, 20f, 8f); g.line(12f, 13f, 12f, 21f) }
        Ic.MOUNTAIN -> g.poly(3f, 20f, 9f, 9f, 13f, 15f, 16f, 11f, 21f, 20f)
        Ic.ADD -> { g.line(12f, 5f, 12f, 19f); g.line(5f, 12f, 19f, 12f) }
        Ic.UP -> g.line(6f, 15f, 12f, 9f, 18f, 15f)
        Ic.DOWN -> g.line(6f, 9f, 12f, 15f, 18f, 9f)
        Ic.LEFT -> g.line(15f, 6f, 9f, 12f, 15f, 18f)
        Ic.RIGHT -> g.line(9f, 6f, 15f, 12f, 9f, 18f)
        Ic.EYE -> { g.curve { s -> moveTo(2 * s, 12 * s); cubicTo(6 * s, 5 * s, 18 * s, 5 * s, 22 * s, 12 * s); cubicTo(18 * s, 19 * s, 6 * s, 19 * s, 2 * s, 12 * s); close() }; g.circle(12f, 12f, 3f) }
        Ic.GRID -> { g.rect(4f, 4f, 20f, 20f); g.line(9.3f, 4f, 9.3f, 20f); g.line(14.7f, 4f, 14.7f, 20f); g.line(4f, 9.3f, 20f, 9.3f); g.line(4f, 14.7f, 20f, 14.7f) }
        Ic.PALETTE -> { g.circle(12f, 12f, 9f); g.dot(8f, 10f, 1.4f); g.dot(12f, 7f, 1.4f); g.dot(16f, 10f, 1.4f); g.dot(15f, 15f, 1.4f) }
        Ic.STYLE -> { g.line(5f, 19f, 14f, 10f); g.line(18f, 3f, 18f, 9f); g.line(15f, 6f, 21f, 6f); g.line(8f, 5f, 8f, 8f); g.line(6.5f, 6.5f, 9.5f, 6.5f) }
        Ic.SYMMETRY -> { g.line(12f, 3f, 12f, 21f); g.poly(9f, 7f, 3f, 17f, 9f, 17f); g.poly(15f, 7f, 21f, 17f, 15f, 17f) }
        Ic.PERSPECTIVE -> { g.line(3f, 19f, 12f, 9f); g.line(21f, 19f, 12f, 9f); g.line(3f, 19f, 21f, 19f); g.line(12f, 9f, 12f, 19f) }
        Ic.RULER -> { g.poly(3f, 16f, 16f, 3f, 21f, 8f, 8f, 21f); g.line(7f, 12f, 9f, 14f); g.line(10f, 9f, 12f, 11f); g.line(13f, 6f, 15f, 8f) }
        Ic.SLIDERS -> { g.line(4f, 8f, 20f, 8f); g.line(4f, 16f, 20f, 16f); g.circle(9f, 8f, 2.5f); g.circle(15f, 16f, 2.5f) }
        Ic.PERSON -> { g.circle(12f, 6f, 3f); g.line(12f, 9f, 12f, 16f); g.line(6f, 11f, 18f, 11f); g.line(8f, 21f, 12f, 16f, 16f, 21f) }
        Ic.SHAPES -> { g.circle(9f, 9f, 5f); g.rect(11f, 11f, 20f, 20f) }
        Ic.TOPBAR -> { g.rect(3f, 5f, 21f, 19f); g.line(3f, 10f, 21f, 10f) }
        Ic.SIDEBAR -> { g.rect(3f, 5f, 21f, 19f); g.line(15f, 5f, 15f, 19f) }
        Ic.SEL_RECT -> { g.line(4f, 4f, 9f, 4f); g.line(15f, 4f, 20f, 4f, 20f, 9f); g.line(20f, 15f, 20f, 20f, 15f, 20f); g.line(9f, 20f, 4f, 20f, 4f, 15f); g.line(4f, 9f, 4f, 4f) }
        Ic.SEL_ELLIPSE -> for (i in 0 until 8) {
            val a0 = Math.toRadians(i * 45.0 + 6); val a1 = Math.toRadians(i * 45.0 + 30)
            g.line(12f + 8f * Math.cos(a0).toFloat(), 12f + 8f * Math.sin(a0).toFloat(), 12f + 8f * Math.cos(a1).toFloat(), 12f + 8f * Math.sin(a1).toFloat())
        }
        Ic.SEL_LASSO -> { g.curve { s -> moveTo(8 * s, 14 * s); cubicTo(2 * s, 10 * s, 8 * s, 3 * s, 14 * s, 4 * s); cubicTo(21 * s, 5 * s, 21 * s, 13 * s, 13 * s, 14 * s); cubicTo(11 * s, 14 * s, 9 * s, 14 * s, 8 * s, 14 * s) }; g.line(9f, 15f, 7f, 21f) }
        Ic.COPY -> { g.rect(8f, 8f, 20f, 20f); g.line(8f, 16f, 4f, 16f, 4f, 4f, 16f, 4f, 16f, 8f) }
        Ic.CHECK -> g.line(5f, 12f, 10f, 17f, 19f, 7f)
        Ic.CLOSE -> { g.line(6f, 6f, 18f, 18f); g.line(18f, 6f, 6f, 18f) }
        Ic.FLIP_V -> { g.line(3f, 12f, 21f, 12f); g.poly(7f, 9f, 17f, 9f, 12f, 3f); g.poly(7f, 15f, 17f, 15f, 12f, 21f) }
        Ic.MOVE -> { g.line(12f, 3f, 12f, 21f); g.line(3f, 12f, 21f, 12f); g.line(9f, 6f, 12f, 3f, 15f, 6f); g.line(9f, 18f, 12f, 21f, 15f, 18f); g.line(6f, 9f, 3f, 12f, 6f, 15f); g.line(18f, 9f, 21f, 12f, 18f, 15f) }
        Ic.WAND -> { g.line(4f, 20f, 13f, 11f); g.line(17f, 3f, 17f, 11f); g.line(13f, 7f, 21f, 7f); g.line(14.2f, 4.2f, 19.8f, 9.8f); g.line(19.8f, 4.2f, 14.2f, 9.8f) }
        Ic.GRADIENT -> { g.rect(4f, 4f, 20f, 20f); g.line(9f, 6f, 9f, 18f); g.line(13f, 8f, 13f, 16f); g.line(17f, 10f, 17f, 14f) }
        Ic.PATTERN -> { g.rect(4f, 4f, 20f, 20f); g.dot(9f, 9f, 1.5f); g.dot(15f, 9f, 1.5f); g.dot(9f, 15f, 1.5f); g.dot(15f, 15f, 1.5f) }
        Ic.CLIP -> { g.poly(4f, 13f, 20f, 13f, 20f, 20f, 4f, 20f); g.line(12f, 4f, 12f, 10f); g.line(9f, 7f, 12f, 10f, 15f, 7f) }
        Ic.GPEN -> { g.poly(12f, 3f, 17f, 12f, 12f, 21f, 7f, 12f); g.line(12f, 10f, 12f, 16f); g.dot(12f, 9f, 1.2f) }
        Ic.FOCUS -> for (i in 0 until 12) {
            val a = Math.toRadians(i * 30.0)
            g.line(12f + 4f * Math.cos(a).toFloat(), 12f + 4f * Math.sin(a).toFloat(), 12f + 10f * Math.cos(a).toFloat(), 12f + 10f * Math.sin(a).toFloat())
        }
        Ic.SPEED -> { g.line(3f, 6f, 17f, 6f); g.line(7f, 10f, 21f, 10f); g.line(3f, 14f, 15f, 14f); g.line(8f, 18f, 20f, 18f) }
        Ic.PANELS -> { g.rect(3f, 3f, 11f, 11f); g.rect(13f, 3f, 21f, 21f); g.rect(3f, 13f, 11f, 21f) }
        Ic.TEXT -> { g.line(5f, 6f, 19f, 6f); g.line(12f, 6f, 12f, 19f); g.line(9f, 19f, 15f, 19f) }
        Ic.BUBBLE -> g.curve { s -> moveTo(12 * s, 4 * s); cubicTo(18 * s, 4 * s, 21 * s, 8 * s, 21 * s, 11 * s); cubicTo(21 * s, 15 * s, 17 * s, 18 * s, 12 * s, 18 * s)
            lineTo(7 * s, 21 * s); lineTo(8 * s, 17 * s); cubicTo(5 * s, 16 * s, 3 * s, 14 * s, 3 * s, 11 * s); cubicTo(3 * s, 8 * s, 6 * s, 4 * s, 12 * s, 4 * s); close() }
        Ic.TOOLS -> { g.poly(4f, 20f, 5f, 15f, 16f, 4f, 20f, 8f, 9f, 19f); g.line(13f, 7f, 17f, 11f) }
    }
}
