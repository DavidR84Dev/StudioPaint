// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.SweepGradient
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.studiopaint.ColourTheory.Harmony
import app.studiopaint.ui.Ic
import app.studiopaint.ui.SpIcon
import app.studiopaint.ui.theme.LocalSpColors
import app.studiopaint.ui.theme.LocalSpDims
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private const val RING = 0.17f        // ring thickness as a fraction of the wheel's diameter

/** A hue ring with a saturation/value square inside it; harmony hues are marked on the ring. */
@Composable
private fun ColourWheel(hsv: Hsv, marks: List<Hsv>, onChange: (Hsv) -> Unit, modifier: Modifier) {
    val ring = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE } }
    val fillP = remember { Paint(Paint.ANTI_ALIAS_FLAG) }
    val line = remember { Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE } }
    val cur by rememberUpdatedState(hsv)
    Canvas(
        modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val d = size.width.toFloat(); val cx = d / 2f; val cy = d / 2f
                val outer = d / 2f - 2f; val inner = outer - d * RING
                val half = inner * 0.68f
                val dist0 = hypot(down.position.x - cx, down.position.y - cy)
                val inSquare = Math.abs(down.position.x - cx) <= half && Math.abs(down.position.y - cy) <= half
                val mode = if (dist0 >= inner - 2f) 1 else if (inSquare) 2 else 0
                fun apply(x: Float, y: Float) {
                    if (mode == 1) {
                        val a = Math.toDegrees(atan2((y - cy).toDouble(), (x - cx).toDouble())).toFloat()
                        onChange(cur.with(h = a))
                    } else if (mode == 2) {
                        val s = ((x - (cx - half)) / (2 * half)).coerceIn(0f, 1f)
                        val v = 1f - ((y - (cy - half)) / (2 * half)).coerceIn(0f, 1f)
                        onChange(cur.with(s = s, v = v))
                    }
                }
                if (mode == 0) return@awaitEachGesture
                apply(down.position.x, down.position.y); down.consume()
                do {
                    val ev = awaitPointerEvent()
                    ev.changes.firstOrNull()?.let { apply(it.position.x, it.position.y); it.consume() }
                } while (ev.changes.any { it.pressed })
            }
        },
    ) {
        drawIntoCanvas { cv ->
            val c = cv.nativeCanvas
            val d = size.width; val cx = d / 2f; val cy = d / 2f
            val outer = d / 2f - 2f; val thick = d * RING; val mid = outer - thick / 2f; val inner = outer - thick
            val hues = IntArray(13) { ColourTheory.toArgb(Hsv(it * 30f, 1f, 1f)) }
            ring.shader = SweepGradient(cx, cy, hues, null); ring.strokeWidth = thick
            c.drawCircle(cx, cy, mid, ring)
            val half = inner * 0.68f
            val pure = ColourTheory.toArgb(Hsv(hsv.h, 1f, 1f))
            fillP.shader = LinearGradient(cx - half, 0f, cx + half, 0f, 0xFFFFFFFF.toInt(), pure, Shader.TileMode.CLAMP)
            c.drawRect(cx - half, cy - half, cx + half, cy + half, fillP)
            fillP.shader = LinearGradient(0f, cy - half, 0f, cy + half, 0x00000000, 0xFF000000.toInt(), Shader.TileMode.CLAMP)
            c.drawRect(cx - half, cy - half, cx + half, cy + half, fillP)
            fillP.shader = null
            fun marker(x: Float, y: Float, r: Float, col: Int) {
                fillP.color = col; c.drawCircle(x, y, r, fillP)
                line.strokeWidth = 3f; line.color = 0xFFFFFFFF.toInt(); c.drawCircle(x, y, r, line)
                line.strokeWidth = 1.5f; line.color = 0xFF000000.toInt(); c.drawCircle(x, y, r + 2f, line)
            }
            for (m in marks) {
                val a = Math.toRadians(m.h.toDouble())
                marker(cx + (mid * cos(a)).toFloat(), cy + (mid * sin(a)).toFloat(), thick * 0.2f, ColourTheory.toArgb(m))
            }
            val a = Math.toRadians(hsv.h.toDouble())
            marker(cx + (mid * cos(a)).toFloat(), cy + (mid * sin(a)).toFloat(), thick * 0.34f, pure)
            marker(cx - half + hsv.s * 2 * half, cy - half + (1f - hsv.v) * 2 * half, thick * 0.3f, ColourTheory.toArgb(hsv))
        }
    }
}

@Composable
private fun SwatchRow(colours: List<Int>, selected: Int?, onPick: (Int) -> Unit) {
    val c = LocalSpColors.current
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        colours.forEach { col ->
            Box(
                Modifier.size(40.dp).background(Color(col), CircleShape)
                    .border(if (col == selected) 3.dp else 1.dp, if (col == selected) c.focus else c.border, CircleShape)
                    .clickable { onPick(col) }.semantics { contentDescription = ColourTheory.hex(col) },
            )
        }
    }
}

private fun copyHex(ctx: Context, argb: Int) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("colour", ColourTheory.hex(argb)))
    Toast.makeText(ctx, ctx.getString(R.string.colour_copied_fmt, ColourTheory.hex(argb)), Toast.LENGTH_SHORT).show()
}

/**
 * Colour picker with a hue ring and an S/V square, a colour-theory section (harmonies marked on the ring) and a light and
 * shadow helper for shading. [recent] lists the last colours used, most recent first.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColourWheelDialog(initial: Int, recent: List<Int>, onPick: (Int) -> Unit, onClose: () -> Unit) {
    val c = LocalSpColors.current
    val d = LocalSpDims.current
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var hsv by remember { mutableStateOf(ColourTheory.fromArgb(initial)) }
    var harmony by remember { mutableStateOf(Harmony.COMPLEMENT) }
    var theory by remember { mutableStateOf(false) }
    fun set(n: Hsv) { hsv = n; onPick(ColourTheory.toArgb(n)) }
    val now = ColourTheory.toArgb(hsv)
    val marks = if (theory) ColourTheory.harmony(hsv, harmony).drop(if (harmony == Harmony.ANALOGOUS) 0 else 1).filter { it.h != hsv.h || harmony == Harmony.MONO } else emptyList()
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.94f), color = c.bg, shape = RoundedCornerShape(20.dp)) {
            BoxWithConstraints(Modifier.fillMaxSize().padding(14.dp)) {
                val wide = maxWidth > 640.dp
                val wheel = if (wide) minOf(maxHeight - 8.dp, 380.dp) else minOf(maxWidth, 320.dp)
                val body: @Composable ColumnScope.() -> Unit = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.size(44.dp).background(Color(now), RoundedCornerShape(10.dp)).border(1.dp, c.border, RoundedCornerShape(10.dp)))
                        Text(ColourTheory.hex(now), color = c.text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        OutlinedButton({ copyHex(ctx, now) }, Modifier.heightIn(min = d.minTarget)) { Text(stringResource(R.string.colour_copy), maxLines = 1) }
                    }
                    if (recent.isNotEmpty()) {
                        Text(stringResource(R.string.colour_recent), color = c.textMuted, fontSize = 12.sp)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            recent.forEach { col ->
                                Box(Modifier.size(36.dp).background(Color(col), CircleShape).border(1.dp, c.border, CircleShape)
                                    .clickable { set(ColourTheory.fromArgb(col)) }.semantics { contentDescription = ColourTheory.hex(col) })
                            }
                        }
                    }
                    Text(stringResource(R.string.colour_shading), color = c.text, fontWeight = FontWeight.Bold)
                    Text(stringResource(R.string.colour_shading_hint), color = c.textMuted, fontSize = 12.sp)
                    SwatchRow(ColourTheory.shading(hsv).map { ColourTheory.toArgb(it) }, now) { set(ColourTheory.fromArgb(it)) }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.Checkbox(theory, { theory = it })
                        Text(stringResource(R.string.colour_theory), color = c.text, fontWeight = FontWeight.Bold)
                    }
                    if (theory) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Harmony.values().forEach { h ->
                                val label = stringResource(harmonyLabel(h))
                                if (h == harmony) Button({ harmony = h }, Modifier.heightIn(min = 40.dp), contentPadding = PaddingValues(10.dp, 4.dp)) { Text(label, maxLines = 1) }
                                else OutlinedButton({ harmony = h }, Modifier.heightIn(min = 40.dp), contentPadding = PaddingValues(10.dp, 4.dp)) { Text(label, maxLines = 1) }
                            }
                        }
                        Text(stringResource(harmonyHint(harmony)), color = c.textMuted, fontSize = 12.sp)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            ColourTheory.harmony(hsv, harmony).forEach { hh ->
                                val col = ColourTheory.toArgb(hh)
                                Box(Modifier.size(44.dp).background(Color(col), CircleShape).border(1.dp, c.border, CircleShape)
                                    .clickable { set(hh) }.semantics { contentDescription = ColourTheory.hex(col) })
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Button(onClose, Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.done)) }
                }
                if (wide) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    ColourWheel(hsv, marks, ::set, Modifier.size(wheel))
                    Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
                } else Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    ColourWheel(hsv, marks, ::set, Modifier.size(wheel))
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = body)
                }
            }
        }
    }
}

private fun harmonyLabel(h: Harmony) = when (h) {
    Harmony.COMPLEMENT -> R.string.harm_complement; Harmony.ANALOGOUS -> R.string.harm_analogous; Harmony.TRIAD -> R.string.harm_triad
    Harmony.SPLIT -> R.string.harm_split; Harmony.TETRAD -> R.string.harm_tetrad; Harmony.MONO -> R.string.harm_mono
}

private fun harmonyHint(h: Harmony) = when (h) {
    Harmony.COMPLEMENT -> R.string.harm_complement_hint; Harmony.ANALOGOUS -> R.string.harm_analogous_hint; Harmony.TRIAD -> R.string.harm_triad_hint
    Harmony.SPLIT -> R.string.harm_split_hint; Harmony.TETRAD -> R.string.harm_tetrad_hint; Harmony.MONO -> R.string.harm_mono_hint
}
