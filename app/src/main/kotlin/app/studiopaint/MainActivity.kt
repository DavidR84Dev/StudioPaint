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
import app.studiopaint.canvas.ShapeKind
import app.studiopaint.canvas.SelectMode
import app.studiopaint.canvas.PatternKind
import app.studiopaint.canvas.PanelLayouts
import app.studiopaint.canvas.PageSizes
import app.studiopaint.canvas.Fills
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import app.studiopaint.ui.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DrawingScreen(mode: Mode, store: ProjectStore, project: OpenProject, onSwitchMode: () -> Unit, onExit: () -> Unit) {
    val c = LocalSpColors.current
    val d = LocalSpDims.current
    val ctx = LocalContext.current
    val kids = mode == Mode.KIDS
    var version by remember { mutableIntStateOf(0) }             // bumps after every stroke / undo
    var color by remember { mutableIntStateOf(Palettes.all[0].colours[0]) }
    var size by remember { mutableFloatStateOf(if (kids) 28f else 14f) }
    var opacity by remember { mutableFloatStateOf(1f) }
    var brush by remember { mutableStateOf(BrushKind.INK) }
    var eraser by remember { mutableStateOf(false) }
    var fill by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf(false) }
    var selMode by remember { mutableStateOf<SelectMode?>(null) }
    var gradient by remember { mutableStateOf(false) }
    var lineFx by remember { mutableIntStateOf(0) }
    var fxCount by remember { mutableFloatStateOf(90f) }
    var fxWidth by remember { mutableFloatStateOf(14f) }
    var panelLayout by remember { mutableStateOf(PanelLayouts.Layout.GRID4) }
    var panelGutter by remember { mutableFloatStateOf(40f) }
    var panelMargin by remember { mutableFloatStateOf(80f) }
    var panelBorder by remember { mutableFloatStateOf(6f) }
    var secManga by rememberSaveable { mutableStateOf(false) }
    var secText by rememberSaveable { mutableStateOf(false) }
    var showText by remember { mutableStateOf(false) }
    var showSolids by remember { mutableStateOf(false) }
    var penOn by remember { mutableStateOf(false) }
    var ellipseOn by remember { mutableStateOf(false) }
    var isoOn by remember { mutableStateOf(false) }
    var secPen by rememberSaveable { mutableStateOf(false) }
    var gradRadial by remember { mutableStateOf(false) }
    var color2 by remember { mutableIntStateOf(0xFFFFFFFF.toInt()) }
    var gradTransparent by remember { mutableStateOf(false) }
    var showPicker2 by remember { mutableStateOf(false) }
    var fillPattern by remember { mutableStateOf(false) }
    var patKind by remember { mutableStateOf(PatternKind.HALFTONE) }
    var patPeriod by remember { mutableFloatStateOf(10f) }
    var patDensity by remember { mutableFloatStateOf(0.3f) }
    var wandTol by remember { mutableFloatStateOf(32f) }
    var wandAll by remember { mutableStateOf(false) }
    var secFill by rememberSaveable { mutableStateOf(false) }
    var secSelect by rememberSaveable { mutableStateOf(true) }
    var shape by remember { mutableStateOf<ShapeKind?>(null) }
    var shapeFilled by remember { mutableStateOf(false) }
    var shapeKeep by remember { mutableStateOf(false) }
    var gridOn by remember { mutableStateOf(false) }
    var palIdx by remember { mutableIntStateOf(0) }
    var recent by remember { mutableStateOf(prefs0(ctx).getString("recent_colours", "")?.split(',')?.mapNotNull { it.toLongOrNull()?.toInt() } ?: emptyList()) }
    var showShareGate by remember { mutableStateOf(false) }
    var secTools by rememberSaveable { mutableStateOf(true) }
    var secShapes by rememberSaveable { mutableStateOf(true) }
    var secStyles by rememberSaveable { mutableStateOf(false) }
    var secStroke by rememberSaveable { mutableStateOf(true) }
    var secGuides by rememberSaveable { mutableStateOf(false) }
    var secColour by rememberSaveable { mutableStateOf(true) }
    var secLayers by rememberSaveable { mutableStateOf(true) }
    var sec3d by rememberSaveable { mutableStateOf(false) }
    var showPicker by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    val prefs = remember { ctx.getSharedPreferences("prefs", android.content.Context.MODE_PRIVATE) }
    var curve by remember { mutableStateOf(PressureCurve.parse(prefs.getString("pressure_curve", null))) }
    var showCurve by remember { mutableStateOf(false) }
    var showCalib by remember { mutableStateOf(false) }
    var showMannequin by remember { mutableStateOf(false) }
    var showRelief by remember { mutableStateOf(false) }
    // a colour counts as "used" once it has stayed selected for a moment (so dragging in the wheel does not flood the list)
    LaunchedEffect(color) {
        kotlinx.coroutines.delay(900)
        if (recent.firstOrNull() != color) {
            recent = ColourTheory.pushRecent(recent, color)
            prefs.edit().putString("recent_colours", recent.joinToString(",") { it.toLong().and(0xFFFFFFFFL).toString() }).apply()
        }
    }
    var showTop by remember { mutableStateOf(prefs.getBoolean("ui_top", true)) }
    var showPanel by remember { mutableStateOf(prefs.getBoolean("ui_panel", true)) }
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
    val view = remember { CanvasView(ctx).also { v -> v.pendingTemplate = project.template; (project.state ?: if (project.size != 0) (PageSizes.of(project.size)?.let { DrawingState(it.first, it.second) } ?: DrawingState(project.size, project.size)) else null)?.let { v.setDocument(it) } } }
    view.onChanged = { version++ }
    fun worthSaving(): Boolean { val st = view.state ?: return false; return project.state != null || st.canUndo || st.layers.size > 1 }
    fun snap(dirty: Boolean) = view.state?.also { if (!dirty) it.commitFloat() }?.takeIf { worthSaving() }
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
    val patternPaint = remember(patKind, patPeriod.toInt(), patDensity, color, opacity) { Fills.pattern(patKind, patPeriod.toInt(), patDensity, color, opacity) }
    view.fillPaint = if (fillPattern && !kids) patternPaint else null
    view.gradientMode = gradient && !pick && selMode == null && !kids
    view.lineFx = if (kids || pick || selMode != null || gradient) 0 else lineFx
    view.penMode = !kids && penOn && shape == null && !pick
    view.isoOn = isoOn
    view.fxCount = fxCount.toInt(); view.fxWidth = fxWidth
    view.gradientRadial = gradRadial; view.gradientEnd = color2; view.gradientEndTransparent = gradTransparent
    view.wandTolerance = wandTol.toInt(); view.wandAllLayers = wandAll
    view.selectMode = if (kids) null else selMode
    LaunchedEffect(selMode) {
        if (selMode == null) {
            val st = view.state
            if (st != null && (st.hasSelection || st.floating != null)) { st.clearSelection(); view.invalidate(); version++ }
        }
    }
    view.pickMode = pick
    view.onPicked = { col -> color = col; pick = false }
    view.fillMode = fill && !pick
    view.shapeKind = if (pick || fill) null else shape
    view.shapeFilled = shapeFilled
    view.shapeKeepRatio = shapeKeep
    view.showGrid = gridOn
    view.stabilization = if (kids) 0.2f else 0.5f
    view.pressureCurve = if (kids) PressureCurve.LINEAR else curve
    view.pressureMax = if (kids) 1f else pMax
    view.pressureMin = if (kids) 0f else pMin
    view.symKind = if (kids) SymKind.OFF else symKind
    view.symSegments = symSegs
    LaunchedEffect(gridOn) { view.invalidate() }

    Box(Modifier.fillMaxSize().background(c.canvasSurround).systemBarsPadding()) {
    Column(Modifier.fillMaxSize()) {
        // top bar: navigation and actions (scrolls sideways on narrow windows); can be hidden
        if (showTop) Row(
            Modifier.fillMaxWidth().background(c.surface)
                .horizontalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            TopButton(Ic.BACK, stringResource(R.string.back), true, d.minTarget) { snap(false)?.let { store.saveBlocking(it) }; store.release(project.id); onExit() }
            TopButton(Ic.EXPORT, stringResource(R.string.export_title), true, d.minTarget) { showExport = true }
            TopButton(Ic.MODE, stringResource(if (kids) R.string.gallery_mode_creative else R.string.gallery_mode_studio), true, d.minTarget) {
                if (kids) gateMode = true else onSwitchMode()
            }
            key(version) {
                val st = view.state
                TopButton(Ic.UNDO, stringResource(R.string.undo), st?.canUndo == true, d.minTarget) { st?.undo(); view.invalidate(); version++ }
                TopButton(Ic.REDO, stringResource(R.string.redo), st?.canRedo == true, d.minTarget) { st?.redo(); view.invalidate(); version++ }
            }
            TopButton(Ic.FIT, stringResource(R.string.fit), true, d.minTarget) { view.fitView() }
            TopButton(Ic.CLEAR, stringResource(R.string.clear), true, d.minTarget) { if (kids) gateClear = true else confirmClear = true }
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
        Box(Modifier.weight(1f).fillMaxHeight().padding(8.dp)) {
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize().clipToBounds().semantics { contentDescription = canvasDesc })
        }
        if (showPanel) Column(
            Modifier.width(if (kids) 208.dp else 252.dp).fillMaxHeight().background(c.surface)
                .verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val tileW = if (kids) 56.dp else 51.dp
            val idle = !eraser && !fill && !pick && shape == null && !gradient && selMode == null && lineFx == 0
            PanelSection(stringResource(R.string.sec_tools), Ic.TOOLS, secTools, { secTools = !secTools }) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    val kinds = if (kids) listOf(BrushKind.PENCIL, BrushKind.MARKER, BrushKind.AIRBRUSH) else BrushKind.values().toList()
                    kinds.forEach { k ->
                        ToolTile(brushLabel(k), idle && brush == k, tileW, { brush = k; eraser = false; fill = false; pick = false; shape = null; selMode = null; gradient = false; lineFx = 0 }) { SpIcon(brushIcon(k)) }
                    }
                    ToolTile(stringResource(R.string.eraser), eraser && !fill && !pick, tileW, { eraser = true; fill = false; pick = false; shape = null; selMode = null; gradient = false; lineFx = 0 }) { SpIcon(Ic.ERASER) }
                    ToolTile(stringResource(R.string.brush_fill), fill && !pick, tileW, { fill = true; eraser = false; pick = false; shape = null; selMode = null; gradient = false; lineFx = 0 }) { SpIcon(Ic.FILL) }
                    if (!kids) ToolTile(stringResource(R.string.tool_gradient), gradient && !pick, tileW, { gradient = true; lineFx = 0; fill = false; eraser = false; pick = false; shape = null; selMode = null }) { SpIcon(Ic.GRADIENT) }
                    ToolTile(stringResource(R.string.tool_pick), pick, tileW, { pick = true }) { SpIcon(Ic.PICKER) }
                }
            }
            if (!kids) PanelSection(stringResource(R.string.sec_select), Ic.SEL_RECT, secSelect, { secSelect = !secSelect }) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(SelectMode.RECT to Ic.SEL_RECT, SelectMode.ELLIPSE to Ic.SEL_ELLIPSE, SelectMode.LASSO to Ic.SEL_LASSO, SelectMode.WAND to Ic.WAND).forEach { (mo, ic) ->
                        ToolTile(stringResource(when (mo) { SelectMode.RECT -> R.string.sel_rect; SelectMode.ELLIPSE -> R.string.sel_ellipse; SelectMode.LASSO -> R.string.sel_lasso; SelectMode.WAND -> R.string.sel_wand }),
                            selMode == mo && !pick, tileW, { selMode = mo; shape = null; eraser = false; fill = false; pick = false; gradient = false; lineFx = 0 }) { SpIcon(ic) }
                    }
                }
                if (selMode == SelectMode.WAND) {
                    Text(stringResource(R.string.sel_wand_tol_fmt, wandTol.toInt()), color = c.text)
                    androidx.compose.material3.Slider(value = wandTol, onValueChange = { wandTol = it }, valueRange = 0f..120f)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(checked = wandAll, onCheckedChange = { wandAll = it })
                        Text(stringResource(R.string.sel_wand_all), color = c.text)
                    }
                }
                if (selMode != null) key(version) {
                    val st = view.state
                    val fl = st?.floating
                    fun after() { view.invalidate(); version++ }
                    if (st != null && fl != null) {
                        Text(stringResource(R.string.sel_hint_float), color = c.textMuted, fontSize = 12.sp)
                        IconTextButton(Ic.SYMMETRY, stringResource(R.string.sel_flip_h), d.minTarget) { fl.flipH = !fl.flipH; after() }
                        IconTextButton(Ic.FLIP_V, stringResource(R.string.sel_flip_v), d.minTarget) { fl.flipV = !fl.flipV; after() }
                        IconTextButton(Ic.CHECK, stringResource(R.string.sel_apply), d.minTarget) { st.commitFloat(); after() }
                        IconTextButton(Ic.CLOSE, stringResource(R.string.sel_cancel), d.minTarget) { st.cancelFloat(); after() }
                    } else if (st != null && st.hasSelection) {
                        IconTextButton(Ic.MOVE, stringResource(R.string.sel_move), d.minTarget) { st.lift(true); after() }
                        IconTextButton(Ic.COPY, stringResource(R.string.sel_copy), d.minTarget) { st.lift(false); after() }
                        IconTextButton(Ic.LAYERS, stringResource(R.string.sel_to_layer_copy), d.minTarget) { st.selectionToNewLayer(false); after() }
                        IconTextButton(Ic.LAYERS, stringResource(R.string.sel_to_layer_cut), d.minTarget) { st.selectionToNewLayer(true); after() }
                        IconTextButton(Ic.FILL, stringResource(R.string.sel_fill), d.minTarget) { st.fillSelection(color); after() }
                        IconTextButton(Ic.PATTERN, stringResource(R.string.sel_fill_pattern), d.minTarget) { st.fillSelectionWith(patternPaint); after() }
                        IconTextButton(Ic.CLEAR, stringResource(R.string.sel_delete), d.minTarget) { st.deleteSelection(); after() }
                        IconTextButton(Ic.CLOSE, stringResource(R.string.sel_deselect), d.minTarget) { st.clearSelection(); after() }
                    } else Text(stringResource(R.string.sel_hint), color = c.textMuted, fontSize = 12.sp)
                }
            }
            if (!kids) PanelSection(stringResource(R.string.sec_fill), Ic.PATTERN, secFill, { secFill = !secFill }) {
                Text(stringResource(R.string.fill_bucket_with), color = c.textMuted, fontSize = 12.sp)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    ToolTile(stringResource(R.string.fill_colour), !fillPattern, tileW, { fillPattern = false }) { SpIcon(Ic.FILL) }
                    ToolTile(stringResource(R.string.fill_pattern), fillPattern, tileW, { fillPattern = true }) { SpIcon(Ic.PATTERN) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    PatternKind.values().forEach { k ->
                        ToolTile(patternLabel(k), patKind == k, tileW, { patKind = k; fillPattern = true }) { SpIcon(Ic.PATTERN) }
                    }
                }
                Text(stringResource(R.string.pat_size_fmt, patPeriod.toInt()), color = c.text)
                androidx.compose.material3.Slider(value = patPeriod, onValueChange = { patPeriod = it }, valueRange = 4f..40f)
                if (patKind != PatternKind.CHECKER) {
                    Text(stringResource(R.string.pat_density_fmt, (patDensity * 100).toInt()), color = c.text)
                    androidx.compose.material3.Slider(value = patDensity, onValueChange = { patDensity = it }, valueRange = 0.08f..0.8f)
                }
                androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(56.dp).background(Color.White, RoundedCornerShape(8.dp)).clipToBounds()) {
                    drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, this.size.width, this.size.height, patternPaint) }
                }
                Text(stringResource(R.string.grad_title), color = c.text, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    ToolTile(stringResource(R.string.grad_linear), gradient && !gradRadial, tileW, { gradRadial = false; gradient = true; lineFx = 0; fill = false; eraser = false; pick = false; shape = null; selMode = null }) { SpIcon(Ic.GRADIENT) }
                    ToolTile(stringResource(R.string.grad_radial), gradient && gradRadial, tileW, { gradRadial = true; gradient = true; lineFx = 0; fill = false; eraser = false; pick = false; shape = null; selMode = null }) { SpIcon(Ic.CALIB) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(34.dp).background(Color(color), CircleShape).border(1.dp, c.border, CircleShape))
                    SpIcon(Ic.RIGHT, size = 18.dp, tint = c.textMuted)
                    Box(Modifier.size(34.dp).background(if (gradTransparent) Color.Transparent else Color(color2), CircleShape).border(2.dp, c.focus, CircleShape)
                        .clickable { showPicker2 = true }.semantics { contentDescription = ColourTheory.hex(color2) })
                    OutlinedButton(onClick = { val t = color; color = color2; color2 = t }, contentPadding = PaddingValues(horizontal = 8.dp), modifier = Modifier.heightIn(min = 36.dp)) { Text(stringResource(R.string.grad_swap), maxLines = 1) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = gradTransparent, onCheckedChange = { gradTransparent = it })
                    Text(stringResource(R.string.grad_transparent), color = c.text)
                }
                androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(24.dp).clipToBounds()) {
                    val c2 = if (gradTransparent) (color and 0x00FFFFFF) else color2
                    drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, this.size.width, this.size.height, Fills.gradient(false, 0f, 0f, this.size.width, 0f, color or (0xFF shl 24), c2 or (if (gradTransparent) 0 else (0xFF shl 24)), 1f)) }
                }
                Text(stringResource(R.string.grad_hint), color = c.textMuted, fontSize = 12.sp)
            }
            if (!kids) PanelSection(stringResource(R.string.sec_manga), Ic.PANELS, secManga, { secManga = !secManga }) {
                Text(stringResource(R.string.manga_panels), color = c.text, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    PanelLayouts.Layout.values().forEach { k ->
                        ToolTile(layoutLabel(k), panelLayout == k, tileW, { panelLayout = k }) { SpLayoutIcon(k) }
                    }
                }
                Text(stringResource(R.string.manga_margin_fmt, panelMargin.toInt()), color = c.text)
                androidx.compose.material3.Slider(value = panelMargin, onValueChange = { panelMargin = it }, valueRange = 0f..250f)
                Text(stringResource(R.string.manga_gutter_fmt, panelGutter.toInt()), color = c.text)
                androidx.compose.material3.Slider(value = panelGutter, onValueChange = { panelGutter = it }, valueRange = 8f..160f)
                Text(stringResource(R.string.manga_border_fmt, panelBorder.toInt()), color = c.text)
                androidx.compose.material3.Slider(value = panelBorder, onValueChange = { panelBorder = it }, valueRange = 1f..20f)
                IconTextButton(Ic.PANELS, stringResource(R.string.manga_create_panels), d.minTarget) {
                    view.state?.let { st ->
                        st.addPanelLayer(PanelLayouts.rects(panelLayout, st.width.toFloat(), st.height.toFloat(), panelMargin, panelGutter), panelBorder)
                        view.invalidate(); version++
                    }
                }
                Text(stringResource(R.string.manga_panels_hint), color = c.textMuted, fontSize = 12.sp)
                Text(stringResource(R.string.manga_tones), color = c.text, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(10, 20, 30, 50, 70).forEach { pct ->
                        ToolTile(stringResource(R.string.tone_fmt, pct), fillPattern && patKind == PatternKind.HALFTONE && Math.abs(patDensity - pct / 100f) < 0.005f && fill, tileW, {
                            patKind = PatternKind.HALFTONE; patPeriod = 5f; patDensity = pct / 100f; fillPattern = true
                            fill = true; eraser = false; pick = false; shape = null; selMode = null; gradient = false; lineFx = 0
                        }) { SpIcon(Ic.PATTERN) }
                    }
                }
                Text(stringResource(R.string.manga_effects), color = c.text, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    ToolTile(stringResource(R.string.fx_focus), lineFx == 1 && !pick, tileW, { lineFx = 1; gradient = false; fill = false; eraser = false; pick = false; shape = null; selMode = null }) { SpIcon(Ic.FOCUS) }
                    ToolTile(stringResource(R.string.fx_speed), lineFx == 2 && !pick, tileW, { lineFx = 2; gradient = false; fill = false; eraser = false; pick = false; shape = null; selMode = null }) { SpIcon(Ic.SPEED) }
                }
                Text(stringResource(R.string.fx_count_fmt, fxCount.toInt()), color = c.text)
                androidx.compose.material3.Slider(value = fxCount, onValueChange = { fxCount = it }, valueRange = 20f..240f)
                Text(stringResource(R.string.fx_width_fmt, fxWidth.toInt()), color = c.text)
                androidx.compose.material3.Slider(value = fxWidth, onValueChange = { fxWidth = it }, valueRange = 3f..40f)
                if (lineFx != 0) Text(stringResource(if (lineFx == 1) R.string.fx_hint_focus else R.string.fx_hint_speed), color = c.textMuted, fontSize = 12.sp)
            }
            if (!kids) PanelSection(stringResource(R.string.sec_text), Ic.BUBBLE, secText, { secText = !secText }) {
                IconTextButton(Ic.BUBBLE, stringResource(R.string.text_new), d.minTarget) { showText = true }
                Text(stringResource(R.string.text_section_hint), color = c.textMuted, fontSize = 12.sp)
            }
            if (!kids) PanelSection(stringResource(R.string.sec_pen), Ic.INK, secPen, { secPen = !secPen }) {
                ToolTile(stringResource(R.string.pen_tool), penOn, tileW, { penOn = !penOn; if (penOn) { selMode = null; gradient = false; lineFx = 0 } }) { SpIcon(Ic.INK) }
                if (penOn) {
                    Text(stringResource(R.string.pen_hint), color = c.textMuted, fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton({ view.penUndo(); version++ }, Modifier.heightIn(min = d.minTarget)) { Text(stringResource(R.string.pen_undo)) }
                        OutlinedButton({ view.penClose(); version++ }, Modifier.heightIn(min = d.minTarget)) { Text(stringResource(R.string.pen_close)) }
                        OutlinedButton({ view.penClear(); version++ }, Modifier.heightIn(min = d.minTarget)) { Text(stringResource(R.string.pen_clear)) }
                    }
                    IconTextButton(Ic.INK, stringResource(R.string.pen_stroke), d.minTarget) { if (view.penStroke()) { view.penClear(); version++ } }
                    IconTextButton(Ic.FILL, stringResource(R.string.pen_fill), d.minTarget) { if (view.penFill()) { view.penClear(); version++ } }
                }
                IconTextButton(Ic.CUBE, stringResource(R.string.solids_open), d.minTarget) { showSolids = true }
                Text(stringResource(R.string.solids_section_hint), color = c.textMuted, fontSize = 12.sp)
            }
            PanelSection(stringResource(R.string.sec_shapes), Ic.SHAPES, secShapes, { secShapes = !secShapes }) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    val shown = if (kids) listOf(ShapeKind.LINE, ShapeKind.RECT, ShapeKind.ELLIPSE, ShapeKind.TRIANGLE, ShapeKind.STAR, ShapeKind.HEART) else ShapeKind.values().toList()
                    shown.forEach { k ->
                        ToolTile(shapeLabel(k), shape == k && !pick && !fill && !eraser, tileW, { shape = k; eraser = false; fill = false; pick = false; selMode = null; gradient = false; lineFx = 0 }) { SpShapeIcon(k) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = shapeFilled, onCheckedChange = { shapeFilled = it })
                    Text(stringResource(R.string.shape_fill), color = c.text)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = shapeKeep, onCheckedChange = { shapeKeep = it })
                    Text(stringResource(R.string.shape_keep), color = c.text)
                }
                if (shape != null) Text(stringResource(R.string.shape_hint), color = c.textMuted, fontSize = 12.sp)
            }
            if (!kids) PanelSection(stringResource(R.string.sec_styles), Ic.STYLE, secStyles, { secStyles = !secStyles }) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    StylePresets.all.forEach { pr ->
                        ToolTile(presetLabel(pr.id), false, tileW, {
                            brush = pr.brush; size = pr.size; opacity = pr.opacity; spacing = pr.spacing
                            eraser = false; fill = false; pick = false; shape = null; selMode = null; gradient = false; lineFx = 0
                        }) { SpIcon(brushIcon(pr.brush)) }
                    }
                }
                Text(stringResource(R.string.sec_palettes), color = c.textMuted, fontSize = 12.sp)
                Palettes.all.forEachIndexed { i, set ->
                    val nm = paletteLabel(set.id)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 40.dp)
                            .background(c.surface, RoundedCornerShape(10.dp))
                            .border(if (i == palIdx) 2.dp else 1.dp, if (i == palIdx) c.focus else c.border, RoundedCornerShape(10.dp))
                            .clickable { palIdx = i }.semantics { contentDescription = nm }.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(nm, color = c.text, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        set.colours.filterIndexed { k, _ -> k % 2 == 0 }.forEach { col -> Box(Modifier.size(14.dp).background(Color(col), CircleShape)) }
                    }
                }
            }
            PanelSection(stringResource(R.string.sec_stroke), Ic.SLIDERS, secStroke, { secStroke = !secStroke }) {
                Text(stringResource(R.string.size_fmt, size.toInt()), color = c.text)
                androidx.compose.material3.Slider(value = size, onValueChange = { size = it }, valueRange = 2f..80f)
                if (!kids) {
                    Text(stringResource(R.string.opacity_fmt, (opacity * 100).toInt()), color = c.text)
                    androidx.compose.material3.Slider(value = opacity, onValueChange = { opacity = it }, valueRange = 0.1f..1f)
                    Text(stringResource(R.string.spacing_fmt, (spacing * 100).toInt()), color = c.text)
                    androidx.compose.material3.Slider(value = spacing, onValueChange = { spacing = it }, valueRange = 0f..2f)
                    IconTextButton(Ic.CURVE, stringResource(R.string.pressure_curve), d.minTarget) { showCurve = true }
                    IconTextButton(Ic.CALIB, stringResource(R.string.pen_calibration), d.minTarget) { showCalib = true }
                }
            }
            if (!kids) PanelSection(stringResource(R.string.guides), Ic.GUIDES, secGuides, { secGuides = !secGuides }) {
                IconTextButton(Ic.SYMMETRY, stringResource(R.string.sym_fmt, symLabel(symKind)), d.minTarget) { symKind = SymKind.values()[(symKind.ordinal + 1) % SymKind.values().size] }
                if (symKind == SymKind.RADIAL) {
                    Text(stringResource(R.string.sym_segments_fmt, symSegs), color = c.text)
                    androidx.compose.material3.Slider(value = symSegs.toFloat(), onValueChange = { symSegs = it.toInt() }, valueRange = 2f..16f, steps = 13)
                }
                IconTextButton(Ic.PERSPECTIVE, stringResource(R.string.persp_fmt, stringResource(when (perspMode) {
                    0 -> R.string.persp_off; 1 -> R.string.persp_one; 2 -> R.string.persp_two; else -> R.string.persp_three })), d.minTarget) {
                    perspMode = (perspMode + 1) % 4; view.setPerspective(perspMode)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = rulerOn, onCheckedChange = { rulerOn = it; view.setRuler(it) })
                    SpIcon(Ic.RULER, size = 18.dp, tint = c.textMuted); Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.ruler), color = c.text)
                }
                if (!kids) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(checked = ellipseOn, onCheckedChange = { ellipseOn = it; view.setEllipse(it) })
                        Text(stringResource(R.string.guide_ellipse), color = c.text)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(checked = isoOn, onCheckedChange = { isoOn = it })
                        Text(stringResource(R.string.guide_iso), color = c.text)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = gridOn, onCheckedChange = { gridOn = it })
                    SpIcon(Ic.GRID, size = 18.dp, tint = c.textMuted); Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.grid), color = c.text)
                }
            }
            PanelSection(stringResource(R.string.colour), Ic.PALETTE, secColour, { secColour = !secColour }) {
                val colours = if (kids) Palettes.all[0].colours.take(8) else Palettes.all[palIdx].colours
                colours.chunked(4).forEach { rowColors ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        rowColors.forEach { col ->
                            val swatchDesc = stringResource(R.string.colour_n, colours.indexOf(col) + 1)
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
                val before = recent.firstOrNull { it != color }
                if (recent.isNotEmpty()) {
                    Text(stringResource(R.string.colour_recent), color = c.textMuted, fontSize = 12.sp)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        recent.take(8).forEach { col ->
                            Box(Modifier.size(26.dp).background(Color(col), CircleShape)
                                .border(if (col == color) 2.dp else 1.dp, if (col == color) c.focus else c.border, CircleShape)
                                .clickable { color = col; eraser = false }.semantics { contentDescription = ColourTheory.hex(col) })
                        }
                    }
                }
                if (before != null) OutlinedButton(onClick = { color = before; eraser = false }, modifier = Modifier.heightIn(min = d.minTarget).fillMaxWidth(), contentPadding = PaddingValues(horizontal = 10.dp)) {
                    Box(Modifier.size(20.dp).background(Color(before), CircleShape).border(1.dp, c.border, CircleShape))
                    Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.colour_previous), maxLines = 1)
                }
                OutlinedButton(onClick = { showPicker = true }, modifier = Modifier.heightIn(min = d.minTarget).fillMaxWidth()) {
                    Box(Modifier.size(20.dp).background(Color(color), CircleShape).border(1.dp, c.border, CircleShape))
                    Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.more_colours), maxLines = 1)
                }
            }
            if (!kids) PanelSection(stringResource(R.string.layers), Ic.LAYERS, secLayers, { secLayers = !secLayers }) {
                key(version) { view.state?.let { LayersPanel(it, d.minTarget, view) { version++ } } }
            }
            PanelSection(stringResource(R.string.sec_3d), Ic.CUBE, sec3d, { sec3d = !sec3d }) {
                IconTextButton(Ic.PERSON, stringResource(R.string.mannequin), d.minTarget) { showMannequin = true }
                if (!kids) IconTextButton(Ic.MOUNTAIN, stringResource(R.string.relief), d.minTarget) { showRelief = true }
            }
        }
        }
    }
    // always-visible mini toggles, so a hidden bar or panel can be brought back
    Row(
        Modifier.align(Alignment.TopEnd)
            .padding(top = if (showTop) d.minTarget + 20.dp else 8.dp, end = if (showPanel) (if (kids) 216.dp else 260.dp) else 8.dp)
            .background(c.surface.copy(alpha = 0.88f), RoundedCornerShape(12.dp)).padding(2.dp),
    ) {
        val on = c.accent; val off = c.textMuted
        val topDesc = stringResource(if (showTop) R.string.hide_toolbar else R.string.show_toolbar)
        val panelDesc = stringResource(if (showPanel) R.string.hide_panel else R.string.show_panel)
        androidx.compose.material3.IconButton(
            onClick = { showTop = !showTop; prefs.edit().putBoolean("ui_top", showTop).apply() },
            modifier = Modifier.size(44.dp).semantics { contentDescription = topDesc },
        ) { SpIcon(Ic.TOPBAR, tint = if (showTop) on else off) }
        androidx.compose.material3.IconButton(
            onClick = { showPanel = !showPanel; prefs.edit().putBoolean("ui_panel", showPanel).apply() },
            modifier = Modifier.size(44.dp).semantics { contentDescription = panelDesc },
        ) { SpIcon(Ic.SIDEBAR, tint = if (showPanel) on else off) }
    }
    }

    if (showText) TextDialog(color, { bmp, newLayer ->
        view.state?.let { st ->
            val ctr = view.viewCentreDoc()
            st.floatBitmap(bmp, ctr[0], ctr[1], newLayer)
            selMode = SelectMode.RECT; shape = null; eraser = false; fill = false; pick = false; gradient = false; lineFx = 0
            view.invalidate(); version++
        }
    }) { showText = false }
    if (showSolids) SolidsDialog({ bmp ->
        view.state?.let { st ->
            val ctr = view.viewCentreDoc()
            st.floatBitmap(bmp, ctr[0], ctr[1], true)
            selMode = SelectMode.RECT; shape = null; eraser = false; fill = false; pick = false; gradient = false; lineFx = 0; penOn = false
            view.invalidate(); version++
        }
    }) { showSolids = false }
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
    if (showExport) ExportDialog({ jpg -> view.state?.let { saveToPictures(ctx, it.flatten(), jpg) } },
        { if (kids) showShareGate = true else view.state?.let { shareDrawing(ctx, it.flatten()) } }) { showExport = false }
    if (showShareGate) AdultGate(onPass = { showShareGate = false; view.state?.let { shareDrawing(ctx, it.flatten()) } }, onDismiss = { showShareGate = false })
    if (gateMode) AdultGate(onPass = { gateMode = false; onSwitchMode() }, onDismiss = { gateMode = false })
    if (showPicker2) ColourWheelDialog(color2, recent, { color2 = it }) { showPicker2 = false }
    if (showPicker) ColourWheelDialog(color, recent, { color = it; eraser = false }) { showPicker = false }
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
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton({ st.addLayer(); view.invalidate(); changed() }, Modifier.weight(1f).heightIn(min = minSize),
            contentPadding = PaddingValues(2.dp)) { SpIcon(Ic.ADD, size = 18.dp); Text(stringResource(R.string.layer_add), maxLines = 1) }
        OutlinedButton({ st.deleteActive(); view.invalidate(); changed() }, Modifier.weight(1f).heightIn(min = minSize),
            enabled = st.layers.size > 1, contentPadding = PaddingValues(2.dp)) { SpIcon(Ic.CLEAR, size = 18.dp); Text(stringResource(R.string.delete), maxLines = 1) }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedButton({ st.moveActive(true); view.invalidate(); changed() }, Modifier.weight(1f).heightIn(min = minSize),
            enabled = st.activeIndex < st.layers.size - 1, contentPadding = PaddingValues(2.dp)) { SpIcon(Ic.UP, size = 18.dp); Text(stringResource(R.string.layer_up), maxLines = 1) }
        OutlinedButton({ st.moveActive(false); view.invalidate(); changed() }, Modifier.weight(1f).heightIn(min = minSize),
            enabled = st.activeIndex > 0, contentPadding = PaddingValues(2.dp)) { SpIcon(Ic.DOWN, size = 18.dp); Text(stringResource(R.string.layer_down), maxLines = 1) }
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
    if (st.activeIndex > 0) Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Checkbox(checked = act.clip, onCheckedChange = { act.clip = it; act.changed.addAll(act.allKeys()); view.invalidate(); changed() })
        SpIcon(Ic.CLIP, size = 18.dp, tint = c.textMuted); Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.layer_clip), color = c.text)
    }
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
private fun TopButton(ic: Ic, label: String, enabled: Boolean, minSize: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    OutlinedButton(onClick, enabled = enabled, modifier = Modifier.heightIn(min = minSize), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
        SpIcon(ic, size = 20.dp); Spacer(Modifier.width(6.dp)); Text(label, maxLines = 1)
    }
}

@Composable
private fun ToolButton(label: String, enabled: Boolean, minSize: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    OutlinedButton(onClick, enabled = enabled, modifier = Modifier.heightIn(min = minSize).fillMaxWidth(),
        contentPadding = PaddingValues(2.dp)) { Text(label, maxLines = 1) }
}

@Composable
fun ExportDialog(onExport: (jpg: Boolean) -> Unit, onShare: () -> Unit, onClose: () -> Unit) {
    val d = LocalSpDims.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.export_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.export_where))
                Button(onClick = { onExport(false); onClose() }, modifier = Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.export_png)) }
                Button(onClick = { onExport(true); onClose() }, modifier = Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.export_jpg)) }
                OutlinedButton(onClick = { onShare(); onClose() }, modifier = Modifier.fillMaxWidth().heightIn(min = d.minTarget)) { Text(stringResource(R.string.share_image)) }
            }
        },
        confirmButton = { OutlinedButton(onClick = onClose) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun prefs0(ctx: android.content.Context) = ctx.getSharedPreferences("prefs", android.content.Context.MODE_PRIVATE)

/** Opens the system share sheet with the drawing as a PNG. The file lives in the app's cache and is shared through a FileProvider. */
fun shareDrawing(ctx: android.content.Context, out: Bitmap) {
    val dir = File(ctx.cacheDir, "share").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
    val f = File(dir, "StudioPaint-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".png")
    val ok = runCatching { f.outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) } }.isSuccess
    out.recycle()
    if (!ok) { Toast.makeText(ctx, ctx.getString(R.string.export_failed), Toast.LENGTH_LONG).show(); return }
    val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "image/png"; putExtra(android.content.Intent.EXTRA_STREAM, uri)
        addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
        clipData = android.content.ClipData.newRawUri("", uri)
    }
    ctx.startActivity(android.content.Intent.createChooser(send, ctx.getString(R.string.share_image)))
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
private fun brushIcon(k: BrushKind): Ic = when (k) {
    BrushKind.PENCIL -> Ic.PENCIL; BrushKind.INK -> Ic.INK; BrushKind.GPEN -> Ic.GPEN; BrushKind.MARKER -> Ic.MARKER
    BrushKind.AIRBRUSH -> Ic.AIRBRUSH; BrushKind.WATERCOLOR -> Ic.WATERCOLOR
}

@Composable
private fun shapeLabel(k: ShapeKind): String = stringResource(when (k) {
    ShapeKind.LINE -> R.string.shape_line; ShapeKind.ARROW -> R.string.shape_arrow; ShapeKind.RECT -> R.string.shape_rect
    ShapeKind.ROUNDRECT -> R.string.shape_round; ShapeKind.ELLIPSE -> R.string.shape_ellipse; ShapeKind.TRIANGLE -> R.string.shape_triangle
    ShapeKind.DIAMOND -> R.string.shape_diamond; ShapeKind.PENTAGON -> R.string.shape_pentagon; ShapeKind.HEXAGON -> R.string.shape_hexagon
    ShapeKind.STAR -> R.string.shape_star; ShapeKind.HEART -> R.string.shape_heart
})

@Composable
private fun layoutLabel(k: PanelLayouts.Layout): String = stringResource(when (k) {
    PanelLayouts.Layout.ONE -> R.string.layout_one; PanelLayouts.Layout.COLS2 -> R.string.layout_cols2; PanelLayouts.Layout.ROWS2 -> R.string.layout_rows2
    PanelLayouts.Layout.ROWS3 -> R.string.layout_rows3; PanelLayouts.Layout.GRID4 -> R.string.layout_grid4
    PanelLayouts.Layout.TOP1_BOTTOM2 -> R.string.layout_top1_bottom2; PanelLayouts.Layout.MANGA5 -> R.string.layout_manga5
})

@Composable
private fun patternLabel(k: PatternKind): String = stringResource(when (k) {
    PatternKind.DOTS -> R.string.pat_dots; PatternKind.HALFTONE -> R.string.pat_halftone; PatternKind.LINES -> R.string.pat_lines
    PatternKind.DIAGONAL -> R.string.pat_diagonal; PatternKind.CROSSHATCH -> R.string.pat_cross; PatternKind.CHECKER -> R.string.pat_checker
})

@Composable
private fun presetLabel(id: String): String = stringResource(when (id) {
    "sketch" -> R.string.style_sketch; "fine" -> R.string.style_fine; "inking" -> R.string.style_inking; "comic" -> R.string.style_comic
    "soft" -> R.string.style_soft; "wash" -> R.string.style_wash; else -> R.string.style_highlight
})

@Composable
private fun paletteLabel(id: String): String = stringResource(when (id) {
    "default" -> R.string.pal_default; "pastel" -> R.string.pal_pastel; "earth" -> R.string.pal_earth; "neon" -> R.string.pal_neon; else -> R.string.pal_mono
})

@Composable
private fun brushLabel(k: BrushKind): String = stringResource(when (k) {
    BrushKind.PENCIL -> R.string.brush_pencil
    BrushKind.INK -> R.string.brush_ink
    BrushKind.GPEN -> R.string.brush_gpen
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
