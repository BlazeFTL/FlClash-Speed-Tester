package app.ftl.speedtest

import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.text.TextRange
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawBehind
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlinx.coroutines.launch

private val TOKENS = Regex(
    listOf(
        """(//[^\n]*|/\*[\s\S]*?\*/)""",
        """("(?:\\.|[^"\\\n])*"|'(?:\\.|[^'\\\n])*'|`(?:\\.|[^`\\])*`|(?<=[=(,:]\s{0,4})/(?![/*])(?:\\.|[^/\\\n])+/[a-z]*)""",
        """\b(function|var|let|const|return|if|else|for|while|new|typeof|in|of|switch|case|break|continue|try|catch|throw|class|this)\b""",
        """\b(null|undefined|true|false)\b""",
        """\b(\d+(?:\.\d+)?)\b""",
        """\b(Date|parseInt|parseFloat|String|Number|Object|Array|Math|JSON|RegExp)\b""",
        """\b([A-Za-z_$][\w$]*)(?=\s*\()""",
        """(?<=\.)([A-Za-z_$][\w$]*)""",
        """\b([A-Za-z_$][\w$]*)(?=\s*:)"""
    ).joinToString("|")
)

private val LIGHT = listOf(0xFF9A9BA0, 0xFF50A14F, 0xFFA626A4, 0xFF0184BC, 0xFF986801, 0xFFC18401, 0xFF4078F2, 0xFFE45649, 0xFFE45649).map { Color(it) }
private val DARK = listOf(0xFF7F848E, 0xFF98C379, 0xFFC678DD, 0xFF56B6C2, 0xFFD19A66, 0xFFE5C07B, 0xFF61AFEF, 0xFFE06C75, 0xFFE06C75).map { Color(it) }

private fun highlight(text: String, colors: List<Color>, found: List<IntRange>, hit: Int) = buildAnnotatedString {
    append(text)
    TOKENS.findAll(text).forEach { match ->
        val group = (1..colors.size).first { match.groups[it] != null }
        addStyle(SpanStyle(color = colors[group - 1]), match.range.first, match.range.last + 1)
    }
    found.forEach {
        addStyle(SpanStyle(background = if (it.first == hit) Color(0x99FFB300) else Color(0x44FFB300)), it.first, it.last + 1)
    }
}

@Composable
fun EditorScreen(model: SpeedModel, index: Int, close: () -> Unit) {
    val script = model.scripts.getOrNull(index)
    var name by rememberSaveable { mutableStateOf(script?.name.orEmpty()) }
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(script?.code.orEmpty())) }
    val undo = remember { mutableStateListOf<TextFieldValue>() }
    val redo = remember { mutableStateListOf<TextFieldValue>() }
    var stamp by remember { mutableLongStateOf(0L) }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var menu by remember { mutableStateOf(false) }
    var sizes by remember { mutableStateOf(false) }
    var naming by remember { mutableIntStateOf(0) }
    var deleting by remember { mutableStateOf(false) }
    var font by rememberSaveable { mutableIntStateOf(14) }
    var wrap by rememberSaveable { mutableStateOf(false) }
    var searching by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var hit by remember { mutableIntStateOf(-1) }
    val vertical = rememberScrollState()
    val horizontal = rememberScrollState()
    val scope = rememberCoroutineScope()

    fun save() {
        if (value.text.isNotBlank()) {
            val item = Script(name.ifBlank { "Script ${index + 1}" }, value.text, script?.on ?: true, script?.url.orEmpty(), System.currentTimeMillis())
            model.updateScripts(if (script == null) model.scripts + item else model.scripts.mapIndexed { i, s -> if (i == index) item else s })
        }
        close()
    }

    fun edit(new: TextFieldValue) {
        if (new.text != value.text) {
            val now = System.currentTimeMillis()
            if (undo.isEmpty() || now - stamp > 700 || abs(new.text.length - value.text.length) > 1) {
                undo.add(value)
                if (undo.size > 200) undo.removeAt(0)
            }
            stamp = now
            redo.clear()
            hit = -1
        }
        value = new
    }

    fun step(from: SnapshotStateList<TextFieldValue>, to: SnapshotStateList<TextFieldValue>) {
        to.add(value)
        value = from.removeAt(from.lastIndex)
        stamp = 0L
    }

    var case by rememberSaveable { mutableStateOf(false) }
    var regex by rememberSaveable { mutableStateOf(false) }
    var replacing by rememberSaveable { mutableStateOf(false) }
    var replacement by rememberSaveable { mutableStateOf("") }
    val pattern = if (query.isEmpty()) null else runCatching {
        Regex(if (regex) query else Regex.escape(query), if (case) emptySet() else setOf(RegexOption.IGNORE_CASE))
    }.getOrNull()
    val found = pattern?.findAll(value.text)?.map { it.range }?.filter { !it.isEmpty() }?.toList().orEmpty()

    fun replace(all: Boolean) {
        val p = pattern ?: return
        val with = if (regex) replacement else Regex.escapeReplacement(replacement)
        val match = p.find(value.text, hit.coerceAtLeast(0))
        if (!all && (hit < 0 || match == null)) return
        val text = runCatching {
            if (all) p.replace(value.text, with)
            else value.text.substring(0, hit) + p.replaceFirst(value.text.substring(hit), with)
        }.getOrNull() ?: return
        stamp = 0L
        edit(TextFieldValue(text, TextRange(if (all) 0 else hit.coerceAtMost(text.length))))
    }

    fun next(back: Boolean = false) {
        val result = layout ?: return
        val match = if (back) found.lastOrNull { hit < 0 || it.first < hit } ?: found.lastOrNull()
        else found.firstOrNull { it.first > hit } ?: found.firstOrNull()
        val at = match?.first ?: return
        hit = at
        val offset = at.coerceAtMost(result.layoutInput.text.length)
        scope.launch { vertical.animateScrollTo(result.getLineTop(result.getLineForOffset(offset)).toInt()) }
        scope.launch { horizontal.animateScrollTo(result.getHorizontalPosition(offset, true).toInt()) }
    }

    BackHandler { save() }

    val colors = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) DARK else LIGHT
    val style = TextStyle(fontFamily = FontFamily.Monospace, fontSize = font.sp, lineHeight = (font * 1.5f).sp, color = MaterialTheme.colorScheme.onSurface)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val transform = remember(colors, found, hit) {
        VisualTransformation { TransformedText(highlight(it.text, colors, found.filter { r -> r.last < it.text.length }, hit), OffsetMapping.Identity) }
    }
    val measurer = rememberTextMeasurer()

    Column(Modifier.fillMaxSize()) {
        TopBar(name.ifBlank { "New script" }, back = { save() }, onTitle = { naming = 1 }) {
            Pill {
                IconButton({ searching = !searching; query = "" }) { Icon(Icons.Default.Search, "Search") }
                IconButton({ if (name.isBlank() && value.text.isNotBlank()) { naming = 2 } else { save() } }) { Icon(Icons.Default.Check, "Save") }
            }
            Box {
                CircleButton(Icons.Default.MoreVert, "More") { menu = true }
                Menu(menu, { menu = false; sizes = false }) {
                    if (sizes) {
                        listOf(12, 14, 16, 18).forEach { option ->
                            DropdownMenuItem(
                                { Text("$option") }, { font = option; menu = false; sizes = false },
                                trailingIcon = { if (option == font) Icon(Icons.Default.Check, null) }
                            )
                        }
                    } else {
                        Item("Undo", Ico.undo, undo.isNotEmpty()) { step(undo, redo) }
                        Item("Redo", Ico.redo, redo.isNotEmpty()) { step(redo, undo) }
                        DropdownMenuItem(
                            { Text("Size") }, { sizes = true },
                            leadingIcon = { Icon(Ico.textSize, null) },
                            trailingIcon = { Icon(Ico.chevron, null, Modifier.size(18.dp)) }
                        )
                        DropdownMenuItem(
                            { Text("Word wrap") }, { wrap = !wrap; menu = false },
                            leadingIcon = { Icon(Ico.wrap, null) },
                            trailingIcon = { if (wrap) Icon(Icons.Default.Check, null) }
                        )
                        if (script != null) Item("Delete", Ico.trash) { menu = false; deleting = true }
                    }
                }
            }
        }
        if (searching) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Field(query, { query = it; hit = -1 }, "Search", Icons.Default.Search, Modifier.weight(1f)) {
                        Toggle("Aa", case) { case = !case; hit = -1 }
                        Toggle(".*", regex) { regex = !regex; hit = -1 }
                    }
                    Pill {
                        IconButton({ next(true) }, Modifier.size(40.dp)) { Icon(Icons.Default.KeyboardArrowUp, "Previous") }
                        IconButton({ next() }, Modifier.size(40.dp)) { Icon(Icons.Default.KeyboardArrowDown, "Next") }
                    }
                    Surface(
                        { replacing = !replacing }, Modifier.size(40.dp), shape = CircleShape,
                        color = if (replacing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer
                    ) { Box(contentAlignment = Alignment.Center) { Icon(Ico.swap, "Replace", Modifier.size(20.dp)) } }
                    Surface({ searching = false; query = ""; replacing = false }, Modifier.size(40.dp), shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainer) {
                        Box(contentAlignment = Alignment.Center) { Icon(Icons.Default.Close, "Close", Modifier.size(20.dp)) }
                    }
                }
                if (replacing) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Field(replacement, { replacement = it }, "Replace", Ico.swap, Modifier.weight(1f)) {}
                    Pill {
                        TextButton({ replace(false) }, enabled = hit >= 0) { Text("Replace") }
                        TextButton({ replace(true) }, enabled = found.isNotEmpty()) { Text("Replace all") }
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainer).imePadding().navigationBarsPadding()) {
            val full = maxHeight
            Row(Modifier.verticalScroll(vertical)) {
                val height = with(LocalDensity.current) { (layout?.size?.height ?: 0).toDp() }
                Canvas(Modifier.width(46.dp).height(height)) {
                    val result = layout ?: return@Canvas
                    val text = result.layoutInput.text.text
                    var offset = 0
                    var number = 1
                    while (true) {
                        val label = measurer.measure("$number", style.copy(color = muted.copy(alpha = 0.7f), fontSize = (font - 3).sp))
                        drawText(label, topLeft = Offset(size.width - label.size.width - 8.dp.toPx(), result.getLineTop(result.getLineForOffset(offset))))
                        val end = text.indexOf('\n', offset)
                        if (end < 0) break
                        offset = end + 1
                        number++
                    }
                }
                BoxWithConstraints(Modifier.weight(1f)) {
                    val wide = maxWidth
                    BasicTextField(
                        value = value,
                        onValueChange = { edit(it) },
                        modifier = (if (wrap) Modifier.fillMaxWidth() else Modifier.horizontalScroll(horizontal).widthIn(min = wide))
                            .heightIn(min = full).padding(end = 12.dp).eraseKeys({ value }, ::edit).drawBehind {
                            val result = layout ?: return@drawBehind
                            val source = result.layoutInput.text.text
                            val step = measurer.measure("  ", style).size.width.toFloat()
                            var start = 0
                            source.split('\n').forEach { row ->
                                val top = result.getLineTop(result.getLineForOffset(start))
                                val bottom = result.getLineBottom(result.getLineForOffset(start + row.length))
                                repeat(row.takeWhile { it == ' ' }.length / 2) {
                                    drawLine(muted.copy(alpha = 0.25f), Offset(it * step + 1f, top), Offset(it * step + 1f, bottom), 1.dp.toPx())
                                }
                                start += row.length + 1
                            }
                        },
                        textStyle = style,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                        visualTransformation = transform,
                        onTextLayout = { layout = it },
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
    }

    if (naming != 0) InputDialog("Script name", "Name", { naming = 0 }, name) {
        val then = naming
        name = it
        naming = 0
        if (then == 2) save()
    }
    if (deleting) ConfirmDelete(name, { deleting = false }) {
        model.updateScripts(model.scripts.filterIndexed { i, _ -> i != index })
        close()
    }
}

@Composable
private fun Field(value: String, change: (String) -> Unit, hint: String, icon: ImageVector, modifier: Modifier, trailing: @Composable RowScope.() -> Unit) {
    var field by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    val update = { new: TextFieldValue -> field = new; change(new.text) }
    Surface(modifier.height(44.dp), CircleShape, MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(start = 14.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(18.dp))
            BasicTextField(
                field.copy(text = value), update, Modifier.weight(1f).padding(start = 10.dp).eraseKeys({ field.copy(text = value) }, update), singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                decorationBox = { inner ->
                    if (value.isEmpty()) Text(hint, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    inner()
                }
            )
            trailing()
        }
    }
}

@Composable
private fun Toggle(label: String, on: Boolean, click: () -> Unit) {
    Text(
        label, Modifier.clip(CircleShape).clickable(onClick = click).padding(horizontal = 7.dp, vertical = 6.dp),
        color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        fontWeight = FontWeight.Bold
    )
}
