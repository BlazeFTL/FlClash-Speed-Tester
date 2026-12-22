package app.ftl.speedtest

import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.DpOffset
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val ACCENTS = listOf(0xFFF34845, 0xFF007AFF, 0xFFC930E0, 0xFFFF2D55, 0xFFFF8D28, 0xFFFFCC00, 0xFF34C759, 0xFF8E8E93).map { it.toInt() }

@Composable
fun ToolsScreen(open: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar("Tools")
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Header("Settings")
            Tile {
                NavRow("Theme", Ico.palette) { open("theme") }
                HorizontalDivider(Modifier.padding(start = 52.dp, end = 20.dp))
                NavRow("Scripts", Ico.script) { open("scripts") }
                HorizontalDivider(Modifier.padding(start = 52.dp, end = 20.dp))
                NavRow("Speed test", Ico.bolt) { open("test") }
                HorizontalDivider(Modifier.padding(start = 52.dp, end = 20.dp))
                NavRow("User agent", Ico.globe) { open("agent") }
            }
        }
    }
}

@Composable
private fun NavRow(label: String, icon: ImageVector, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).height(52.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(20.dp))
        Text(label, Modifier.weight(1f).padding(start = 12.dp))
        Icon(Ico.chevron, null, Modifier.size(20.dp))
    }
}

private fun DrawScope.mock(dark: Boolean, black: Boolean, floating: Boolean, accent: Color, dots: Boolean = true) {
    val w = size.width
    val h = size.height
    fun box(c: Color, x: Float, y: Float, bw: Float, bh: Float, r: Float = 0.06f) =
        drawRoundRect(c, Offset(w * x, h * y), Size(w * bw, h * bh), CornerRadius(w * r))
    val card = Color(if (!dark) 0xFFFBF8FA else if (black) 0xFF111113 else 0xFF2A2A30)
    box(Color(if (!dark) 0xFFE4E2E6 else if (black) 0xFF000000 else 0xFF121214), 0f, 0f, 1f, 1f, 0.1f)
    for (i in 0..2) {
        box(card, 0.08f, 0.07f + i * 0.24f, 0.84f, 0.2f)
        box(accent, 0.15f, 0.12f + i * 0.24f, if (i == 1) 0.6f else 0.3f, 0.06f)
    }
    if (floating) box(card, 0.14f, 0.82f, 0.72f, 0.13f, 0.1f) else box(card, 0f, 0.82f, 1f, 0.18f, 0f)
    if (dots) for (i in 0..2) box(if (i == 0) accent else Color.Gray, 0.27f + i * 0.2f, 0.86f, 0.07f, 0.05f)
}

@Composable
private fun Thumb(dark: Boolean, black: Boolean = false, floating: Boolean = true) {
    val accent = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(44.dp, 36.dp)) { mock(dark, black, floating, accent) }
}

@Composable
private fun Value(label: String, icon: ImageVector, value: Int, range: IntRange, set: (Int) -> Unit) {
    Header(label, icon = icon)
    Tile {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text("$value", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            Slider(value.toFloat(), { set(it.roundToInt()) }, valueRange = range.first.toFloat()..range.last.toFloat())
        }
    }
}

@Composable
private fun Swatch(color: Color, selected: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).border(2.dp, if (selected) color else Color.Transparent, CircleShape)
            .padding(4.dp).clip(CircleShape).background(color).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        (if (selected) Icons.Default.Check else icon)?.let { Icon(it, null, Modifier.size(18.dp), tint = Color.White) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeScreen(model: SpeedModel, back: () -> Unit) {
    val look = model.look
    var custom by remember { mutableStateOf(false) }
    var scale by remember(look.scale) { mutableFloatStateOf(if (look.scale > 0f) look.scale else 1f) }
    var speed by remember(look.speed) { mutableFloatStateOf(look.speed) }
    val dark = isDark(look)
    val accent = MaterialTheme.colorScheme.primary
    Page("Theme", back) {
        Tile {
            Canvas(Modifier.padding(16.dp).size(150.dp, 250.dp).align(Alignment.CenterHorizontally)) { mock(dark, look.black, look.floating, accent, false) }
        }
        Header("Theme mode", icon = Ico.sun)
        Choices(listOf("Auto", "Light", "Dark"), look.mode, { Thumb(it == 2 || it == 0 && dark) }) { model.updateLook(look.copy(mode = it)) }
        Header("Pure black mode", icon = Ico.screen)
        Choices(listOf("Standard", "Pure black"), if (look.black) 1 else 0, { Thumb(true, it == 1) }) { model.updateLook(look.copy(black = it == 1)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Header("Theme color", Modifier.weight(1f), Ico.palette)
            CircleButton(Icons.Default.Refresh, "Reset color") { model.updateLook(look.copy(color = BLUE)) }
        }
        Tile {
            FlowRow(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (Build.VERSION.SDK_INT >= 31) {
                    Swatch(systemAccent(isDark(look)), look.color == 0, Ico.dropper) { model.updateLook(look.copy(color = 0)) }
                }
                ACCENTS.forEach { Swatch(Color(it), look.color == it) { model.updateLook(look.copy(color = it)) } }
                if (look.color != 0 && look.color !in ACCENTS) Swatch(Color(look.color), true) {}
                CircleButton(Icons.Default.Add, "Custom color") { custom = true }
            }
        }
        Header("Bottom bar", icon = Ico.layers)
        Choices(listOf("Floating", "Docked"), if (look.floating) 0 else 1, { Thumb(dark, look.black, it == 0) }) { model.updateLook(look.copy(floating = it == 0)) }
        Header("Tab animation", icon = Ico.motion)
        Choices(listOf("Slide", "Fade"), if (look.slide) 0 else 1) { model.updateLook(look.copy(slide = it == 0)) }
        Header("Animation speed", icon = Ico.timer)
        Tile {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text(if (speed == 0f) "Off" else "${speed}x")
                Slider(speed, { speed = it }, valueRange = 0f..2f, steps = 7, onValueChangeFinished = { model.updateLook(look.copy(speed = speed)) })
            }
        }
        Header("Progress bar", icon = Ico.sync)
        Choices(BARS, look.bar) { model.updateLook(look.copy(bar = it)) }
        Tile { Bar(0.6f, look.bar, Modifier.padding(20.dp)) }
        Header("Text scaling", icon = Ico.textSize)
        Tile {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                Text("${(scale * 100).roundToInt()}%")
                Slider(scale, { scale = it }, valueRange = 0.8f..1.4f, steps = 11, onValueChangeFinished = { model.updateLook(look.copy(scale = scale)) })
            }
        }
    }
    if (custom) InputDialog("Custom color", "Hex, like 7B4DFF", { custom = false }) { text ->
        val hex = text.removePrefix("#")
        val rgb = hex.toIntOrNull(16)
        if (hex.length == 6 && rgb != null) model.updateLook(look.copy(color = rgb or (0xFF shl 24)))
        custom = false
    }
}

@Composable
private fun Links(value: TextFieldValue, change: (TextFieldValue) -> Unit) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val measurer = rememberTextMeasurer()
    val scheme = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyMedium.copy(color = scheme.onSurface)
    val number = style.copy(color = scheme.onSurfaceVariant.copy(alpha = 0.7f))
    BasicTextField(
        value, change,
        Modifier.fillMaxWidth().eraseKeys({ value }, change).padding(16.dp).drawBehind {
            val result = layout ?: return@drawBehind
            val text = result.layoutInput.text.text
            var offset = 0
            var line = 1
            while (true) {
                val label = measurer.measure("$line", number)
                drawText(label, topLeft = Offset(20.dp.toPx() - label.size.width, result.getLineTop(result.getLineForOffset(offset))))
                val end = text.indexOf('\n', offset)
                if (end < 0) break
                offset = end + 1
                line++
            }
        }.padding(start = 30.dp),
        textStyle = style,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Uri),
        onTextLayout = { layout = it },
        cursorBrush = SolidColor(scheme.primary),
        decorationBox = { inner ->
            if (value.text.isEmpty()) Text("One link per line", style = number)
            inner()
        }
    )
}

@Composable
fun TestScreen(model: SpeedModel, back: () -> Unit) {
    var urls by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(model.urls)) }
    var connections by rememberSaveable { mutableIntStateOf(model.connections) }
    var seconds by rememberSaveable { mutableIntStateOf(model.seconds) }
    var hide by rememberSaveable { mutableStateOf(model.hideTimeout) }
    val done = {
        model.save(urls.text, seconds, connections, hide)
        back()
    }
    BackHandler(onBack = done)
    LaunchedEffect(model.sortDue) {
        if (model.sortDue) {
            val sorted = model.sortLinks(urls.text)
            if (sorted != urls.text) urls = TextFieldValue(sorted)
        }
    }
    Page("Speed test", done, actions = {
        FilterChip(
            selected = model.autoSort,
            onClick = model::toggleAutoSort,
            label = { Text("Auto sort") },
            leadingIcon = if (model.autoSort) {
                { Icon(Icons.Default.Check, null, Modifier.size(18.dp)) }
            } else null
        )
    }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Header("Test file links", Modifier.weight(1f), Ico.link)
            CircleButton(Icons.Default.Refresh, "Reset links", urls.text != DEFAULT_URLS) { urls = TextFieldValue(DEFAULT_URLS) }
        }
        Text("One direct download link per line.", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Tile { Links(urls) { urls = it } }
        LinkCheck(model, urls.text) { urls = TextFieldValue(it) }
        Value("Connections", Ico.layers, connections, 1..32) { connections = it }
        Value("Seconds per proxy", Ico.timer, seconds, 3..60) { seconds = it }
        Spacer(Modifier.height(8.dp))
        Tile {
            Row(
                Modifier.fillMaxWidth().toggleable(value = hide, role = Role.Switch, onValueChange = { hide = it }).padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Hide timeout proxies", Modifier.weight(1f))
                Switch(checked = hide, onCheckedChange = null)
            }
        }
    }
}

@Composable
private fun LinkCheck(model: SpeedModel, text: String, change: (String) -> Unit) {
    val links = text.lines().map { it.trim() }.filter { it.startsWith("http") }.distinct()
    FilledTonalButton({ model.testLinks(links) }, Modifier.fillMaxWidth().height(48.dp), enabled = !model.checking && links.isNotEmpty()) {
        Text(if (model.checking) "Testing ${model.checks.size}/${model.checkTotal}" else "Test links")
    }
    val tested = links.mapNotNull { url -> model.checks[url]?.let { url to it } }
    val rows = links.map { it to model.checks[it] }.filter { model.checking || it.second != null }
    if (rows.isEmpty()) return
    Tile {
        if (model.checking) Bar(model.checks.size / model.checkTotal.coerceAtLeast(1).toFloat(), model.look.bar, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
        rows.forEachIndexed { i, (url, check) ->
            if (i > 0) Line()
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(url.substringAfter("://"), Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (check == null) CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                else Text(check.text, style = MaterialTheme.typography.labelMedium, color = if (check.ok) Color(0xFF2E9E5B) else MaterialTheme.colorScheme.error)
            }
        }
    }
    val bad = tested.filter { !it.second.ok }.map { it.first }.toSet()
    if (bad.isNotEmpty() && !model.checking) Button(
        { change(text.lines().filter { it.trim() !in bad }.joinToString("\n")) },
        Modifier.fillMaxWidth().height(48.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)
    ) { Text("Delete ${bad.size} unreachable") }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ScriptsScreen(model: SpeedModel, back: () -> Unit, edit: (Int) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    var link by rememberSaveable { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { model.fileScript(it) } }
    var held by remember { mutableIntStateOf(-1) }
    var at by remember { mutableStateOf(Offset.Zero) }
    var removing by remember { mutableIntStateOf(-1) }
    BackHandler(onBack = back)
    Page("Scripts", back, actions = {
        Box {
            CircleButton(Ico.addCircle, "Add script") { adding = true }
            Menu(adding, { adding = false }, DpOffset((-4).dp, (-52).dp)) {
                Item("Start from scratch", Ico.script) { adding = false; edit(model.scripts.size) }
                Item("Import from URL", Ico.link) { adding = false; link = true }
                Item("Import from file", Ico.file) { adding = false; picker.launch(arrayOf("*/*")) }
            }
        }
    }) {
        if (model.scripts.isEmpty()) Text("Tap + to add a script", Modifier.padding(16.dp))
        else Tile {
            model.scripts.forEachIndexed { i, script ->
                if (i > 0) Line()
                val muted = MaterialTheme.colorScheme.onSurfaceVariant
                Box {
                Row(Modifier.fillMaxWidth().pressAt { at = it }.combinedClickable(onLongClick = { held = i }) { edit(i) }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(script.name, style = MaterialTheme.typography.bodyLarge)
                        Text(if (script.url.isEmpty()) "Local" else "Remote", style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                    if (script.updated > 0) Text(ago(script.updated), Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodySmall, color = muted)
                    Switch(checked = script.on, onCheckedChange = { on ->
                        model.updateScripts(model.scripts.mapIndexed { j, s -> if (j == i) s.copy(on = on) else s })
                    })
                }
                HeldMenu(held == i, at, { held = -1 }) {
                        Item("Edit", Ico.edit) { held = -1; edit(i) }
                        Item("Delete", Ico.trash, danger = true) { held = -1; removing = i }
                }
                }
            }
        }
    }
    model.scripts.getOrNull(removing)?.let { s ->
        val target = removing
        ConfirmDelete(s.name, { removing = -1 }) { model.updateScripts(model.scripts.filterIndexed { i, _ -> i != target }) }
    }
    if (link) InputDialog("Import script", "URL", { link = false }) { link = false; model.linkScript(it) }
}
