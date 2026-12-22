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
import androidx.compose.ui.unit.dp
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
fun GalleryScreen(mode: Mode, store: ProjectStore, onOpen: (OpenProject) -> Unit, onSwitchMode: () -> Unit) {
    val c = LocalSpColors.current
    val d = LocalSpDims.current
    var items by remember { mutableStateOf(store.list()) }
    var toDelete by remember { mutableStateOf<ProjectStore.Info?>(null) }
    var loadError by remember { mutableStateOf(false) }
    val fmt = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()) }

    Column(Modifier.fillMaxSize().background(c.bg).systemBarsPadding().padding(24.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("My drawings", color = c.text, style = androidx.compose.material3.MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f))
            OutlinedButton(onClick = onSwitchMode, modifier = Modifier.heightIn(min = d.minTarget)) {
                Text(if (mode == Mode.KIDS) "Mode: Creative" else "Mode: Studio")
            }
            Button(onClick = {
                val id = store.newId()
                onOpen(OpenProject(id, "Drawing " + SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date()),
                    mode.name, System.currentTimeMillis(), null))
            }, modifier = Modifier.heightIn(min = d.minTarget)) { Text("New drawing") }
        }
        Spacer(Modifier.height(16.dp))
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No drawings yet. Tap \"New drawing\" to start.", color = c.textMuted)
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
                    Text(fmt.format(Date(p.updatedAt)) + if (p.dirty) "  (recovered)" else "", color = c.textMuted,
                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { toDelete = p }, modifier = Modifier.heightIn(min = d.minTarget).fillMaxWidth()) { Text("Delete") }
                }
            }
        }
    }

    toDelete?.let { p ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete this drawing?") },
            text = { Text("\"" + p.name + "\" will be removed from this tablet. You can not undo it.") },
            confirmButton = { Button(onClick = { store.delete(p.id); items = store.list(); toDelete = null }) { Text("Delete") } },
            dismissButton = { OutlinedButton(onClick = { toDelete = null }) { Text("Cancel") } },
        )
    }
    if (loadError) AlertDialog(
        onDismissRequest = { loadError = false },
        title = { Text("Could not open it") },
        text = { Text("The file looks damaged. It was not deleted.") },
        confirmButton = { Button(onClick = { loadError = false }) { Text("OK") } },
    )
}
