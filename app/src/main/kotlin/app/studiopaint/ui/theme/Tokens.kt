// SPDX-License-Identifier: GPL-3.0-or-later
// Design tokens (colours and sizes). Components use these; do not hard-code values elsewhere.
package app.studiopaint.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight

@Immutable
data class SpColors(
    val bg: Color, val surface: Color, val surfaceRaised: Color, val border: Color,
    val borderInput: Color, val text: Color, val textMuted: Color, val accent: Color,
    val onAccent: Color, val danger: Color, val success: Color, val focus: Color,
    val canvasSurround: Color, val canvasPaper: Color,
)

val StudioColors = SpColors(
    bg = Color(0xFF1B1D21), surface = Color(0xFF26292F), surfaceRaised = Color(0xFF31353C),
    border = Color(0xFF3D424B), borderInput = Color(0xFF8B93A1), text = Color(0xFFECEEF2),
    textMuted = Color(0xFFAAB1BD), accent = Color(0xFF6EA0FF), onAccent = Color(0xFF0B1220),
    danger = Color(0xFFFF8A80), success = Color(0xFF6FD49B), focus = Color(0xFFFFD166),
    canvasSurround = Color(0xFF101215), canvasPaper = Color(0xFFFFFFFF),
)

val KidsColors = SpColors(
    bg = Color(0xFFFFFAF0), surface = Color(0xFFFFFFFF), surfaceRaised = Color(0xFFFFF1D6),
    border = Color(0xFFE6D8BD), borderInput = Color(0xFF7A6A4F), text = Color(0xFF2B2433),
    textMuted = Color(0xFF5C5266), accent = Color(0xFF6A3FD1), onAccent = Color(0xFFFFFFFF),
    danger = Color(0xFFB3261E), success = Color(0xFF1B6B3A), focus = Color(0xFF0B57D0),
    canvasSurround = Color(0xFFF3E9D2), canvasPaper = Color(0xFFFFFFFF),
)

@Immutable
data class SpDims(val minTarget: androidx.compose.ui.unit.Dp, val toolbarWidth: androidx.compose.ui.unit.Dp,
                  val panelWidth: androidx.compose.ui.unit.Dp, val topBar: androidx.compose.ui.unit.Dp,
                  val radiusSm: androidx.compose.ui.unit.Dp, val radiusMd: androidx.compose.ui.unit.Dp,
                  val radiusLg: androidx.compose.ui.unit.Dp)

val StudioDims = SpDims(48.dp, 64.dp, 320.dp, 48.dp, 6.dp, 10.dp, 16.dp)
val KidsDims = SpDims(64.dp, 96.dp, 0.dp, 72.dp, 12.dp, 20.dp, 28.dp)

object Space { val s0 = 0.dp; val s1 = 4.dp; val s2 = 8.dp; val s3 = 12.dp; val s4 = 16.dp
               val s5 = 24.dp; val s6 = 32.dp; val s7 = 48.dp; val s8 = 64.dp }

fun studioType(font: androidx.compose.ui.text.font.FontFamily) = mapOf(
    "xs" to TextStyle(fontFamily = font, fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp),
    "sm" to TextStyle(fontFamily = font, fontSize = 14.sp, fontWeight = FontWeight.Normal, lineHeight = 20.sp),
    "base" to TextStyle(fontFamily = font, fontSize = 16.sp, fontWeight = FontWeight.Normal, lineHeight = 24.sp),
    "lg" to TextStyle(fontFamily = font, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, lineHeight = 28.sp),
    "xl" to TextStyle(fontFamily = font, fontSize = 28.sp, fontWeight = FontWeight.Bold, lineHeight = 34.sp),
)

val LocalSpColors = compositionLocalOf { StudioColors }
val LocalSpDims = compositionLocalOf { StudioDims }
