// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.studiopaint.model3d.Mannequin
import app.studiopaint.model3d.MeshExport
import app.studiopaint.model3d.Relief
import app.studiopaint.model3d.Vec
import app.studiopaint.ui.theme.LocalSpColors
import app.studiopaint.ui.theme.LocalSpDims

private const val HEIGHT_SCALE = 0.35f
private val reliefPaint = Paint().apply { isAntiAlias = false }

/** Reusable vertex buffers, so dragging does not allocate on every frame. */
class ReliefRenderer(private val n: Int) {
    private val cells = (n - 1) * (n - 1)
    private val verts = FloatArray(cells * 12)
    private val colors = IntArray(cells * 6)

    private fun mix(a: Int, b: Int, t: Float): Int {
        val u = t.coerceIn(0f, 1f)
        return Color.rgb((Color.red(a) + (Color.red(b) - Color.red(a)) * u).toInt(), (Color.green(a) + (Color.green(b) - Color.green(a)) * u).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * u).toInt())
    }
    private fun heightColour(h: Float): Int = if (h < 0.5f) mix(0xFF6E9F4F.toInt(), 0xFF8C6A45.toInt(), h * 2f) else mix(0xFF8C6A45.toInt(), 0xFFF2F2F2.toInt(), (h - 0.5f) * 2f)

    /** Draws the relief far-to-near. pitch 90 looks straight down (the sculpting map). */
    fun draw(c: android.graphics.Canvas, w: Float, hh: Float, r: Relief, yaw: Float, pitch: Float) {
        val side = minOf(w, hh) * 0.82f
        val rot = Mannequin.mul(Mannequin.rotation(floatArrayOf(pitch, 0f, 0f)), Mannequin.rotation(floatArrayOf(0f, yaw, 0f)))
        // which way is "nearer" along the grid axes decides the traversal order
        val zx = rot[6]; val zz = rot[8]
        val step = 1f / (n - 1)
        fun sx(p: Vec) = w / 2f + (rot[0] * p.x + rot[1] * p.y + rot[2] * p.z) * side
        fun sy(p: Vec) = hh / 2f - (rot[3] * p.x + rot[4] * p.y + rot[5] * p.z) * side
        fun pt(i: Int, j: Int) = Vec(j * step - 0.5f, r.at(i, j) * HEIGHT_SCALE, i * step - 0.5f)
        val lx = -0.45f; val ly = 0.8f; val lz = -0.4f
        val ll = Math.sqrt((lx * lx + ly * ly + lz * lz).toDouble()).toFloat()
        var vi = 0; var ci = 0
        val iRange = if (zz > 0f) 0 until n - 1 else (n - 2) downTo 0
        val jRange = if (zx > 0f) 0 until n - 1 else (n - 2) downTo 0
        for (i in iRange) for (j in jRange) {
            val p00 = pt(i, j); val p01 = pt(i, j + 1); val p10 = pt(i + 1, j); val p11 = pt(i + 1, j + 1)
            val avg = (r.at(i, j) + r.at(i, j + 1) + r.at(i + 1, j) + r.at(i + 1, j + 1)) / 4f
            val nrm = r.normal(i, j, HEIGHT_SCALE)
            val shade = (0.38f + 0.62f * ((nrm.x * lx + nrm.y * ly + nrm.z * lz) / ll).coerceAtLeast(0f)).coerceIn(0f, 1f)
            val base = heightColour(avg)
            val col = Color.rgb((Color.red(base) * shade).toInt(), (Color.green(base) * shade).toInt(), (Color.blue(base) * shade).toInt())
            val xs = floatArrayOf(sx(p00), sx(p01), sx(p10), sx(p11)); val ys = floatArrayOf(sy(p00), sy(p01), sy(p10), sy(p11))
            // two triangles: (00, 10, 01) and (01, 10, 11)
            val order = intArrayOf(0, 2, 1, 1, 2, 3)
            for (o in order) { verts[vi++] = xs[o]; verts[vi++] = ys[o]; colors[ci++] = col }
        }
        c.drawVertices(android.graphics.Canvas.VertexMode.TRIANGLES, vi, verts, 0, null, 0, colors, 0, null, 0, 0, reliefPaint)
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ReliefDialog(onInsert: (render: (w: Int, h: Int) -> Bitmap) -> Unit, onClose: () -> Unit) {
    val c = LocalSpColors.current
    val d = LocalSpDims.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val relief = remember { Relief(64) }
    val renderer = remember { ReliefRenderer(relief.n) }
    var ver by remember { mutableIntStateOf(0) }
    var tool by remember { mutableStateOf(Relief.Tool.RAISE) }
    var brushSize by remember { mutableFloatStateOf(0.12f) }
    var strength by remember { mutableFloatStateOf(0.6f) }
    var view3d by remember { mutableStateOf(false) }
    val curTool by rememberUpdatedState(tool)
    val curSize by rememberUpdatedState(brushSize)
    val curStrength by rememberUpdatedState(strength)
    var yaw by remember { mutableFloatStateOf(30f) }
    var pitch by remember { mutableFloatStateOf(45f) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = c.bg) {
            Row(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Canvas(
                        Modifier.weight(1f).fillMaxWidth().background(c.canvasSurround).pointerInput(view3d) {
                            if (view3d) detectDragGestures { _, drag -> yaw += drag.x * 0.5f; pitch = (pitch + drag.y * 0.4f).coerceIn(5f, 89f) }
                            else {
                                fun sculpt(o: androidx.compose.ui.geometry.Offset) {
                                    val side = minOf(size.width, size.height) * 0.82f
                                    val gx = (o.x - size.width / 2f) / side + 0.5f; val gz = (o.y - size.height / 2f) / side + 0.5f
                                    if (gx in 0f..1f && gz in 0f..1f) { relief.apply(curTool, gx, gz, curSize, curStrength); ver++ }
                                }
                                detectDragGestures(onDragStart = { sculpt(it) }) { ch, _ -> sculpt(ch.position) }
                            }
                        },
                    ) {
                        @Suppress("UNUSED_EXPRESSION") ver
                        drawIntoCanvas { renderer.draw(it.nativeCanvas, this.size.width, this.size.height, relief, if (view3d) yaw else 0f, if (view3d) pitch else 90f) }
                    }
                }
                Column(Modifier.width(300.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.relief), color = c.text, style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(Relief.Tool.RAISE to R.string.relief_raise, Relief.Tool.LOWER to R.string.relief_lower,
                            Relief.Tool.SMOOTH to R.string.relief_smooth, Relief.Tool.FLATTEN to R.string.relief_flatten).forEach { (t, res) ->
                            if (t == tool) Button({ tool = t }, Modifier.heightIn(min = d.minTarget)) { Text(stringResource(res), maxLines = 1) }
                            else OutlinedButton({ tool = t }, Modifier.heightIn(min = d.minTarget)) { Text(stringResource(res), maxLines = 1) }
                        }
                    }
                    Text(stringResource(R.string.relief_size_fmt, (brushSize * 100).toInt()), color = c.text)
                    Slider(brushSize, { brushSize = it }, valueRange = 0.03f..0.35f)
                    Text(stringResource(R.string.relief_strength_fmt, (strength * 100).toInt()), color = c.text)
                    Slider(strength, { strength = it }, valueRange = 0.1f..1f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(view3d, { view3d = it }); Text(stringResource(R.string.relief_view3d), color = c.text)
                    }
                    Text(stringResource(if (view3d) R.string.relief_hint_3d else R.string.relief_hint_map), color = c.textMuted)
                    OutlinedButton({ relief.reset(); ver++ }, Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.relief_reset)) }
                    Button({
                        onInsert { w, h -> Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { renderer.draw(android.graphics.Canvas(it), w.toFloat(), h.toFloat(), relief, if (view3d) yaw else 0f, if (view3d) pitch else 90f) } }
                        onClose()
                    }, Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.mq_insert)) }
                    OutlinedButton({ exportRelief(ctx, relief, false) }, Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.mq_export_obj)) }
                    OutlinedButton({ exportRelief(ctx, relief, true) }, Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.mq_export_gltf)) }
                    OutlinedButton(onClose, Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.close)) }
                }
            }
        }
    }
}

private fun exportRelief(ctx: Context, relief: Relief, gltf: Boolean) {
    val m = relief.mesh(HEIGHT_SCALE)
    val name = "relief-" + System.currentTimeMillis() + if (gltf) ".gltf" else ".obj"
    val bytes = (if (gltf) MeshExport.gltf(m, "relief") else MeshExport.obj(m, "relief")).toByteArray()
    val values = android.content.ContentValues().apply {
        put(android.provider.MediaStore.Downloads.DISPLAY_NAME, name)
        put(android.provider.MediaStore.Downloads.MIME_TYPE, if (gltf) "model/gltf+json" else "text/plain")
        put(android.provider.MediaStore.Downloads.RELATIVE_PATH, "Download/StudioPaint")
    }
    val uri = ctx.contentResolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
    val ok = uri != null && runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) } }.isSuccess
    if (!ok && uri != null) ctx.contentResolver.delete(uri, null, null)
    Toast.makeText(ctx, if (ok) ctx.getString(R.string.mq_exported_fmt, name) else ctx.getString(R.string.export_failed), Toast.LENGTH_LONG).show()
}
