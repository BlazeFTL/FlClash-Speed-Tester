package app.ftl.speedtest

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
private fun Progress(value: Float, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (value < 0) {
            LinearProgressIndicator(Modifier.weight(1f))
        } else {
            val shown by animateFloatAsState(value, tween(ms()), label = "progress")
            LinearProgressIndicator(progress = { shown }, modifier = Modifier.weight(1f))
            Text("${(value * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
        }
    }
}

private fun rate(bytes: Float) = if (bytes >= 1048576f) "%.2f MB/s".format(bytes / 1048576f) else "%.0f KB/s".format(bytes / 1024f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProxiesScreen(model: SpeedModel, state: LazyListState) {
    var picked by remember { mutableStateOf<Int?>(null) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(Modifier.fillMaxSize()) {
        TopBar("Proxies")
        val shown = if (model.hideTimeout) model.nodes.filter { it.delay == null || it.delay > 0 } else model.nodes
        val list = shown.sortedWith(if (model.busy) byDelay else order)
        val time = ms()
        val unique = list.distinctBy { it.name }.size == list.size
        LazyColumn(
            modifier = Modifier.weight(1f),
            state = state,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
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
                        n.progress?.let { Progress(it, Modifier.padding(top = 8.dp)) }
                    }
                }
            }
        }
        Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text(model.status, style = MaterialTheme.typography.bodySmall, maxLines = 5)
            if (model.busy) Progress(model.progress, Modifier.padding(top = 6.dp))
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (model.busy) {
                    Button(onClick = model::stop, modifier = Modifier.fillMaxWidth()) { Text("Stop") }
                } else {
                    FilledTonalButton(onClick = model::check, modifier = Modifier.weight(1f), enabled = model.nodes.isNotEmpty()) { Text("Check alive") }
                    Button(onClick = { model.speedTest() }, modifier = Modifier.weight(1f), enabled = model.nodes.any { (it.delay ?: 0) > 0 }) { Text("Speed test") }
                }
            }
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
                Text(listOfNotNull(node.type, "${node.delay} ms", node.ip).joinToString(", "), color = muted)
                Text(node.speed?.let { if (it < 0) "Failed" else rate(it) } ?: "Not tested", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
                (node.error ?: node.source)?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = if (node.error != null) MaterialTheme.colorScheme.error else muted)
                }
                if (model.busy) Progress(node.progress ?: -1f)
                Button(onClick = { if (model.busy) model.stop() else model.speedTest(index) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (model.busy) "Stop" else "Test speed")
                }
                Text(model.status, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
