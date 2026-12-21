// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider

enum class Mode { STUDIO, KIDS }

@Composable
fun StudioPaintTheme(mode: Mode, content: @Composable () -> Unit) {
    val c = if (mode == Mode.KIDS) KidsColors else StudioColors
    val d = if (mode == Mode.KIDS) KidsDims else StudioDims
    val scheme = if (mode == Mode.KIDS) lightColorScheme(
        primary = c.accent, onPrimary = c.onAccent, background = c.bg, onBackground = c.text,
        surface = c.surface, onSurface = c.text, error = c.danger)
    else darkColorScheme(
        primary = c.accent, onPrimary = c.onAccent, background = c.bg, onBackground = c.text,
        surface = c.surface, onSurface = c.text, error = c.danger)
    CompositionLocalProvider(LocalSpColors provides c, LocalSpDims provides d) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
