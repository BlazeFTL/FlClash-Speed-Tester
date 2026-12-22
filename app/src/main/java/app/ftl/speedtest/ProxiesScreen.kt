package app.ftl.speedtest

import androidx.compose.ui.draw.rotate
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private fun rank(n: Node) = when {
    n.delay != null && n.delay <= 0 -> 3
    n.speed != null && n.speed > 0 -> 0
    n.speed != null -> 2
    else -> 1
}

private val order = compareBy<Node> { rank(it) }.thenByDescending { it.speed ?: 0f }.thenBy { it.delay ?: Int.MAX_VALUE }

private val byDelay = compareBy<Node> {
    val delay = it.delay
    when {
        delay == null -> Int.MAX_VALUE - 1
        delay <= 0 -> Int.MAX_VALUE
        else -> delay
    }
}

@Composable
private fun Progress(value: Float, style: Int, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val shown by animateFloatAsState(value, tween(ms()), label = "progress")
        Bar(if (value < 0) -1f else shown, style, Modifier.weight(1f))
        if (value >= 0) Text("${(value * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Action(label: String, icon: ImageVector, modifier: Modifier, enabled: Boolean, strong: Boolean, shape: Shape, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Button(
        onClick, modifier.height(52.dp), enabled, shape,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (strong) scheme.primary else scheme.primaryContainer,
            contentColor = if (strong) scheme.onPrimary else scheme.primary
        )
    ) {
        Icon(icon, null, Modifier.size(20.dp))
        Text(label, Modifier.padding(start = 8.dp), maxLines = 1)
    }
}

private fun range(n: Node) = n.high?.let { high -> "Max ${rate(high)}  \u00B7  Min ${n.low?.let { rate(it) } ?: "\u2026"}" }

private fun rate(bytes: Float) = if (bytes >= 1048576f) "%.2f MB/s".format(bytes / 1048576f) else "%.0f KB/s".format(bytes / 1024f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProxiesScreen(model: SpeedModel, state: LazyListState) {
    var picked by remember { mutableStateOf<Int?>(null) }
    var link by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var choosing by remember { mutableStateOf(false) }
    var past by remember { mutableStateOf(false) }
    var cleaning by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(model.data, model.busy) {
        while (true) {
            now = System.currentTimeMillis()
            model.expire()
            delay(30_000)
        }
    }
    val data = model.data
    val latest = data.history.firstOrNull()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(Modifier.fillMaxSize()) {
        TopBar("Proxies") {
            if (!model.busy && latest != null && !latest.saved) CircleButton(Ico.save, "Save results") { model.saveRun(latest.time) }
            Pill {
                IconButton({ past = true }, enabled = model.nodes.isNotEmpty()) { Icon(Ico.history, "History") }
                Box {
                    IconButton({ cleaning = true }, enabled = !model.busy && model.nodes.isNotEmpty()) { Icon(Ico.trash, "Reset") }
                    Menu(cleaning, { cleaning = false }) {
                        Item("Clear ping", Ico.radar, data.ping.isNotEmpty()) { cleaning = false; model.reset(ping = true) }
                        Item("Clear speed", Ico.bolt, data.speed.isNotEmpty()) { cleaning = false; model.reset(speed = true) }
                        Item("Clear history", Ico.history, data.history.isNotEmpty(), true) { cleaning = false; confirm = "history" }
                        Item("Reset all", Ico.trash, danger = true) { cleaning = false; confirm = "all results" }
                    }
                }
            }
        }
        val shown = if (model.hideTimeout) model.nodes.filter { it.delay == null || it.delay > 0 } else model.nodes
        val list = shown.sortedWith(if (model.busy) byDelay else order)
        val time = ms()
        val unique = list.distinctBy { it.name }.size == list.size
        LazyColumn(
            modifier = Modifier.weight(1f),
            state = state,
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(list, key = if (unique) { n: Node -> n.name } else null) { n ->
                val color = if (n === model.nodes.getOrNull(model.current)) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer
                val open = Modifier.clip(Round).clickable(enabled = !model.busy && (n.delay ?: 0) > 0) {
                    picked = model.nodes.indexOfFirst { it === n }
                }
                Tile(Modifier.animateItem(tween(time), tween(time), tween(time)).then(open), color) {
                    Column(Modifier.animateContentSize(tween(time)).padding(horizontal = 20.dp, vertical = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(n.name, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                                Text(listOfNotNull(n.type, n.ip).joinToString(", "), style = MaterialTheme.typography.labelMedium, color = muted)
                                (n.error ?: n.source)?.let {
                                    Text(it, style = MaterialTheme.typography.labelSmall, color = if (n.error != null) MaterialTheme.colorScheme.error else muted)
                                }
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                n.speed?.let {
                                    Text(if (it < 0) "Failed" else rate(it), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                                }
                                n.delay?.let {
                                    val tint = when {
                                        it <= 0 -> MaterialTheme.colorScheme.error
                                        it < 600 -> Color(0xFF2E9E5B)
                                        else -> Color(0xFFC9861A)
                                    }
                                    Text(if (it > 0) "$it ms" else "Timeout", style = MaterialTheme.typography.labelLarge, color = tint)
                                }
                            }
                        }
                        range(n)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = muted) }
                        n.progress?.let { Progress(it, model.look.bar, Modifier.padding(top = 8.dp)) }
                    }
                }
            }
        }
        Tile(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp), Arrangement.Center, Alignment.CenterVertically) {
                    Icon(Ico.globe, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(
                        model.status, Modifier.weight(1f, fill = false).padding(start = 8.dp), style = MaterialTheme.typography.labelLarge,
                        color = muted, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis
                    )
                }
                val ages = listOfNotNull(
                    data.speed.values.maxOfOrNull { it.time }?.let { "Speed: ${age(it, now)}" },
                    data.ping.values.maxOfOrNull { it.time }?.let { "Ping: ${age(it, now)}" }
                )
                if (!model.busy && ages.isNotEmpty()) Text(
                    ages.joinToString("  \u00B7  "), Modifier.fillMaxWidth(), style = MaterialTheme.typography.labelSmall,
                    color = muted, textAlign = TextAlign.Center
                )
                if (model.busy) Progress(model.progress, model.look.bar)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val shape = RoundedCornerShape(18.dp)
                    if (model.busy) {
                        Action("Stop", Ico.stop, Modifier.weight(1f), true, true, shape, model::stop)
                    } else {
                        Action("Test ping", Ico.radar, Modifier.weight(1f), model.nodes.isNotEmpty(), false, shape, model::check)
                        Action("Speed test", Ico.bolt, Modifier.weight(1f), model.nodes.any { (it.delay ?: 0) > 0 }, true, shape) { model.speedTest() }
                    }
                }
            }
        }
    }

    if (past) HistorySheet(model, now) { past = false }
    confirm?.let { what ->
        ConfirmDelete(what, { confirm = null }) {
            if (what == "history") model.reset(history = true) else model.reset(ping = true, speed = true, history = true)
        }
    }

    val index = picked
    val node = index?.let { model.nodes.getOrNull(it) }
    if (index != null && node != null) {
        ModalBottomSheet(onDismissRequest = { picked = null }) {
            Column(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(node.name, style = MaterialTheme.typography.titleLarge)
                Text(listOfNotNull(node.type, node.delay?.let { "$it ms" }, node.ip).joinToString(", "), color = muted)
                Text(node.speed?.let { if (it < 0) "Failed" else rate(it) } ?: "Not tested", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
                range(node)?.let { Text(it, style = MaterialTheme.typography.labelLarge, color = muted) }
                (node.error ?: node.source)?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = if (node.error != null) MaterialTheme.colorScheme.error else muted)
                }
                if (model.busy) Progress(node.progress ?: -1f, model.look.bar)
                Box(Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        link, { link = it }, Modifier.fillMaxWidth().eraseKeys({ link }) { link = it }, enabled = !model.busy,
                        label = { Text("Test link (empty = Auto)") }, singleLine = true, shape = RoundedCornerShape(18.dp),
                        trailingIcon = {
                            IconButton({ choosing = true }, enabled = !model.busy) { Icon(Ico.chevron, "Choose link", Modifier.rotate(90f)) }
                        }
                    )
                    Box(Modifier.align(Alignment.BottomEnd)) {
                        Menu(choosing, { choosing = false }) {
                            val links = model.urls.lines().map { it.trim() }.filter { it.startsWith("http") }
                            (listOf("") + links).forEach { url ->
                                DropdownMenuItem(
                                    { Text(url.ifEmpty { "Auto" }, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                                    { link = TextFieldValue(url); choosing = false }
                                )
                            }
                        }
                    }
                }
                Button(onClick = { if (model.busy) model.stop() else model.speedTest(index, link.text.trim()) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (model.busy) "Stop" else "Test speed")
                }
                Text(model.status, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HistorySheet(model: SpeedModel, now: Long, close: () -> Unit) {
    var open by remember { mutableStateOf<Long?>(null) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    ModalBottomSheet(onDismissRequest = close) {
        Text("History", Modifier.padding(start = 24.dp, bottom = 12.dp), style = MaterialTheme.typography.titleLarge)
        if (model.data.history.isEmpty()) Text("No speed tests yet", Modifier.padding(start = 24.dp, bottom = 32.dp), color = muted)
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(model.data.history, key = { it.time }) { run ->
                val marks = run.marks.values.sortedByDescending { it.speed }
                val best = marks.firstOrNull()?.speed?.takeIf { it > 0 }
                Tile(Modifier.clip(Round).clickable { open = if (open == run.time) null else run.time }, MaterialTheme.colorScheme.surfaceVariant) {
                    Column(Modifier.animateContentSize(tween(ms())).padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stamp(run.time), style = MaterialTheme.typography.titleMedium)
                                Text("${age(run.time, now)}, ${if (run.saved) "Saved" else "Auto"}", style = MaterialTheme.typography.labelMedium, color = muted)
                                Text(
                                    "${marks.count { it.speed > 0 }} of ${marks.size} passed" + (best?.let { ", best ${rate(it)}" } ?: ""),
                                    style = MaterialTheme.typography.labelSmall, color = muted
                                )
                            }
                            if (!run.saved) IconButton({ model.saveRun(run.time) }, enabled = !model.busy) { Icon(Ico.save, "Save") }
                            IconButton({ model.deleteRun(run.time) }, enabled = !model.busy) { Icon(Ico.trash, "Delete") }
                        }
                        if (open == run.time) marks.forEach {
                            Row(Modifier.fillMaxWidth().padding(top = 6.dp, end = 12.dp)) {
                                Text(it.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(if (it.speed < 0) "Failed" else rate(it.speed), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}
