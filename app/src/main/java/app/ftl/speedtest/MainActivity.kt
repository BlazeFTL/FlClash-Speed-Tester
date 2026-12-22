package app.ftl.speedtest

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File

private val DEFAULT_URLS = listOf(
    "https://speed.cloudflare.com/__down?bytes=90000000",
    "https://dl.google.com/linux/direct/google-chrome-stable_current_amd64.deb",
    "http://cachefly.cachefly.net/100mb.test"
).joinToString("\n")

class SpeedModel(app: Application) : AndroidViewModel(app) {
    private val core = Core(app)
    private val prefs = app.getSharedPreferences("settings", 0)
    private val saved = File(app.filesDir, "import.txt")
    private var job: Job? = null
    val nodes = mutableStateListOf<Node>()
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf("Import a YAML or TXT file")
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var current by mutableIntStateOf(-1)
        private set
    var urls by mutableStateOf(prefs.getString("urls", DEFAULT_URLS)!!)
        private set
    var connections by mutableIntStateOf(prefs.getInt("connections", 8))
        private set
    var seconds by mutableIntStateOf(prefs.getInt("seconds", 10))
        private set

    init { if (saved.exists()) load(saved.readText()) }

    private fun task(block: suspend CoroutineScope.() -> Unit) {
        job = viewModelScope.launch {
            busy = true
            progress = 0f
            try {
                block()
            } catch (e: CancellationException) {
                status = "Stopped"
                throw e
            } catch (e: Exception) {
                status = e.message ?: "Failed"
            } finally {
                busy = false
                current = -1
            }
        }
    }

    private fun requireNoVpn() {
        val manager = getApplication<Application>().getSystemService(ConnectivityManager::class.java)
        if (manager.getNetworkCapabilities(manager.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true)
            error("VPN is on. Turn it off so tests use your internet provider")
    }

    fun pick(uri: Uri) {
        runCatching {
            getApplication<Application>().contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
        }.onSuccess(::load).onFailure { status = "Cannot read file" }
    }

    private fun load(text: String) = task {
        status = "Loading"
        nodes.clear()
        nodes.addAll(core.start(text))
        saved.writeText(text)
        status = "${nodes.size} proxies"
    }

    fun check() = task {
        requireNoVpn()
        var done = 0
        val gate = Semaphore(32)
        nodes.indices.forEach { nodes[it] = Node(nodes[it].name, nodes[it].type, nodes[it].provider) }
        coroutineScope {
            nodes.indices.forEach { i ->
                launch {
                    gate.withPermit {
                        val delay = core.ping(nodes[i])
                        nodes[i] = nodes[i].copy(delay = delay)
                        progress = ++done / nodes.size.toFloat()
                        status = "Checked $done of ${nodes.size}"
                    }
                }
            }
        }
        status = "${nodes.count { (it.delay ?: 0) > 0 }} of ${nodes.size} alive"
    }

    fun speedTest(only: Int? = null) = task {
        requireNoVpn()
        val mine = core.ip(true) ?: "unknown"
        val alive = if (only != null) listOf(only) else nodes.indices.filter { (nodes[it].delay ?: 0) > 0 }
        alive.forEach { nodes[it] = nodes[it].copy(speed = null, ip = null, source = null, error = null) }
        val links = urls.lines().map { it.trim() }.filter { it.startsWith("http") }
        alive.forEachIndexed { done, i ->
            current = i
            progress = done / alive.size.toFloat()
            status = if (only != null) "Testing ${nodes[i].name}" else "Testing ${done + 1} of ${alive.size}: ${nodes[i].name}"
            val result = core.speed(nodes[i], links, seconds, connections) { nodes[i] = nodes[i].copy(speed = it) }
            nodes[i] = nodes[i].copy(speed = result.rate, source = result.source, error = result.error, ip = if (result.rate > 0) core.ip(false) else null)
        }
        status = "Speed test finished. Your IP: $mine"
    }

    fun stop() { job?.cancel() }

    fun save(newUrls: String, newSeconds: Int, newConnections: Int) {
        urls = newUrls.trim().ifEmpty { DEFAULT_URLS }
        seconds = newSeconds.coerceIn(3, 60)
        connections = newConnections.coerceIn(1, 32)
        prefs.edit().putString("urls", urls).putInt("seconds", seconds).putInt("connections", connections).apply()
    }

    override fun onCleared() = core.stop()
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val dark = isSystemInDarkTheme()
            val colors = when {
                Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
                dark -> darkColorScheme()
                else -> lightColorScheme()
            }
            MaterialTheme(colors) { App(viewModel()) }
        }
    }
}

private fun rank(n: Node) = when {
    n.delay != null && n.delay <= 0 -> 3
    n.speed != null && n.speed > 0 -> 0
    n.speed != null -> 2
    else -> 1
}

private val order = compareBy<Node> { rank(it) }.thenByDescending { it.speed ?: 0f }.thenBy { it.delay ?: Int.MAX_VALUE }

private fun rate(bytes: Float) = if (bytes >= 1048576f) "%.2f MB/s".format(bytes / 1048576f) else "%.0f KB/s".format(bytes / 1024f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(model: SpeedModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::pick) }
    var settings by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Int?>(null) }
    val view = LocalView.current
    SideEffect { view.keepScreenOn = model.busy }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("FlClash Speed") }, actions = {
                IconButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !model.busy) { Icon(Icons.Default.Add, "Import file") }
                IconButton(onClick = { settings = true }, enabled = !model.busy) { Icon(Icons.Default.Settings, "Settings") }
            })
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.navigationBarsPadding().padding(16.dp)) {
                    Text(model.status, style = MaterialTheme.typography.bodyMedium, maxLines = 5)
                    if (model.busy) LinearProgressIndicator(progress = { model.progress }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (model.busy) {
                            Button(onClick = model::stop, modifier = Modifier.fillMaxWidth()) { Text("Stop") }
                        } else {
                            FilledTonalButton(onClick = model::check, modifier = Modifier.weight(1f), enabled = model.nodes.isNotEmpty()) { Text("Check alive") }
                            Button(onClick = { model.speedTest() }, modifier = Modifier.weight(1f), enabled = model.nodes.any { (it.delay ?: 0) > 0 }) { Text("Speed test") }
                        }
                    }
                }
            }
        }
    ) { pad ->
        val list = if (model.busy) model.nodes.sortedBy { rank(it) == 3 } else model.nodes.sortedWith(order)
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(list) { n ->
                val colors = if (n === model.nodes.getOrNull(model.current)) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer) else CardDefaults.cardColors()
                val open = Modifier.fillMaxWidth().clip(CardDefaults.shape).clickable(enabled = !model.busy && (n.delay ?: 0) > 0) {
                    selected = model.nodes.indexOfFirst { it === n }
                }
                Card(colors = colors, modifier = open) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(n.name, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                            Text(listOfNotNull(n.type, n.ip).joinToString(", "), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            (n.error ?: n.source)?.let {
                                Text(it, style = MaterialTheme.typography.labelSmall, color = if (n.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            n.speed?.let {
                                Text(if (it < 0) "Failed" else rate(it), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                            }
                            n.delay?.let {
                                val color = when {
                                    it <= 0 -> MaterialTheme.colorScheme.error
                                    it < 600 -> Color(0xFF2E9E5B)
                                    else -> Color(0xFFC9861A)
                                }
                                Text(if (it > 0) "$it ms" else "Timeout", style = MaterialTheme.typography.labelLarge, color = color)
                            }
                        }
                    }
                }
            }
        }
    }

    val index = selected
    val node = index?.let { model.nodes.getOrNull(it) }
    if (index != null && node != null) {
        ModalBottomSheet(onDismissRequest = { selected = null }) {
            Column(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(node.name, style = MaterialTheme.typography.titleLarge)
                Text(listOfNotNull(node.type, "${node.delay} ms", node.ip).joinToString(", "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(node.speed?.let { if (it < 0) "Failed" else rate(it) } ?: "Not tested", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
                (node.error ?: node.source)?.let {
                    Text(it, style = MaterialTheme.typography.labelMedium, color = if (node.error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                Button(onClick = { if (model.busy) model.stop() else model.speedTest(index) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (model.busy) "Stop" else "Test speed")
                }
                Text(model.status, style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    if (settings) {
        var urls by remember { mutableStateOf(model.urls) }
        var connections by remember { mutableStateOf(model.connections.toString()) }
        var seconds by remember { mutableStateOf(model.seconds.toString()) }
        AlertDialog(
            onDismissRequest = { settings = false },
            confirmButton = { TextButton(onClick = { model.save(urls, seconds.toIntOrNull() ?: 10, connections.toIntOrNull() ?: 8); settings = false }) { Text("Save") } },
            title = { Text("Speed test") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(urls, { urls = it }, label = { Text("Test file links, one per line") }, maxLines = 6)
                    OutlinedTextField(connections, { connections = it.filter(Char::isDigit) }, label = { Text("Connections") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(seconds, { seconds = it.filter(Char::isDigit) }, label = { Text("Seconds per proxy") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
            }
        )
    }
}
