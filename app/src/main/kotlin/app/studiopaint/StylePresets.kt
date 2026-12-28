// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import app.studiopaint.canvas.BrushKind

/** A ready-made brush setup: one tap sets brush, size, opacity and spacing. Names come from string resources by [id]. */
class StylePreset(val id: String, val brush: BrushKind, val size: Float, val opacity: Float, val spacing: Float)

object StylePresets {
    val all = listOf(
        StylePreset("sketch", BrushKind.PENCIL, 8f, 0.85f, 0f),
        StylePreset("fine", BrushKind.INK, 4f, 1f, 0f),
        StylePreset("inking", BrushKind.INK, 12f, 1f, 0f),
        StylePreset("comic", BrushKind.INK, 24f, 1f, 0f),
        StylePreset("soft", BrushKind.AIRBRUSH, 48f, 0.6f, 0f),
        StylePreset("wash", BrushKind.WATERCOLOR, 56f, 0.7f, 0f),
        StylePreset("highlight", BrushKind.MARKER, 26f, 0.45f, 0f),
    )
}

/** Colour sets for the swatches. Twelve colours each so the grid stays four across. */
class ColourSet(val id: String, val colours: List<Int>)

object Palettes {
    private fun s(id: String, vararg c: Long) = ColourSet(id, c.map { it.toInt() })
    val all = listOf(
        s("default", 0xFF000000, 0xFF616161, 0xFFFFFFFF, 0xFF795548, 0xFFD32F2F, 0xFFF57C00, 0xFFFBC02D, 0xFF388E3C, 0xFF00ACC1, 0xFF1976D2, 0xFF7B1FA2, 0xFFE91E63),
        s("pastel", 0xFFFFB3BA, 0xFFFFDFBA, 0xFFFFFFBA, 0xFFBAFFC9, 0xFFBAE1FF, 0xFFD5BAFF, 0xFFF8C8DC, 0xFFC7F0DB, 0xFFFDE2E4, 0xFFE2ECE9, 0xFFBEE1E6, 0xFFDFE7FD),
        s("earth", 0xFF3E2723, 0xFF5D4037, 0xFF8D6E63, 0xFFD7CCC8, 0xFF6B4F2A, 0xFFC9A66B, 0xFF8A9A5B, 0xFF4F6F52, 0xFF2F4F4F, 0xFFB5651D, 0xFFA0522D, 0xFFE6D5B8),
        s("neon", 0xFF39FF14, 0xFFFF073A, 0xFF04D9FF, 0xFFFFF700, 0xFFFF10F0, 0xFFFF6700, 0xFF9D00FF, 0xFF00FFC8, 0xFF0AFF99, 0xFFFF5F1F, 0xFF1F51FF, 0xFFFFFFFF),
        s("mono", 0xFF000000, 0xFF1A1A1A, 0xFF333333, 0xFF4D4D4D, 0xFF666666, 0xFF808080, 0xFF999999, 0xFFB3B3B3, 0xFFCCCCCC, 0xFFE0E0E0, 0xFFF0F0F0, 0xFFFFFFFF),
    )
}
