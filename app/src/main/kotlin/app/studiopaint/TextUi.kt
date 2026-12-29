// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import app.studiopaint.canvas.BubbleKind
import app.studiopaint.canvas.BubbleRender
import app.studiopaint.canvas.FontKind
import app.studiopaint.canvas.TailDir
import app.studiopaint.canvas.TextSpec
import app.studiopaint.ui.Ic
import app.studiopaint.ui.SpIcon
import app.studiopaint.ui.ToolTile
import app.studiopaint.ui.theme.LocalSpColors
import app.studiopaint.ui.theme.LocalSpDims

/** Write text, pick a balloon and a font, see it live, then place it on the page as floating pixels you can move, scale and rotate. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TextDialog(textColour: Int, onPlace: (Bitmap, Boolean) -> Unit, onClose: () -> Unit) {
    val c = LocalSpColors.current
    val d = LocalSpDims.current
    var text by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf(BubbleKind.SPEECH) }
    var font by remember { mutableStateOf(FontKind.CASUAL) }
    var size by remember { mutableFloatStateOf(60f) }
    var widthEm by remember { mutableFloatStateOf(10f) }
    var vertical by remember { mutableStateOf(false) }
    var bold by remember { mutableStateOf(false) }
    var italic by remember { mutableStateOf(false) }
    var invert by remember { mutableStateOf(false) }
    var halo by remember { mutableStateOf(true) }
    var tail by remember { mutableStateOf(TailDir.BL) }
    var newLayer by remember { mutableStateOf(true) }
    val spec = TextSpec(text, kind, font, size, widthEm, vertical, bold, italic,
        textColor = if (invert) 0xFFFFFFFF.toInt() else (textColour or (0xFF shl 24)),
        fill = if (invert) 0xFF000000.toInt() else 0xFFFFFFFF.toInt(), line = if (invert) 0xFFFFFFFF.toInt() else 0xFF000000.toInt(), tail = tail, halo = halo)
    val bmp = remember(text, kind, font, size.toInt(), widthEm.toInt(), vertical, bold, italic, invert, halo, tail, textColour) { BubbleRender.render(spec) }
    val tileW = 70.dp
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.94f), color = c.bg, shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp)) {
            BoxWithConstraints(Modifier.fillMaxSize().padding(14.dp).imePadding()) {
                val wide = maxWidth > 640.dp
                val preview: @Composable (Modifier) -> Unit = { m ->
                    Box(m.background(Color.White, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).padding(8.dp), contentAlignment = Alignment.Center) {
                        Image(bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    }
                }
                val controls: @Composable ColumnScope.() -> Unit = {
                    Text(stringResource(R.string.sec_text), color = c.text, style = androidx.compose.material3.MaterialTheme.typography.titleLarge)
                    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.text_input_hint)) }, minLines = 2, maxLines = 4)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        BubbleKind.values().forEach { k -> ToolTile(bubbleLabel(k), kind == k, tileW, { kind = k }) { SpIcon(Ic.TEXT) } }
                    }
                    if (kind == BubbleKind.SPEECH || kind == BubbleKind.THOUGHT) FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        TailDir.values().forEach { t -> ToolTile(tailLabel(t), tail == t, tileW, { tail = t }) { SpIcon(Ic.MOVE) } }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        FontKind.values().forEach { f -> ToolTile(fontLabel(f), font == f, tileW, { font = f }) { SpIcon(Ic.TEXT) } }
                    }
                    Text(stringResource(R.string.text_size_fmt, size.toInt()), color = c.text)
                    Slider(size, { size = it }, valueRange = 20f..220f)
                    Text(stringResource(R.string.text_width_fmt, widthEm.toInt()), color = c.text)
                    Slider(widthEm, { widthEm = it }, valueRange = 2f..24f)
                    FlowRow(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(vertical, { vertical = it }); Text(stringResource(R.string.text_vertical), color = c.text); Spacer(Modifier.width(12.dp)) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(bold, { bold = it }); Text(stringResource(R.string.text_bold), color = c.text); Spacer(Modifier.width(12.dp)) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(italic, { italic = it }); Text(stringResource(R.string.text_italic), color = c.text); Spacer(Modifier.width(12.dp)) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(invert, { invert = it }); Text(stringResource(R.string.text_invert), color = c.text); Spacer(Modifier.width(12.dp)) }
                        if (kind == BubbleKind.TEXT) Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(halo, { halo = it }); Text(stringResource(R.string.text_halo), color = c.text); Spacer(Modifier.width(12.dp)) }
                        Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(newLayer, { newLayer = it }); Text(stringResource(R.string.text_new_layer), color = c.text) }
                    }
                    Text(stringResource(R.string.text_hint), color = c.textMuted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClose, Modifier.weight(1f).heightIn(min = d.minTarget)) { Text(stringResource(R.string.cancel)) }
                        Button({ onPlace(BubbleRender.render(spec), newLayer); onClose() }, Modifier.weight(1f).heightIn(min = d.minTarget)) { Text(stringResource(R.string.text_place)) }
                    }
                }
                if (wide) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    preview(Modifier.weight(1f).fillMaxHeight())
                    Column(Modifier.width(400.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), content = controls)
                } else Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    preview(Modifier.fillMaxWidth().height(200.dp))
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp), content = controls)
                }
            }
        }
    }
}

@Composable
private fun bubbleLabel(k: BubbleKind) = stringResource(when (k) {
    BubbleKind.TEXT -> R.string.bubble_text; BubbleKind.SPEECH -> R.string.bubble_speech; BubbleKind.THOUGHT -> R.string.bubble_thought
    BubbleKind.SHOUT -> R.string.bubble_shout; BubbleKind.CAPTION -> R.string.bubble_caption; BubbleKind.ROUNDBOX -> R.string.bubble_box
})

@Composable
private fun tailLabel(t: TailDir) = stringResource(when (t) {
    TailDir.NONE -> R.string.tail_none; TailDir.BL -> R.string.tail_bl; TailDir.BR -> R.string.tail_br; TailDir.TL -> R.string.tail_tl; TailDir.TR -> R.string.tail_tr
})

@Composable
private fun fontLabel(f: FontKind) = stringResource(when (f) {
    FontKind.SANS -> R.string.font_sans; FontKind.SERIF -> R.string.font_serif; FontKind.CONDENSED -> R.string.font_condensed
    FontKind.CASUAL -> R.string.font_casual; FontKind.CURSIVE -> R.string.font_cursive; FontKind.MONO -> R.string.font_mono
})
