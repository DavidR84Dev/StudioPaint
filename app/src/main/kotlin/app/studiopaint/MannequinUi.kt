// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.provider.MediaStore
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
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
import app.studiopaint.ui.theme.LocalSpColors
import app.studiopaint.ui.theme.LocalSpDims

private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3A3A3A.toInt(); strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD9C7A8.toInt(); strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }
private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x33FFFFFF; strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }

/** Draws the posed figure, far parts first. Weak perspective; the figure is centred and fits the box. */
fun drawMannequin(c: android.graphics.Canvas, w: Float, h: Float, pose: Mannequin.Pose, yaw: Float, pitch: Float) {
    val scale = minOf(w, h) / 2.2f
    val ink = maxOf(2f, scale * 0.012f)
    class Item(val ax: Float, val ay: Float, val bx: Float, val by: Float, val rr: Float, val z: Float, val sphere: Boolean)
    val items = Mannequin.parts(pose).map { p ->
        val a = Mannequin.view(p.a, yaw, pitch); val b = Mannequin.view(p.b, yaw, pitch)
        Item(w / 2f + a.x * scale, h / 2f - a.y * scale, w / 2f + b.x * scale, h / 2f - b.y * scale, p.r * scale, (a.z + b.z) / 2f, p.sphere)
    }.sortedBy { it.z }
    for (i in items) {
        outlinePaint.strokeWidth = i.rr * 2f + ink * 2f; fillPaint.strokeWidth = i.rr * 2f; shadePaint.strokeWidth = i.rr * 0.7f
        c.drawLine(i.ax, i.ay, i.bx, i.by, outlinePaint)
        c.drawLine(i.ax, i.ay, i.bx, i.by, fillPaint)
        c.drawLine(i.ax - i.rr * 0.25f, i.ay - i.rr * 0.25f, i.bx - i.rr * 0.25f, i.by - i.rr * 0.25f, shadePaint)
    }
}

private fun saveModel(ctx: Context, name: String, mime: String, bytes: ByteArray): Boolean {
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, name); put(MediaStore.Downloads.MIME_TYPE, mime)
        put(MediaStore.Downloads.RELATIVE_PATH, "Download/StudioPaint")
    }
    val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return false
    val ok = runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { it.write(bytes) } }.isSuccess
    if (!ok) ctx.contentResolver.delete(uri, null, null)
    return ok
}

@Composable
private fun jointLabel(key: String): String {
    val base = key.removeSuffix("L").removeSuffix("R")
    val b = stringResource(when (base) {
        "pelvis" -> R.string.joint_pelvis; "spine" -> R.string.joint_spine; "neck" -> R.string.joint_neck; "head" -> R.string.joint_head
        "shoulder" -> R.string.joint_shoulder; "elbow" -> R.string.joint_elbow; "hip" -> R.string.joint_hip; else -> R.string.joint_knee
    })
    return when {
        key.endsWith("L") && key.length > base.length -> b + " " + stringResource(R.string.side_left)
        key.endsWith("R") && key.length > base.length -> b + " " + stringResource(R.string.side_right)
        else -> b
    }
}

@Composable
private fun poseLabel(id: String): String = stringResource(when (id) {
    "stand" -> R.string.pose_stand; "walk" -> R.string.pose_walk; "run" -> R.string.pose_run
    "sit" -> R.string.pose_sit; "cheer" -> R.string.pose_cheer; else -> R.string.pose_tpose
})

/**
 * Full-screen mannequin: drag to turn it, pick a pose, adjust joints (Studio), put it into the drawing as a
 * translucent reference layer, or export the posed 3D model. [simple] (Creative mode) keeps only the poses and "insert".
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun MannequinDialog(simple: Boolean, onInsert: (render: (w: Int, h: Int) -> Bitmap) -> Unit, onClose: () -> Unit) {
    val c = LocalSpColors.current
    val d = LocalSpDims.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var pose by remember { mutableStateOf(Mannequin.presets.first().second) }
    var yaw by remember { mutableFloatStateOf(25f) }
    var pitch by remember { mutableFloatStateOf(-8f) }
    var joint by remember { mutableStateOf("shoulderL") }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = c.bg) {
            Row(Modifier.fillMaxSize().systemBarsPadding().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Canvas(
                        Modifier.weight(1f).fillMaxWidth().background(c.canvasSurround).pointerInput(Unit) {
                            detectDragGestures { _, drag -> yaw += drag.x * 0.5f; pitch = (pitch - drag.y * 0.4f).coerceIn(-85f, 85f) }
                        },
                    ) { drawIntoCanvas { drawMannequin(it.nativeCanvas, size.width, size.height, pose, yaw, pitch) } }
                    Text(stringResource(R.string.mq_hint), color = c.textMuted)
                }
                Column(Modifier.width(300.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.mannequin), color = c.text, style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Mannequin.presets.forEach { (id, p) ->
                            OutlinedButton({ pose = p }, Modifier.heightIn(min = d.minTarget)) { Text(poseLabel(id), maxLines = 1) }
                        }
                    }
                    if (!simple) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Mannequin.joints.forEach { j ->
                                if (j == joint) Button({ joint = j }, Modifier.heightIn(min = d.minTarget), contentPadding = PaddingValues(8.dp)) { Text(jointLabel(j), maxLines = 1) }
                                else OutlinedButton({ joint = j }, Modifier.heightIn(min = d.minTarget), contentPadding = PaddingValues(8.dp)) { Text(jointLabel(j), maxLines = 1) }
                            }
                        }
                        val a = pose.angle(joint)
                        listOf(R.string.axis_bend, R.string.axis_twist, R.string.axis_swing).forEachIndexed { k, res ->
                            Text(stringResource(res) + ": " + a[k].toInt() + "°", color = c.text)
                            Slider(a[k], { v -> val n = a.copyOf(); n[k] = v; pose = pose.with(joint, n[0], n[1], n[2]) }, valueRange = -180f..180f)
                        }
                    }
                    Button({
                        onInsert { w, h -> Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { drawMannequin(android.graphics.Canvas(it), w.toFloat(), h.toFloat(), pose, yaw, pitch) } }
                        onClose()
                    }, Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.mq_insert)) }
                    if (!simple) {
                        OutlinedButton({
                            val m = Mannequin.mesh(pose); val name = "mannequin-" + System.currentTimeMillis() + ".obj"
                            val ok = saveModel(ctx, name, "text/plain", MeshExport.obj(m, "mannequin").toByteArray())
                            Toast.makeText(ctx, if (ok) ctx.getString(R.string.mq_exported_fmt, name) else ctx.getString(R.string.export_failed), Toast.LENGTH_LONG).show()
                        }, Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.mq_export_obj)) }
                        OutlinedButton({
                            val m = Mannequin.mesh(pose); val name = "mannequin-" + System.currentTimeMillis() + ".gltf"
                            val ok = saveModel(ctx, name, "model/gltf+json", MeshExport.gltf(m, "mannequin").toByteArray())
                            Toast.makeText(ctx, if (ok) ctx.getString(R.string.mq_exported_fmt, name) else ctx.getString(R.string.export_failed), Toast.LENGTH_LONG).show()
                        }, Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.mq_export_gltf)) }
                    }
                    OutlinedButton(onClose, Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.close)) }
                }
            }
        }
    }
}
