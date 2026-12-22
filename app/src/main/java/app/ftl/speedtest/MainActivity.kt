package app.ftl.speedtest

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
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
    var hideTimeout by mutableStateOf(prefs.getBoolean("hideTimeout", false))
        private set
    var scripts by mutableStateOf(readScripts(prefs.getString("scripts", "")!!))
        private set
    private var used = emptyList<Script>()
    private var source: String? = null
    private var base = ""
    private var applied: String? = null

    init { if (saved.exists()) load(saved.readText()) }

    private fun task(block: suspend CoroutineScope.() -> Unit) {
        job = viewModelScope.launch {
            busy = true
            progress = -1f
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
                nodes.indices.forEach { if (nodes[it].progress != null) nodes[it] = nodes[it].copy(progress = null) }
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
        source = text
        applied = null
        used = scripts.filter { it.on }
        base = if (used.isEmpty()) text else download(text)
        nodes.addAll(refresh().orEmpty())
        saved.writeText(text)
        status = "${nodes.size} proxies"
    }

    private suspend fun refresh(): List<Node>? {
        val config = runScripts(getApplication<Application>(), source!!, base, used)
        if (config == applied) return null
        applied = null
        val list = core.start(config)
        applied = config
        return list
    }

    fun updateScripts(list: List<Script>) {
        scripts = list
        prefs.edit().putString("scripts", writeScripts(list)).apply()
    }

    fun check() = task {
        requireNoVpn()
        refresh()
        progress = 0f
        var done = 0
        val gate = Semaphore(32)
        nodes.indices.forEach { nodes[it] = Node(nodes[it].name, nodes[it].type, nodes[it].provider) }
        coroutineScope {
            nodes.indices.forEach { i ->
                launch {
                    gate.withPermit {
                        nodes[i] = nodes[i].copy(progress = -1f)
                        val delay = core.ping(nodes[i])
                        nodes[i] = nodes[i].copy(delay = delay, progress = null)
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
        val alive = if (only != null) listOf(only) else nodes.indices.filter { (nodes[it].delay ?: 0) > 0 }.sortedBy { nodes[it].delay }
        alive.forEach { nodes[it] = nodes[it].copy(speed = null, ip = null, source = null, error = null) }
        val links = urls.lines().map { it.trim() }.filter { it.startsWith("http") }
        alive.forEachIndexed { done, i ->
            current = i
            progress = done / alive.size.toFloat()
            status = if (only != null) "Testing ${nodes[i].name}" else "Testing ${done + 1} of ${alive.size}: ${nodes[i].name}"
            nodes[i] = nodes[i].copy(progress = 0f)
            refresh()
            val result = core.speed(nodes[i], links, seconds, connections) { speed, part ->
                nodes[i] = nodes[i].copy(speed = speed, progress = part)
                progress = (done + part) / alive.size
            }
            nodes[i] = nodes[i].copy(speed = result.rate, source = result.source, error = result.error, progress = 1f)
            progress = (done + 1f) / alive.size
            val ip = if (result.rate > 0) core.ip(false) else null
            nodes[i] = nodes[i].copy(ip = ip, progress = null)
        }
        status = "Speed test finished. Your IP: $mine"
    }

    fun stop() { job?.cancel() }

    fun save(newUrls: String, newSeconds: Int, newConnections: Int, newHideTimeout: Boolean) {
        hideTimeout = newHideTimeout
        urls = newUrls.trim().ifEmpty { DEFAULT_URLS }
        seconds = newSeconds.coerceIn(3, 60)
        connections = newConnections.coerceIn(1, 32)
        prefs.edit().putString("urls", urls).putInt("seconds", seconds).putInt("connections", connections).putBoolean("hideTimeout", hideTimeout).apply()
        if (scripts.filter { it.on } != used) source?.let(::load)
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
            LinearProgressIndicator(progress = { value }, modifier = Modifier.weight(1f))
            Text("${(value * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
        }
    }
}

private fun rate(bytes: Float) = if (bytes >= 1048576f) "%.2f MB/s".format(bytes / 1048576f) else "%.0f KB/s".format(bytes / 1024f)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(model: SpeedModel) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::pick) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Int?>(null) }
    val view = LocalView.current
    val scroll = rememberLazyListState()
    SideEffect { view.keepScreenOn = model.busy }

    if (settings) {
        SettingsScreen(model) { settings = false }
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("FlClash Speed Tester") }, actions = {
                IconButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !model.busy) { Icon(Icons.Default.Add, "Import file") }
                IconButton(onClick = { settings = true }, enabled = !model.busy) { Icon(Icons.Default.Settings, "Settings") }
            })
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp) {
                Column(Modifier.navigationBarsPadding().padding(16.dp)) {
                    Text(model.status, style = MaterialTheme.typography.bodyMedium, maxLines = 5)
                    if (model.busy) Progress(model.progress, Modifier.padding(top = 8.dp))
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
        val shown = if (model.hideTimeout) model.nodes.filter { it.delay == null || it.delay > 0 } else model.nodes
        val list = shown.sortedWith(if (model.busy) byDelay else order)
        LazyColumn(
            state = scroll,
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
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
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
                        n.progress?.let { Progress(it, Modifier.padding(top = 8.dp)) }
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
                if (model.busy) Progress(node.progress ?: -1f)
                Button(onClick = { if (model.busy) model.stop() else model.speedTest(index) }, modifier = Modifier.fillMaxWidth()) {
                    Text(if (model.busy) "Stop" else "Test speed")
                }
                Text(model.status, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun SettingsScreen(model: SpeedModel, close: () -> Unit) {
    var urls by rememberSaveable { mutableStateOf(model.urls) }
    var connections by rememberSaveable { mutableStateOf(model.connections.toString()) }
    var seconds by rememberSaveable { mutableStateOf(model.seconds.toString()) }
    var hide by rememberSaveable { mutableStateOf(model.hideTimeout) }
    var editing by rememberSaveable { mutableStateOf<Int?>(null) }
    val scroll = rememberScrollState()

    val index = editing
    if (index != null) {
        val script = model.scripts.getOrNull(index)
        ScriptEditor(
            script,
            save = { name, code ->
                val item = Script(name.ifEmpty { "Script ${index + 1}" }, code, script?.on ?: true)
                model.updateScripts(if (script == null) model.scripts + item else model.scripts.mapIndexed { i, s -> if (i == index) item else s })
                editing = null
            },
            delete = {
                model.updateScripts(model.scripts.filterIndexed { i, _ -> i != index })
                editing = null
            },
            close = { editing = null }
        )
        return
    }

    val done = {
        model.save(urls, seconds.toIntOrNull() ?: 10, connections.toIntOrNull() ?: 8, hide)
        close()
    }
    BackHandler(onBack = done)
    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Settings") }, navigationIcon = {
                IconButton(onClick = done) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            })
        }
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding().verticalScroll(scroll).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().toggleable(value = hide, role = Role.Switch, onValueChange = { hide = it }).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Hide timeout proxies", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = hide, onCheckedChange = null)
            }
            OutlinedTextField(urls, { urls = it }, Modifier.fillMaxWidth(), label = { Text("Test file links, one per line") })
            OutlinedTextField(connections, { connections = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), label = { Text("Connections") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(seconds, { seconds = it.filter(Char::isDigit) }, Modifier.fillMaxWidth(), label = { Text("Seconds per proxy") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Scripts", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { editing = model.scripts.size }) { Text("Add script") }
            }
            model.scripts.forEachIndexed { i, script ->
                Card(onClick = { editing = i }, modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(script.name, Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
                        Switch(checked = script.on, onCheckedChange = { on ->
                            model.updateScripts(model.scripts.mapIndexed { j, s -> if (j == i) s.copy(on = on) else s })
                        })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ScriptEditor(script: Script?, save: (String, String) -> Unit, delete: () -> Unit, close: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(script?.name.orEmpty()) }
    var code by rememberSaveable { mutableStateOf(script?.code.orEmpty()) }
    val done = { if (code.isBlank()) close() else save(name.trim(), code) }
    BackHandler(onBack = done)
    Scaffold(
        topBar = {
            TopAppBar(title = { Text(if (script == null) "Add script" else "Edit script") }, navigationIcon = {
                IconButton(onClick = done) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            }, actions = {
                if (script != null) IconButton(onClick = delete) { Icon(Icons.Default.Delete, "Delete") }
                IconButton(onClick = done) { Icon(Icons.Default.Check, "Save") }
            })
        }
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).consumeWindowInsets(pad).imePadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Script name") }, singleLine = true)
            OutlinedTextField(
                code, { code = it }, Modifier.fillMaxWidth().weight(1f),
                label = { Text("Script") },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false)
            )
        }
    }
}
