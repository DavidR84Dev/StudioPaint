// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
class OpenProject(val id: String, val name: String, val mode: String, val createdAt: Long, val state: DrawingState?)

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
    val fmt = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()) }
    val syncing = account.status == AccountController.Status.Working
    val google = account.user?.provider == "google"
    val kids = mode == Mode.KIDS
    var gate by remember { mutableStateOf<(() -> Unit)?>(null) }
    // in Creative mode, risky actions ask an adult first
    fun guard(action: () -> Unit) { if (kids) gate = action else action() }
    // a finished sync may have added or replaced drawings
    LaunchedEffect(account.status) { if (account.status is AccountController.Status.Done) items = store.list() }

    Column(Modifier.fillMaxSize().background(c.bg).systemBarsPadding().padding(24.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.gallery_title), color = c.text, style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f))
            if (google && !kids) OutlinedButton(onClick = { account.sync() }, enabled = !syncing, modifier = Modifier.heightIn(min = d.minTarget)) {
                Text(stringResource(if (syncing) R.string.syncing else R.string.sync_short))
            }
            OutlinedButton(onClick = { guard { showSettings = true } }, modifier = Modifier.heightIn(min = d.minTarget)) {
                Text(stringResource(R.string.settings))
            }
            OutlinedButton(onClick = { guard { onSwitchMode() } }, modifier = Modifier.heightIn(min = d.minTarget)) {
                Text(stringResource(if (mode == Mode.KIDS) R.string.gallery_mode_creative else R.string.gallery_mode_studio))
            }
            Button(onClick = {
                val id = store.newId()
                val stamp = SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date())
                onOpen(OpenProject(id, ctx.getString(R.string.drawing_default_name, stamp), mode.name, System.currentTimeMillis(), null))
            }, modifier = Modifier.heightIn(min = d.minTarget)) { Text(stringResource(R.string.new_drawing)) }
        }
        syncStatusText(account.status)?.let {
            Spacer(Modifier.height(8.dp)); Text(it, color = c.textMuted)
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
                        .clickable(enabled = !syncing) {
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
                    OutlinedButton(onClick = { guard { toDelete = p } }, enabled = !syncing,
                        modifier = Modifier.heightIn(min = d.minTarget).fillMaxWidth()) { Text(stringResource(R.string.delete)) }
                }
            }
        }
    }

    toDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_body, p.name)) },
            confirmButton = {
                Button(onClick = { store.delete(p.id); account.db.addTombstone(p.id); items = store.list(); toDelete = null }) {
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
    if (showSettings) SettingsDialog(account, onLanguage) { showSettings = false }
    gate?.let { g -> AdultGate(onPass = { gate = null; g() }, onDismiss = { gate = null }) }
}
