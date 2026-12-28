// SPDX-License-Identifier: GPL-3.0-or-later
package app.studiopaint

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AColor
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.res.stringResource
import app.studiopaint.account.AccountController
import app.studiopaint.account.AccountDb
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.studiopaint.canvas.BrushKind
import app.studiopaint.canvas.CanvasView
import app.studiopaint.canvas.DrawingState
import app.studiopaint.canvas.LayerBlend
import app.studiopaint.input.PressureCurve
import app.studiopaint.input.SymKind
import app.studiopaint.project.ProjectStore
import app.studiopaint.ui.theme.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(LocaleHelper.wrap(newBase))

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
            val prefs = getSharedPreferences("prefs", MODE_PRIVATE)
            val store = remember { ProjectStore(applicationContext) }
            val account = remember { AccountController(this@MainActivity, AccountDb(applicationContext)) }
            val authLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
                account.onSignInResult(r.data)
            }
            account.launch = { intent -> authLauncher.launch(intent) }
            val setLanguage: (String?) -> Unit = { tag -> LocaleHelper.save(this@MainActivity, tag); recreate() }
            var mode by remember {
                mutableStateOf(prefs.getString("mode", null)?.let { runCatching { Mode.valueOf(it) }.getOrNull() })
            }
            var open by remember { mutableStateOf<OpenProject?>(null) }
            StudioPaintTheme(mode ?: Mode.STUDIO) {
                val m = mode
                val o = open
                when {
                    account.user == null -> WelcomeScreen(account, setLanguage)
                    m == null -> ProfileSelector { mode = it; prefs.edit().putString("mode", it.name).apply() }
                    o == null -> GalleryScreen(m, store, account, onOpen = { open = it },
                        onSwitchMode = { mode = null; prefs.edit().remove("mode").apply() }, onLanguage = setLanguage)
                    else -> DrawingScreen(m, store, o, onSwitchMode = {
                        val n = if (m == Mode.KIDS) Mode.STUDIO else Mode.KIDS
                        mode = n; prefs.edit().putString("mode", n.name).apply()
                    }) { open = null }
                }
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
        Text(stringResource(R.string.crash_text),
            color = Color.White)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = {
                val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("crash", text))
                Toast.makeText(ctx, ctx.getString(R.string.copied), Toast.LENGTH_SHORT).show()
            }) { Text(stringResource(R.string.copy_report)) }
            OutlinedButton(onClick = onDismiss) { Text(stringResource(R.string.continue_label)) }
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
        ModeCard(stringResource(R.string.mode_studio), stringResource(R.string.mode_studio_desc), Modifier.weight(1f)) { onPick(Mode.STUDIO) }
        ModeCard(stringResource(R.string.mode_creative), stringResource(R.string.mode_creative_desc), Modifier.weight(1f)) { onPick(Mode.KIDS) }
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

private val palette = listOf(
    0xFF000000, 0xFF616161, 0xFFFFFFFF, 0xFF795548,
    0xFFD32F2F, 0xFFF57C00, 0xFFFBC02D, 0xFF388E3C,
    0xFF00ACC1, 0xFF1976D2, 0xFF7B1FA2, 0xFFE91E63,
).map { it.toInt() }

@Composable
fun DrawingScreen(mode: Mode, store: ProjectStore, project: OpenProject, onSwitchMode: () -> Unit, onExit: () -> Unit) {
    val c = LocalSpColors.current
    val d = LocalSpDims.current
    val ctx = LocalContext.current
    val kids = mode == Mode.KIDS
    var version by remember { mutableIntStateOf(0) }             // bumps after every stroke / undo
    var color by remember { mutableIntStateOf(palette[0]) }
    var size by remember { mutableFloatStateOf(if (kids) 28f else 14f) }
    var opacity by remember { mutableFloatStateOf(1f) }
    var brush by remember { mutableStateOf(BrushKind.INK) }
    var eraser by remember { mutableStateOf(false) }
    var fill by remember { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    val prefs = remember { ctx.getSharedPreferences("prefs", android.content.Context.MODE_PRIVATE) }
    var curve by remember { mutableStateOf(PressureCurve.parse(prefs.getString("pressure_curve", null))) }
    var showCurve by remember { mutableStateOf(false) }
    var showCalib by remember { mutableStateOf(false) }
    var showMannequin by remember { mutableStateOf(false) }
    var showRelief by remember { mutableStateOf(false) }
    var pMax by remember { mutableFloatStateOf(prefs.getFloat("pressure_max", 1f)) }
    var pMin by remember { mutableFloatStateOf(prefs.getFloat("pressure_min", 0f)) }
    var symKind by remember { mutableStateOf(SymKind.OFF) }
    var symSegs by remember { mutableIntStateOf(6) }
    var rulerOn by remember { mutableStateOf(false) }
    var perspMode by remember { mutableIntStateOf(0) }
    var gateMode by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    var gateClear by remember { mutableStateOf(false) }
    var spacing by remember { mutableFloatStateOf(0f) }
    val view = remember { CanvasView(ctx).also { v -> v.pendingTemplate = project.template; (project.state ?: if (project.size > 0) DrawingState(project.size, project.size) else null)?.let { v.setDocument(it) } } }
    view.onChanged = { version++ }
    fun worthSaving(): Boolean { val st = view.state ?: return false; return project.state != null || st.canUndo || st.layers.size > 1 }
    fun snap(dirty: Boolean) = view.state?.takeIf { worthSaving() }
        ?.let { store.snapshot(project.id, project.name, project.mode, project.createdAt, it, dirty) }
    // autosave 2 s after the last change; saved clean when the app goes to the background
    LaunchedEffect(version) { if (version > 0) { kotlinx.coroutines.delay(2000); snap(true)?.let { store.saveAsync(it) } } }
    val lifecycleOwner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, ev ->
            if (ev == androidx.lifecycle.Lifecycle.Event.ON_STOP) snap(false)?.let { store.saveAsync(it) }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }
    val canvasDesc = stringResource(R.string.canvas_desc)
    view.brushColor = color
    view.brushSize = size
    view.brushAlpha = opacity
    view.brushSpacing = spacing
    view.brushKind = brush
    view.eraserMode = eraser
    view.fillMode = fill
    view.stabilization = if (kids) 0.2f else 0.5f
    view.pressureCurve = if (kids) PressureCurve.LINEAR else curve
    view.pressureMax = if (kids) 1f else pMax
    view.pressureMin = if (kids) 0f else pMin
    view.symKind = if (kids) SymKind.OFF else symKind
    view.symSegments = symSegs

    Column(Modifier.fillMaxSize().background(c.canvasSurround).systemBarsPadding()) {
        // top bar: navigation and actions, always visible (scrolls sideways on narrow windows)
        Row(
            Modifier.fillMaxWidth().background(c.surface)
                .horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            TopButton(stringResource(R.string.back), true, d.minTarget) { snap(false)?.let { store.saveBlocking(it) }; store.release(project.id); onExit() }
            TopButton(stringResource(R.string.export_title), true, d.minTarget) { showExport = true }
            TopButton(stringResource(if (kids) R.string.gallery_mode_creative else R.string.gallery_mode_studio), true, d.minTarget) {
                if (kids) gateMode = true else onSwitchMode()
            }
            key(version) {
                val st = view.state
                TopButton(stringResource(R.string.undo), st?.canUndo == true, d.minTarget) { st?.undo(); view.invalidate(); version++ }
                TopButton(stringResource(R.string.redo), st?.canRedo == true, d.minTarget) { st?.redo(); view.invalidate(); version++ }
            }
            TopButton(stringResource(R.string.fit), true, d.minTarget) { view.fitView() }
            TopButton(stringResource(R.string.clear), true, d.minTarget) { if (kids) gateClear = true else confirmClear = true }
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
        Box(Modifier.weight(1f).fillMaxHeight().padding(8.dp)) {
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize().clipToBounds().semantics { contentDescription = canvasDesc })
        }
        // brush and colour panel
        Column(
            Modifier.width(if (kids) 208.dp else 240.dp).fillMaxHeight().background(c.surface)
                .verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(stringResource(R.string.brush), color = c.text, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            val kinds = if (kids) listOf(BrushKind.PENCIL, BrushKind.MARKER, BrushKind.AIRBRUSH) else BrushKind.values().toList()
            kinds.forEach { k -> ChoiceButton(brushLabel(k), !eraser && !fill && brush == k, d.minTarget) { brush = k; eraser = false; fill = false } }
            ChoiceButton(stringResource(R.string.eraser), eraser && !fill, d.minTarget) { eraser = true; fill = false }
            ChoiceButton(stringResource(R.string.brush_fill), fill, d.minTarget) { fill = true; eraser = false }
            Text(stringResource(R.string.size_fmt, size.toInt()), color = c.text)
            androidx.compose.material3.Slider(value = size, onValueChange = { size = it }, valueRange = 2f..80f)
            if (!kids) {
                Text(stringResource(R.string.opacity_fmt, (opacity * 100).toInt()), color = c.text)
                androidx.compose.material3.Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.1f..1f)
                Text(stringResource(R.string.spacing_fmt, (spacing * 100).toInt()), color = c.text)
                androidx.compose.material3.Slider(value = spacing, onValueChange = { spacing = it }, valueRange = 0f..2f)
                OutlinedButton(onClick = { showCurve = true }, modifier = Modifier.heightIn(min = d.minTarget).fillMaxWidth()) {
                    Text(stringResource(R.string.pressure_curve), maxLines = 1)
                }
                OutlinedButton(onClick = { showCalib = true }, modifier = Modifier.heightIn(min = d.minTarget).fillMaxWidth()) {
                    Text(stringResource(R.string.pen_calibration), maxLines = 1)
                }
                Text(stringResource(R.string.guides), color = c.text, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                OutlinedButton(onClick = { symKind = SymKind.values()[(symKind.ordinal + 1) % SymKind.values().size] },
                    modifier = Modifier.heightIn(min = d.minTarget).fillMaxWidth(), contentPadding = PaddingValues(2.dp)) {
                    Text(stringResource(R.string.sym_fmt, symLabel(symKind)), maxLines = 1)
                }
                if (symKind == SymKind.RADIAL) {
                    Text(stringResource(R.string.sym_segments_fmt, symSegs), color = c.text)
                    androidx.compose.material3.Slider(value = symSegs.toFloat(), onValueChange = { symSegs = it.toInt() }, valueRange = 2f..16f, steps = 13)
                }
                OutlinedButton(onClick = { perspMode = (perspMode + 1) % 4; view.setPerspective(perspMode) },
                    modifier = Modifier.heightIn(min = d.minTarget).fillMaxWidth(), contentPadding = PaddingValues(2.dp)) {
                    Text(stringResource(R.string.persp_fmt, stringResource(when (perspMode) {
                        0 -> R.string.persp_off; 1 -> R.string.persp_one; 2 -> R.string.persp_two; else -> R.string.persp_three })), maxLines = 1)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = rulerOn, onCheckedChange = { rulerOn = it; view.setRuler(it) })
                    Text(stringResource(R.string.ruler), color = c.text)
                }
            }
            Text(stringResource(R.string.colour), color = c.text, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            palette.take(if (kids) 8 else palette.size).chunked(4).forEach { rowColors ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rowColors.forEach { col ->
                        val swatchDesc = stringResource(R.string.colour_n, palette.indexOf(col) + 1)
                        Box(
                            Modifier.size(if (kids) 40.dp else 44.dp).background(Color(col), CircleShape)
                                .then(if (col == color && !eraser) Modifier.border(3.dp, c.focus, CircleShape)
                                      else Modifier.border(1.dp, c.border, CircleShape))
                                .clickable { color = col; eraser = false }
                                .semantics { contentDescription = swatchDesc }
                        )
                    }
                }
            }
            OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.heightIn(min = d.minTarget).fillMaxWidth()) {
                Box(Modifier.size(20.dp).background(Color(color), CircleShape).border(1.dp, c.border, CircleShape))
                Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.more_colours))
            }
            OutlinedButton(onClick = { showMannequin = true }, modifier = Modifier.heightIn(min = d.minTarget).fillMaxWidth()) {
                Text(stringResource(R.string.mannequin), maxLines = 1)
            }
            if (!kids) OutlinedButton(onClick = { showRelief = true }, modifier = Modifier.heightIn(min = d.minTarget).fillMaxWidth()) {
                Text(stringResource(R.string.relief), maxLines = 1)
            }
            if (!kids) key(version) { view.state?.let { LayersPanel(it, d.minTarget, view) { version++ } } }
        }
        }
    }

    if (showMannequin) MannequinDialog(kids, { render ->
        view.state?.let { st ->
            val bmp = render(st.width, st.height)
            st.addImageLayer("Mannequin", bmp, 0.55f); view.invalidate(); version++
        }
    }) { showMannequin = false }
    if (showRelief) ReliefDialog({ render ->
        view.state?.let { st ->
            val bmp = render(st.width, st.height)
            st.addImageLayer("Relief", bmp, 0.55f); view.invalidate(); version++
        }
    }) { showRelief = false }
    if (showCalib) PenCalibrationDialog(pMin, pMax, { lo, hi -> pMin = lo; pMax = hi; prefs.edit().putFloat("pressure_min", lo).putFloat("pressure_max", hi).apply() }) { showCalib = false }
    if (showCurve) PressureCurveDialog(curve, { curve = it; prefs.edit().putString("pressure_curve", it.toString()).apply() }) { showCurve = false }
    if (showExport) ExportDialog({ jpg -> view.state?.let { saveToPictures(ctx, it.flatten(), jpg) } }) { showExport = false }
    if (gateMode) AdultGate(onPass = { gateMode = false; onSwitchMode() }, onDismiss = { gateMode = false })
    if (showPicker) ColorPickerDialog(color, { color = it; eraser = false }) { showPicker = false }
    if (gateClear) AdultGate(onPass = { gateClear = false; confirmClear = true }, onDismiss = { gateClear = false })
    if (confirmClear) androidx.compose.material3.AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text(stringResource(R.string.clear_title)) },
        text = { Text(stringResource(R.string.clear_body)) },
        confirmButton = { Button(onClick = { view.state?.clearAll(); view.invalidate(); version++; confirmClear = false }) { Text(stringResource(R.string.clear)) } },
        dismissButton = { OutlinedButton(onClick = { confirmClear = false }) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun LayersPanel(st: DrawingState, minSize: androidx.compose.ui.unit.Dp, view: CanvasView, changed: () -> Unit) {
    val c = LocalSpColors.current
    Text(stringResource(R.string.layers), color = c.text, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton({ st.addLayer(); view.invalidate(); changed() }, Modifier.weight(1f).heightIn(min = minSize),
            contentPadding = PaddingValues(2.dp)) { Text(stringResource(R.string.layer_add), maxLines = 1) }
        OutlinedButton({ st.deleteActive(); view.invalidate(); changed() }, Modifier.weight(1f).heightIn(min = minSize),
            enabled = st.layers.size > 1, contentPadding = PaddingValues(2.dp)) { Text(stringResource(R.string.delete), maxLines = 1) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton({ st.moveActive(true); view.invalidate(); changed() }, Modifier.weight(1f).heightIn(min = minSize),
            enabled = st.activeIndex < st.layers.size - 1, contentPadding = PaddingValues(2.dp)) { Text(stringResource(R.string.layer_up), maxLines = 1) }
        OutlinedButton({ st.moveActive(false); view.invalidate(); changed() }, Modifier.weight(1f).heightIn(min = minSize),
            enabled = st.activeIndex > 0, contentPadding = PaddingValues(2.dp)) { Text(stringResource(R.string.layer_down), maxLines = 1) }
    }
    for (i in st.layers.indices.reversed()) {
        val l = st.layers[i]
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Checkbox(checked = l.visible, onCheckedChange = { l.visible = it; view.invalidate(); changed() })
            ChoiceButton(layerLabel(l.name), i == st.activeIndex, minSize) { st.select(i); changed() }
        }
    }
    var op by remember(st.activeIndex, st.layers.size) { mutableFloatStateOf(st.active.opacity) }
    Text(stringResource(R.string.layer_opacity_fmt, (op * 100).toInt()), color = c.text)
    androidx.compose.material3.Slider(value = op, onValueChange = { op = it; st.active.opacity = it; view.invalidate() }, valueRange = 0f..1f)
    val act = st.active
    OutlinedButton({ act.blend = act.blend.next(); view.invalidate(); changed() }, Modifier.fillMaxWidth().heightIn(min = minSize),
        contentPadding = PaddingValues(2.dp)) { Text(stringResource(R.string.blend_fmt, blendLabel(act.blend)), maxLines = 1) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Checkbox(checked = act.alphaLock, onCheckedChange = { act.alphaLock = it; changed() })
        Text(stringResource(R.string.alpha_lock), color = c.text)
    }
}

@Composable
private fun symLabel(k: SymKind): String = stringResource(when (k) {
    SymKind.OFF -> R.string.sym_off
    SymKind.MIRROR_V -> R.string.sym_vertical
    SymKind.MIRROR_H -> R.string.sym_horizontal
    SymKind.QUAD -> R.string.sym_both
    SymKind.RADIAL -> R.string.sym_radial
})

@Composable
private fun blendLabel(b: LayerBlend): String = stringResource(when (b) {
    LayerBlend.NORMAL -> R.string.blend_normal
    LayerBlend.MULTIPLY -> R.string.blend_multiply
    LayerBlend.SCREEN -> R.string.blend_screen
    LayerBlend.OVERLAY -> R.string.blend_overlay
    LayerBlend.DARKEN -> R.string.blend_darken
    LayerBlend.LIGHTEN -> R.string.blend_lighten
    LayerBlend.ADD -> R.string.blend_add
})

@Composable
fun ColorPickerDialog(initial: Int, onPick: (Int) -> Unit, onClose: () -> Unit) {
    val hsv = remember { FloatArray(3).also { AColor.colorToHSV(initial, it) } }
    var h by remember { mutableFloatStateOf(hsv[0]) }
    var s by remember { mutableFloatStateOf(hsv[1]) }
    var v by remember { mutableFloatStateOf(hsv[2]) }
    val current = AColor.HSVToColor(floatArrayOf(h, s, v))
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.choose_colour)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().height(56.dp).background(Color(current), RoundedCornerShape(12.dp)))
                Text("#" + Integer.toHexString(current and 0xFFFFFF).padStart(6, '0').uppercase())
                Text(stringResource(R.string.hue)); androidx.compose.material3.Slider(value = h, onValueChange = { h = it; onPick(AColor.HSVToColor(floatArrayOf(h, s, v))) }, valueRange = 0f..360f)
                Text(stringResource(R.string.saturation)); androidx.compose.material3.Slider(value = s, onValueChange = { s = it; onPick(AColor.HSVToColor(floatArrayOf(h, s, v))) }, valueRange = 0f..1f)
                Text(stringResource(R.string.brightness)); androidx.compose.material3.Slider(value = v, onValueChange = { v = it; onPick(AColor.HSVToColor(floatArrayOf(h, s, v))) }, valueRange = 0f..1f)
            }
        },
        confirmButton = { Button(onClick = onClose) { Text(stringResource(R.string.done)) } },
    )
}

@Composable
private fun ChoiceButton(label: String, selected: Boolean, minSize: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    val m = Modifier.heightIn(min = minSize).fillMaxWidth()
    if (selected) Button(onClick, modifier = m) { Text(label, maxLines = 1) }
    else OutlinedButton(onClick, modifier = m) { Text(label, maxLines = 1) }
}

@Composable
private fun TopButton(label: String, enabled: Boolean, minSize: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    OutlinedButton(onClick, enabled = enabled, modifier = Modifier.heightIn(min = minSize)) { Text(label, maxLines = 1) }
}

@Composable
private fun ToolButton(label: String, enabled: Boolean, minSize: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    OutlinedButton(onClick, enabled = enabled, modifier = Modifier.heightIn(min = minSize).fillMaxWidth(),
        contentPadding = PaddingValues(2.dp)) { Text(label, maxLines = 1) }
}

@Composable
fun ExportDialog(onExport: (jpg: Boolean) -> Unit, onClose: () -> Unit) {
    val d = LocalSpDims.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.export_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.export_where))
                Button(onClick = { onExport(false); onClose() }, modifier = Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.export_png)) }
                Button(onClick = { onExport(true); onClose() }, modifier = Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.export_jpg)) }
            }
        },
        confirmButton = { OutlinedButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Saves into the shared Pictures/StudioPaint folder (visible in the Gallery / Photos app); no permission needed on Android 10+. */
fun saveToPictures(ctx: android.content.Context, out: Bitmap, jpg: Boolean) {
    val name = "StudioPaint-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + if (jpg) ".jpg" else ".png"
    val values = android.content.ContentValues().apply {
        put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name)
        put(android.provider.MediaStore.Images.Media.MIME_TYPE, if (jpg) "image/jpeg" else "image/png")
        put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/StudioPaint")
    }
    val uri = ctx.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
    val ok = uri != null && runCatching {
        ctx.contentResolver.openOutputStream(uri)!!.use {
            if (jpg) out.compress(Bitmap.CompressFormat.JPEG, 92, it) else out.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }.isSuccess
    if (!ok && uri != null) ctx.contentResolver.delete(uri, null, null)
    out.recycle()
    Toast.makeText(ctx, if (ok) ctx.getString(R.string.saved_fmt, "Pictures/StudioPaint/$name") else ctx.getString(R.string.export_failed), Toast.LENGTH_LONG).show()
}

@Composable
private fun brushLabel(k: BrushKind): String = stringResource(when (k) {
    BrushKind.PENCIL -> R.string.brush_pencil
    BrushKind.INK -> R.string.brush_ink
    BrushKind.MARKER -> R.string.brush_marker
    BrushKind.AIRBRUSH -> R.string.brush_airbrush
    BrushKind.WATERCOLOR -> R.string.brush_watercolor
})

/** Layers get an English "Layer N" name when created; show it in the user's language. Names are stored unchanged. */
@Composable
private fun layerLabel(name: String): String {
    val n = Regex("^Layer (\\d+)$").matchEntire(name)?.groupValues?.get(1)?.toIntOrNull()
    return if (n != null) stringResource(R.string.layer_default_name, n) else name
}
