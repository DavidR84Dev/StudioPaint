// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.canvas

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader

/** Paints for pattern and gradient fills. Shaders work in page coordinates, so patterns stay aligned from one fill to the next. */
object Fills {
    fun pattern(kind: PatternKind, period: Int, density: Float, color: Int, alpha: Float): Paint {
        val p = period.coerceIn(3, 64)
        val r = Color.red(color); val g = Color.green(color); val b = Color.blue(color)
        val px = IntArray(p * p)
        for (j in 0 until p) for (i in 0 until p) {
            var n = 0
            for (sy in 0..2) for (sx in 0..2) if (Patterns.inks(kind, i + (sx + 0.5f) / 3f, j + (sy + 0.5f) / 3f, p, density)) n++
            px[j * p + i] = Color.argb(n * 255 / 9, r, g, b)
        }
        val bmp = Bitmap.createBitmap(p, p, Bitmap.Config.ARGB_8888)
        bmp.setPixels(px, 0, p, 0, 0, p, p)
        return Paint().apply { shader = BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT); this.alpha = (alpha.coerceIn(0f, 1f) * 255f).toInt() }
    }

    /** From [c1] at the start point to [c2] at the end point (radial: the end point sets the radius). */
    fun gradient(radial: Boolean, x0: Float, y0: Float, x1: Float, y1: Float, c1: Int, c2: Int, alpha: Float): Paint {
        val len = Math.hypot((x1 - x0).toDouble(), (y1 - y0).toDouble()).toFloat().coerceAtLeast(1f)
        val sh = if (radial) RadialGradient(x0, y0, len, c1, c2, Shader.TileMode.CLAMP) else LinearGradient(x0, y0, x1, y1, c1, c2, Shader.TileMode.CLAMP)
        return Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = sh; this.alpha = (alpha.coerceIn(0f, 1f) * 255f).toInt() }
    }
}
