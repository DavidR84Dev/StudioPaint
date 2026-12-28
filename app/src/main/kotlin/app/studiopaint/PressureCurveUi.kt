// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.studiopaint.input.PressureCurve
import app.studiopaint.ui.theme.LocalSpColors
import app.studiopaint.ui.theme.LocalSpDims

/** Edits the pressure curve: drag the two handles, pick a preset, and try the pen on the pad below. */
@Composable
fun PressureCurveDialog(initial: PressureCurve, onChange: (PressureCurve) -> Unit, onClose: () -> Unit) {
    val c = LocalSpColors.current
    val d = LocalSpDims.current
    var curve by remember { mutableStateOf(initial) }
    fun set(n: PressureCurve) { curve = n; onChange(n) }
    val dots = remember { mutableStateListOf<Triple<Offset, Float, Float>>() }   // position, raw, mapped
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.pressure_curve)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Canvas(
                    Modifier.size(240.dp).background(c.surfaceRaised)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                val s = size.width.toFloat()
                                fun pos(o: Offset) = Offset((o.x / s).coerceIn(0f, 1f), (1f - o.y / s).coerceIn(0f, 1f))
                                val p = pos(down.position)
                                // grab the nearest handle
                                val first = (p - Offset(curve.x1, curve.y1)).getDistance() <= (p - Offset(curve.x2, curve.y2)).getDistance()
                                drag(down.id) { ch ->
                                    val q = pos(ch.position)
                                    set(if (first) curve.with(x1 = q.x, y1 = q.y) else curve.with(x2 = q.x, y2 = q.y))
                                    ch.consume()
                                }
                            }
                        },
                ) {
                    val s = size.width
                    fun pt(x: Float, y: Float) = Offset(x * s, (1f - y) * s)
                    for (i in 1..3) {
                        drawLine(c.border, pt(i / 4f, 0f), pt(i / 4f, 1f)); drawLine(c.border, pt(0f, i / 4f), pt(1f, i / 4f))
                    }
                    drawLine(c.border, pt(0f, 0f), pt(1f, 1f), strokeWidth = 1f)
                    val path = Path().apply {
                        moveTo(pt(0f, 0f).x, pt(0f, 0f).y)
                        for (i in 1..64) { val x = i / 64f; val o = pt(x, curve.apply(x)); lineTo(o.x, o.y) }
                    }
                    drawLine(c.textMuted, pt(0f, 0f), pt(curve.x1, curve.y1)); drawLine(c.textMuted, pt(1f, 1f), pt(curve.x2, curve.y2))
                    drawPath(path, c.accent, style = Stroke(width = 5f))
                    drawCircle(c.focus, 14f, pt(curve.x1, curve.y1)); drawCircle(c.focus, 14f, pt(curve.x2, curve.y2))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton({ set(PressureCurve.SOFT) }, Modifier.weight(1f).heightIn(min = d.minTarget), contentPadding = PaddingValues(2.dp)) {
                        Text(stringResource(R.string.curve_soft), maxLines = 1)
                    }
                    OutlinedButton({ set(PressureCurve.LINEAR) }, Modifier.weight(1f).heightIn(min = d.minTarget), contentPadding = PaddingValues(2.dp)) {
                        Text(stringResource(R.string.curve_linear), maxLines = 1)
                    }
                    OutlinedButton({ set(PressureCurve.FIRM) }, Modifier.weight(1f).heightIn(min = d.minTarget), contentPadding = PaddingValues(2.dp)) {
                        Text(stringResource(R.string.curve_firm), maxLines = 1)
                    }
                }
                Text(stringResource(R.string.curve_test), color = c.textMuted)
                Canvas(
                    Modifier.fillMaxWidth().height(110.dp).background(c.surfaceRaised)
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                dots.clear()
                                fun add(pos: Offset, pr: Float) { dots += Triple(pos, pr, 0f) }
                                add(down.position, down.pressure)
                                drag(down.id) { ch -> add(ch.position, ch.pressure); ch.consume() }
                            }
                        },
                ) {
                    // each dot is as wide as the mapped pressure says, so the effect of the curve is visible
                    for ((o, raw, _) in dots) drawCircle(c.text, 2f + 16f * curve.apply(raw.coerceIn(0f, 1f)), o)
                }
                val last = dots.lastOrNull()?.let { it.second to curve.apply(it.second.coerceIn(0f, 1f)) }
                last?.let { Text(stringResource(R.string.curve_readout, (it.first * 100).toInt(), (it.second * 100).toInt()), color = c.textMuted) }
            }
        },
        confirmButton = { OutlinedButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
    )
}
