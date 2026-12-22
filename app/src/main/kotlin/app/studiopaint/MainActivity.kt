// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AColor
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.studiopaint.canvas.CanvasView
import app.studiopaint.ui.theme.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installCrashLogger()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val previousCrash = File(filesDir, CRASH_FILE).takeIf { it.exists() }?.readText()
        setContent {
            var crash by remember { mutableStateOf(previousCrash) }
            if (crash != null) {
                CrashReport(crash!!) { File(filesDir, CRASH_FILE).delete(); crash = null }
                return@setContent
            }
            var mode by remember { mutableStateOf<Mode?>(null) }       // S01 until chosen
            StudioPaintTheme(mode ?: Mode.STUDIO) {
                val m = mode
                if (m == null) ProfileSelector { mode = it }
                else DrawingScreen(m) { mode = null }
            }
        }
    }
}

private const val CRASH_FILE = "last-crash.txt"

private fun MainActivity.installCrashLogger() {
    val old = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { th, ex ->
        try {
            File(filesDir, CRASH_FILE).writeText(
                "StudioPaint " + BuildConfigInfo.version(this) + " / Android " + android.os.Build.VERSION.SDK_INT +
                " / " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + "\n" +
                "thread: " + th.name + "\n" + android.util.Log.getStackTraceString(ex))
        } catch (_: Throwable) {}
        old?.uncaughtException(th, ex)
    }
}

private object BuildConfigInfo {
    fun version(ctx: android.content.Context): String =
        try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?" } catch (_: Throwable) { "?" }
}

@Composable
fun CrashReport(text: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().background(Color(0xFF1B1D21)).systemBarsPadding().padding(16.dp)) {
        Text("The app closed unexpectedly last time. Copy this report and send it to the developer.",
            color = Color.White)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
                val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("crash", text))
                Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
            }) { Text("Copy report") }
            OutlinedButton(onClick = onDismiss) { Text("Continue") }
        }
        Spacer(Modifier.height(8.dp))
        Text(text, color = Color(0xFFECEEF2), fontSize = 11.sp,
            modifier = Modifier.weight(1f).verticalScroll(androidx.compose.foundation.rememberScrollState()))
    }
}

@Composable
fun ProfileSelector(onPick: (Mode) -> Unit) {
    val c = LocalSpColors.current
    Row(Modifier.fillMaxSize().background(c.bg).padding(32.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        ModeCard("Studio", "Panels, fine brush control and all tools.", Modifier.weight(1f)) { onPick(Mode.STUDIO) }
        ModeCard("Creative", "A big canvas and a few simple tools.", Modifier.weight(1f)) { onPick(Mode.KIDS) }
    }
}

@Composable
private fun ModeCard(title: String, text: String, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalSpColors.current
    Column(
        modifier.fillMaxHeight().background(c.surface, RoundedCornerShape(24.dp)).clickable(onClick = onClick).padding(32.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, color = c.text, style = androidx.compose.material3.MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(12.dp))
        Text(text, color = c.textMuted, style = androidx.compose.material3.MaterialTheme.typography.bodyLarge)
    }
}

private val palette = listOf(0xFF000000, 0xFFD32F2F, 0xFFF57C00, 0xFFFBC02D, 0xFF388E3C, 0xFF1976D2, 0xFF7B1FA2, 0xFF795548)

@Composable
fun DrawingScreen(mode: Mode, onExit: () -> Unit) {
    val c = LocalSpColors.current
    val d = LocalSpDims.current
    val ctx = LocalContext.current
    val kids = mode == Mode.KIDS
    var version by remember { mutableIntStateOf(0) }             // bumps after every stroke / undo
    var color by remember { mutableLongStateOf(palette[0]) }
    var size by remember { mutableFloatStateOf(if (kids) 28f else 14f) }
    var eraser by remember { mutableStateOf(false) }
    val view = remember { CanvasView(ctx) }
    view.onChanged = { version++ }
    view.brushColor = if (eraser) AColor.BLACK else color.toInt()
    view.brushSize = size
    view.stabilization = if (kids) 0.2f else 0.5f

    Row(Modifier.fillMaxSize().background(c.canvasSurround).systemBarsPadding()) {
        // tool column (S04 / S05)
        Column(
            Modifier.width(d.toolbarWidth).fillMaxHeight().background(c.surface).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            key(version) {
                val st = view.state
                ToolButton("Undo", st?.canUndo == true, d.minTarget) { st?.undo(); view.invalidate(); version++ }
                ToolButton("Redo", st?.canRedo == true, d.minTarget) { st?.redo(); view.invalidate(); version++ }
            }
            ToolButton(if (eraser) "Pen" else "Erase", true, d.minTarget) { eraser = !eraser }
            ToolButton("Size+", true, d.minTarget) { size = (size + 4f).coerceAtMost(80f) }
            ToolButton("Size-", true, d.minTarget) { size = (size - 4f).coerceAtLeast(2f) }
            ToolButton("Save", true, d.minTarget) { savePng(ctx, view) }
            ToolButton("Back", true, d.minTarget) { onExit() }
        }
        Box(Modifier.weight(1f).fillMaxHeight().padding(8.dp)) {
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize().semantics { contentDescription = "Drawing canvas" })
        }
        // colours
        Column(
            Modifier.width(if (kids) 96.dp else 64.dp).fillMaxHeight().background(c.surface).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            palette.take(if (kids) 6 else palette.size).forEach { col ->
                Box(
                    Modifier.size(d.minTarget).background(Color(col), CircleShape)
                        .clickable { color = col; eraser = false }
                        .semantics { contentDescription = "Colour ${palette.indexOf(col) + 1}" }
                )
            }
        }
    }
}

@Composable
private fun ToolButton(label: String, enabled: Boolean, minSize: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    OutlinedButton(onClick, enabled = enabled, modifier = Modifier.heightIn(min = minSize).fillMaxWidth(),
        contentPadding = PaddingValues(2.dp)) { Text(label, maxLines = 1) }
}

private fun savePng(ctx: android.content.Context, view: CanvasView) {
    val st = view.state ?: return
    val out = Bitmap.createBitmap(st.width, st.height, Bitmap.Config.ARGB_8888)
    AndroidCanvas(out).apply { drawColor(AColor.WHITE); drawBitmap(st.bitmap, 0f, 0f, null) }
    val dir = File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "exports").apply { mkdirs() }
    val f = File(dir, "drawing-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".png")
    f.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
    Toast.makeText(ctx, "Saved: " + f.name, Toast.LENGTH_SHORT).show()
}
