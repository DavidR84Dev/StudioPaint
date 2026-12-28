// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.studiopaint.ui.theme.LocalSpColors

/** A collapsible group in the side panel: icon + title + chevron. The content only exists while it is open. */
@Composable
fun PanelSection(title: String, icon: Ic, expanded: Boolean, onToggle: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalSpColors.current
    Column(Modifier.fillMaxWidth().background(c.surfaceRaised, RoundedCornerShape(12.dp))) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(role = Role.Button, onClick = onToggle).padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompositionLocalProvider(LocalContentColor provides c.accent) { SpIcon(icon, size = 20.dp) }
            Spacer(Modifier.width(8.dp))
            Text(title, color = c.text, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            CompositionLocalProvider(LocalContentColor provides c.textMuted) { SpIcon(if (expanded) Ic.UP else Ic.DOWN, size = 20.dp) }
        }
        if (expanded) Column(Modifier.fillMaxWidth().padding(start = 10.dp, end = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/** A square tool button: icon above a short label. Selected tools use the accent colour. */
@Composable
fun ToolTile(label: String, selected: Boolean, width: Dp, onClick: () -> Unit, icon: @Composable () -> Unit) {
    val c = LocalSpColors.current
    val fg = if (selected) c.onAccent else c.text
    Column(
        Modifier.width(width).heightIn(min = 52.dp)
            .background(if (selected) c.accent else c.surface, RoundedCornerShape(10.dp))
            .border(1.dp, if (selected) c.accent else c.border, RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(horizontal = 2.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CompositionLocalProvider(LocalContentColor provides fg) { icon() }
        Text(label, color = fg, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, lineHeight = 12.sp)
    }
}

/** A full-width outlined button with a leading icon. */
@Composable
fun IconTextButton(ic: Ic, label: String, minSize: Dp, enabled: Boolean = true, modifier: Modifier = Modifier.fillMaxWidth(), onClick: () -> Unit) {
    OutlinedButton(onClick, enabled = enabled, modifier = modifier.heightIn(min = minSize), contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
        SpIcon(ic, size = 18.dp)
        Spacer(Modifier.width(6.dp))
        Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
    }
}
