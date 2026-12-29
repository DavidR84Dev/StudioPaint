// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.studiopaint.model3d.Mesh
import app.studiopaint.model3d.Vec
import app.studiopaint.model3d.box
import app.studiopaint.model3d.cone
import app.studiopaint.model3d.cylinder
import app.studiopaint.model3d.scaled
import app.studiopaint.ui.Ic
import app.studiopaint.ui.SpIcon
import app.studiopaint.ui.ToolTile
import app.studiopaint.ui.theme.LocalSpColors
import app.studiopaint.ui.theme.LocalSpDims

enum class Solid { CUBE, CYLINDER, CONE, SPHERE }

private fun buildSolid(s: Solid, sx: Float, sy: Float, sz: Float): Mesh {
    val m = Mesh()
    when (s) {
        Solid.CUBE -> m.box(1f, 1f, 1f)
        Solid.CYLINDER -> m.cylinder(0.5f, 1f)
        Solid.CONE -> m.cone(0.5f, 1f)
        Solid.SPHERE -> m.sphere(Vec(0f, 0f, 0f), 0.5f, 28, 16)
    }
    return m.scaled(sx, sy, sz)
}

/** Pick a cube, cylinder, cone or sphere, turn and stretch it, then drop it on the page as a shaded reference to draw over. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SolidsDialog(onPlace: (Bitmap) -> Unit, onClose: () -> Unit) {
    val c = LocalSpColors.current
    val d = LocalSpDims.current
    var solid by remember { mutableStateOf(Solid.CUBE) }
    var sx by remember { mutableFloatStateOf(1f) }
    var sy by remember { mutableFloatStateOf(1f) }
    var sz by remember { mutableFloatStateOf(1f) }
    var yaw by remember { mutableFloatStateOf(30f) }
    var pitch by remember { mutableFloatStateOf(25f) }
    var persp by remember { mutableFloatStateOf(0.5f) }
    fun render(px: Int): Bitmap {
        val b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888)
        MeshViewer.draw(android.graphics.Canvas(b), px.toFloat(), px.toFloat(), buildSolid(solid, sx, sy, sz), yaw, pitch, persp, 0xFFB8BEC8.toInt())
        return b
    }
    val preview = remember(solid, sx, sy, sz, yaw, pitch, persp) { render(600) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.94f), color = c.bg, shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)) {
            BoxWithConstraints(Modifier.fillMaxSize().padding(14.dp)) {
                val wide = maxWidth > 640.dp
                val view: @Composable (Modifier) -> Unit = { m ->
                    Box(m.background(Color.White, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(8.dp), contentAlignment = Alignment.Center) {
                        Image(preview.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    }
                }
                val controls: @Composable ColumnScope.() -> Unit = {
                    Text(stringResource(R.string.solids_title), color = c.text, style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Solid.values().forEach { s -> ToolTile(solidLabel(s), solid == s, 80.dp, { solid = s }) { SpIcon(Ic.CUBE) } }
                    }
                    Text(stringResource(R.string.solid_width_fmt, (sx * 100).toInt()), color = c.text); Slider(sx, { sx = it }, valueRange = 0.3f..2.5f)
                    Text(stringResource(R.string.solid_height_fmt, (sy * 100).toInt()), color = c.text); Slider(sy, { sy = it }, valueRange = 0.3f..2.5f)
                    Text(stringResource(R.string.solid_depth_fmt, (sz * 100).toInt()), color = c.text); Slider(sz, { sz = it }, valueRange = 0.3f..2.5f)
                    Text(stringResource(R.string.solid_yaw_fmt, yaw.toInt()), color = c.text); Slider(yaw, { yaw = it }, valueRange = -180f..180f)
                    Text(stringResource(R.string.solid_pitch_fmt, pitch.toInt()), color = c.text); Slider(pitch, { pitch = it }, valueRange = -90f..90f)
                    Text(stringResource(R.string.solid_persp_fmt, (persp * 100).toInt()), color = c.text); Slider(persp, { persp = it }, valueRange = 0f..1f)
                    Text(stringResource(R.string.solid_hint), color = c.textMuted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClose, Modifier.weight(1f).heightIn(min = d.minTarget)) { Text(stringResource(R.string.cancel)) }
                        Button({ onPlace(render(1000)); onClose() }, Modifier.weight(1f).heightIn(min = d.minTarget)) { Text(stringResource(R.string.text_place)) }
                    }
                }
                if (wide) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    view(Modifier.weight(1f).fillMaxHeight())
                    Column(Modifier.width(380.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp), content = controls)
                } else Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    view(Modifier.fillMaxWidth().height(220.dp))
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp), content = controls)
                }
            }
        }
    }
}

@Composable
private fun solidLabel(s: Solid) = stringResource(when (s) {
    Solid.CUBE -> R.string.solid_cube; Solid.CYLINDER -> R.string.solid_cylinder; Solid.CONE -> R.string.solid_cone; Solid.SPHERE -> R.string.solid_sphere
})
