// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.studiopaint.account.AccountController
import app.studiopaint.canvas.DrawingState
import app.studiopaint.project.ProjectStore
import app.studiopaint.ui.theme.LocalSpColors
import app.studiopaint.ui.theme.LocalSpDims
import app.studiopaint.ui.theme.Mode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** A project being edited. state == null means a brand new, empty drawing. */
class OpenProject(val id: String, val name: String, val mode: String, val createdAt: Long, val state: DrawingState?, val size: Int = 0, val template: String? = null)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun GalleryScreen(
    mode: Mode, store: ProjectStore, account: AccountController,
    onOpen: (OpenProject) -> Unit, onSwitchMode: () -> Unit, onLanguage: (String?) -> Unit,
) {
    val c = LocalSpColors.current
    val d = LocalSpDims.current
    val ctx = LocalContext.current
    var items by remember { mutableStateOf(store.list()) }
    var toDelete by remember { mutableStateOf<ProjectStore.Info?>(null) }
    var loadError by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var toExport by remember { mutableStateOf<ProjectStore.Info?>(null) }
    var toRename by remember { mutableStateOf<ProjectStore.Info?>(null) }
    var newName by remember { mutableStateOf("") }
    var pickSize by remember { mutableStateOf(false) }
    var pickTemplate by remember { mutableStateOf(false) }
    fun newDrawing(size: Int, template: String? = null) {
        val id = store.newId()
        val stamp = SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date())
        onOpen(OpenProject(id, ctx.getString(R.string.drawing_default_name, stamp), mode.name, System.currentTimeMillis(), null, size, template))
    }
    val fmt = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()) }
    val kids = mode == Mode.KIDS
    var gate by remember { mutableStateOf<(() -> Unit)?>(null) }
    // in Creative mode, risky actions ask an adult first
    fun guard(action: () -> Unit) { if (kids) gate = action else action() }

    Column(Modifier.fillMaxSize().background(c.bg).systemBarsPadding().padding(24.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.gallery_title), color = c.text, style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { guard { showSettings = true } }, modifier = Modifier.heightIn(min = d.minTarget)) {
                Text(stringResource(R.string.settings))
            }
            OutlinedButton(onClick = { guard { onSwitchMode() } }, modifier = Modifier.heightIn(min = d.minTarget)) {
                Text(stringResource(if (mode == Mode.KIDS) R.string.gallery_mode_creative else R.string.gallery_mode_studio))
            }
            Button(onClick = { if (kids) pickTemplate = true else pickSize = true
            }, modifier = Modifier.heightIn(min = d.minTarget)) { Text(stringResource(R.string.new_drawing)) }
        }
        Spacer(Modifier.height(16.dp))
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.gallery_empty), color = c.textMuted)
            }
        } else LazyVerticalGrid(
            columns = GridCells.Adaptive(200.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(items, key = { it.id }) { p ->
                Column(
                    Modifier.clip(RoundedCornerShape(16.dp)).background(c.surface)
                        .clickable {
                            val l = store.load(p.id)
                            if (l == null) loadError = true
                            else onOpen(OpenProject(p.id, l.name, l.mode, l.createdAt, l.state))
                        }.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.fillMaxWidth().height(130.dp).clip(RoundedCornerShape(8.dp)).background(c.canvasSurround),
                        contentAlignment = Alignment.Center) {
                        p.thumb?.let { Image(it.asImageBitmap(), p.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                    }
                    Text(p.name, color = c.text, maxLines = 1)
                    Text(fmt.format(Date(p.updatedAt)) + if (p.dirty) "  " + stringResource(R.string.recovered) else "", color = c.textMuted,
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { toExport = p }, modifier = Modifier.heightIn(min = d.minTarget).fillMaxWidth()) { Text(stringResource(R.string.export_title)) }
                    OutlinedButton(onClick = { newName = p.name; toRename = p }, modifier = Modifier.heightIn(min = d.minTarget).fillMaxWidth()) { Text(stringResource(R.string.rename)) }
                    OutlinedButton(onClick = { guard { toDelete = p } }, modifier = Modifier.heightIn(min = d.minTarget).fillMaxWidth()) { Text(stringResource(R.string.delete)) }
                }
            }
        }
    }

    toExport?.let { p ->
        ExportDialog({ jpg ->
            val l = store.load(p.id)
            if (l == null) loadError = true else saveToPictures(ctx, l.state.flatten(), jpg)
        }, {
            guard { val l = store.load(p.id); if (l == null) loadError = true else shareDrawing(ctx, l.state.flatten()) }
        }) { toExport = null }
    }
    toRename?.let { p ->
        AlertDialog(
            onDismissRequest = { toRename = null },
            title = { Text(stringResource(R.string.rename_title)) },
            text = {
                androidx.compose.material3.OutlinedTextField(value = newName, onValueChange = { newName = it.take(60) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                Button(enabled = newName.isNotBlank(), onClick = { store.rename(p.id, newName); items = store.list(); toRename = null }) {
                    Text(stringResource(R.string.ok))
                }
            },
            dismissButton = { OutlinedButton(onClick = { toRename = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    toDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_body, p.name)) },
            confirmButton = {
                Button(onClick = { store.delete(p.id); items = store.list(); toDelete = null }) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = { OutlinedButton(onClick = { toDelete = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (loadError) AlertDialog(
        onDismissRequest = { loadError = false },
        title = { Text(stringResource(R.string.open_error_title)) },
        text = { Text(stringResource(R.string.open_error_body)) },
        confirmButton = { Button(onClick = { loadError = false }) { Text(stringResource(R.string.ok)) } },
    )
    if (pickTemplate) AlertDialog(
        onDismissRequest = { pickTemplate = false },
        title = { Text(stringResource(R.string.tpl_title)) },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { pickTemplate = false; newDrawing(0) }, modifier = Modifier.fillMaxWidth().heightIn(min = d.minTarget)) {
                    Text(stringResource(R.string.tpl_blank))
                }
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    app.studiopaint.canvas.Templates.pages.forEach { pg ->
                        val thumb = remember(pg.id) { app.studiopaint.canvas.Templates.thumbnail(pg.id, 160) }
                        Column(
                            Modifier.clip(RoundedCornerShape(12.dp)).background(c.surface).clickable { pickTemplate = false; newDrawing(0, pg.id) }.padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Image(thumb.asImageBitmap(), stringResource(pg.nameRes), Modifier.size(110.dp))
                            Text(stringResource(pg.nameRes), color = c.text)
                        }
                    }
                }
            }
        },
        confirmButton = { OutlinedButton(onClick = { pickTemplate = false }) { Text(stringResource(R.string.cancel)) } },
    )
    if (pickSize) AlertDialog(
        onDismissRequest = { pickSize = false },
        title = { Text(stringResource(R.string.size_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to stringResource(R.string.size_screen), 2048 to "2048 × 2048", 4096 to "4096 × 4096", app.studiopaint.canvas.PageSizes.B5 to stringResource(R.string.size_b5), app.studiopaint.canvas.PageSizes.A4 to stringResource(R.string.size_a4), app.studiopaint.canvas.PageSizes.A5 to stringResource(R.string.size_a5)).forEach { (px, label) ->
                    OutlinedButton(onClick = { pickSize = false; newDrawing(px) }, modifier = Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(label) }
                }
            }
        },
        confirmButton = { OutlinedButton(onClick = { pickSize = false }) { Text(stringResource(R.string.cancel)) } },
    )
    if (showSettings) SettingsDialog(account, onLanguage) { showSettings = false }
    gate?.let { g -> AdultGate(onPass = { gate = null; g() }, onDismiss = { gate = null }) }
}
