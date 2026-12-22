package app.ftl.speedtest

import android.app.Application
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File

val DEFAULT_URLS = listOf(
    "https://speed.cloudflare.com/__down?bytes=90000000",
    "https://dl.google.com/linux/direct/google-chrome-stable_current_amd64.deb",
    "https://sin-speed.hetzner.com/1GB.bin"
).joinToString("\n")

class SpeedModel(app: Application) : AndroidViewModel(app) {
    private val core = Core(app)
    private val store = ProfileStore(app)
    private val results = ResultStore(app)
    private var loaded = ""
    var data by mutableStateOf(Results())
        private set
    private val prefs = app.getSharedPreferences("settings", 0)
    private var job: Job? = null
    val nodes = mutableStateListOf<Node>()
    var busy by mutableStateOf(false)
        private set
    var status by mutableStateOf("Select a profile")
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
    var profiles by mutableStateOf(store.read())
        private set
    var selected by mutableStateOf(prefs.getString("selected", "")!!)
        private set
    var look by mutableStateOf(readLook())
        private set
    var agent by mutableStateOf(prefs.getString("agent", AGENTS[0].value)!!)
        private set
    var agents by mutableStateOf(readAgents(prefs.getString("agents", "")!!))
        private set
    var checks by mutableStateOf(emptyMap<String, Check>())
        private set
    var checking by mutableStateOf(false)
        private set
    var checkTotal by mutableIntStateOf(0)
        private set
    var autoSort by mutableStateOf(prefs.getBoolean("autoSort", true))
        private set
    var sortDue by mutableStateOf(false)
        private set
    private var used = emptyList<Script>()
    private var source: String? = null
    private var base = ""
    private var applied: String? = null

    private fun task(block: suspend CoroutineScope.() -> Unit) {
        val previous = job
        job = viewModelScope.launch {
            previous?.cancelAndJoin()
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
                nodes.indices.forEach {
                    val n = nodes[it]
                    if (n.progress != null) {
                        val mark = data.speed[n.key]
                        val range = data.range[n.key]
                        nodes[it] = n.copy(speed = mark?.speed, ip = mark?.ip, source = mark?.source, error = mark?.error, progress = null, high = range?.high, low = range?.low)
                    }
                }
            }
        }
    }

    private fun toast(text: String) = Toast.makeText(getApplication<Application>(), text, Toast.LENGTH_SHORT).show()

    private fun put(list: List<Profile>) {
        profiles = list
        store.write(list)
    }

    private fun choose(id: String) {
        selected = id
        prefs.edit().putString("selected", id).apply()
        load()
    }

    fun select(id: String) {
        if (id == selected && (busy || nodes.isNotEmpty())) return
        choose(id)
    }

    private fun add(name: String, text: String, url: String = "") {
        val profile = store.create(name, text, url)
        put(profiles + profile)
        if (profiles.none { it.id == selected }) choose(profile.id)
    }

    fun importFiles(uris: List<Uri>) {
        val resolver = getApplication<Application>().contentResolver
        uris.forEach { uri ->
            runCatching {
                val name = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                    ?.use { if (it.moveToFirst()) it.getString(0) else null }
                add(name ?: "Profile", resolver.openInputStream(uri)!!.bufferedReader().use { it.readText() })
            }.onFailure { toast("Cannot read file") }
        }
    }

    fun addLink(url: String) = viewModelScope.launch {
        toast("Downloading")
        runCatching { fetch(url) }
            .onSuccess {
                val link = Uri.parse(url)
                add(link.lastPathSegment?.takeIf { part -> '.' in part } ?: link.host ?: "Link", it, url)
            }
            .onFailure { toast("Download failed") }
    }

    fun sync(only: String? = null) = viewModelScope.launch {
        val links = profiles.filter { it.url.isNotEmpty() && (only == null || it.id == only) }
        if (links.isEmpty()) return@launch toast("No link profiles")
        var failed = 0
        links.forEach { p ->
            runCatching { fetch(p.url) }.onSuccess { text ->
                if (profiles.any { it.id == p.id }) {
                    store.file(p.id).writeText(text)
                    put(profiles.map { if (it.id == p.id) it.copy(updated = System.currentTimeMillis()) else it })
                    if (p.id == selected) load()
                }
            }.onFailure { failed++ }
        }
        toast(if (failed == 0) "Updated" else "$failed failed")
    }

    fun rename(id: String, name: String) = put(profiles.map { if (it.id == id) it.copy(name = name) else it })

    fun delete(id: String) {
        store.file(id).delete()
        results.delete(id)
        put(profiles.filter { it.id != id })
        if (id == selected) choose("")
    }

    fun reorder(list: List<Profile>) = put(list)

    private fun load() = task {
        nodes.clear()
        applied = null
        source = null
        loaded = ""
        data = Results()
        val file = store.file(selected)
        if (selected.isEmpty() || !file.exists()) {
            core.stop()
            status = "Select a profile"
            return@task
        }
        status = "Loading"
        val text = file.readText()
        source = text
        used = scripts.filter { it.on }
        base = if (used.isEmpty()) text else download(text)
        val list = refresh().orEmpty()
        loaded = selected
        data = results.read(loaded)
        nodes.addAll(list.map { restore(it) })
        status = "${nodes.size} proxies"
    }

    private fun restore(n: Node): Node {
        val mark = data.speed[n.key]
        return Node(n.name, n.type, n.provider, data.ping[n.key]?.delay, mark?.speed, mark?.ip, mark?.source, mark?.error, high = data.range[n.key]?.high, low = data.range[n.key]?.low)
    }

    private fun show() = nodes.indices.forEach { nodes[it] = restore(nodes[it]) }

    private fun update(id: String, change: (Results) -> Results) {
        if (profiles.none { it.id == id }) return
        val next = change(if (id == loaded) data else results.read(id))
        results.write(id, next)
        if (id == loaded) data = next
    }

    fun expire() {
        if (busy) return
        val next = data.fresh()
        if (next.ping.size == data.ping.size) return
        data = next
        results.write(loaded, next)
        show()
    }

    fun saveRun(time: Long) {
        update(loaded) { r -> r.copy(history = r.history.map { if (it.time == time) it.copy(saved = true) else it }) }
        toast("Saved")
    }

    fun deleteRun(time: Long) = update(loaded) { r -> r.copy(history = r.history.filter { it.time != time }) }

    fun reset(ping: Boolean = false, speed: Boolean = false, history: Boolean = false) {
        if (busy) return
        update(loaded) {
            it.copy(
                ping = if (ping) emptyMap() else it.ping,
                speed = if (speed) emptyMap() else it.speed,
                history = if (history) emptyList() else it.history,
                range = if (speed) emptyMap() else it.range
            )
        }
        show()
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

    fun linkScript(url: String) = viewModelScope.launch {
        toast("Downloading")
        runCatching { fetch(url) }
            .onSuccess { addScript(url.substringAfterLast('/').substringBefore('?').ifBlank { "Remote script" }, it, url) }
            .onFailure { toast("Download failed") }
    }

    fun fileScript(uri: android.net.Uri) = viewModelScope.launch {
        val app = getApplication<android.app.Application>()
        runCatching {
            val name = app.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "Script"
            name to app.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
        }.onSuccess { addScript(it.first, it.second, "") }.onFailure { toast("Import failed") }
    }

    private fun addScript(name: String, code: String, url: String) =
        updateScripts(scripts + Script(name.removeSuffix(".js"), code, true, url, System.currentTimeMillis()))

    fun updateScripts(list: List<Script>) {
        scripts = list
        prefs.edit().putString("scripts", writeScripts(list)).apply()
    }

    fun applyScripts() {
        if (selected.isNotEmpty() && scripts.filter { it.on } != used) load()
    }

    private fun requireNoVpn() {
        val manager = getApplication<Application>().getSystemService(ConnectivityManager::class.java)
        if (manager.getNetworkCapabilities(manager.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true)
            error("VPN is on. Turn it off so tests use your internet provider")
    }

    fun check() = task {
        requireNoVpn()
        refresh()
        progress = 0f
        var done = 0
        val gate = Semaphore(32)
        val id = loaded
        nodes.indices.forEach { nodes[it] = nodes[it].copy(delay = null) }
        val pings = mutableMapOf<String, Ping>()
        try {
        coroutineScope {
            nodes.indices.forEach { i ->
                launch {
                    gate.withPermit {
                        nodes[i] = nodes[i].copy(progress = -1f)
                        val delay = core.ping(nodes[i])
                        nodes[i] = nodes[i].copy(delay = delay, progress = null)
                        pings[nodes[i].key] = Ping(delay, System.currentTimeMillis())
                        progress = ++done / nodes.size.toFloat()
                        status = "Checked $done of ${nodes.size}"
                    }
                }
            }
        }
        } finally {
            if (pings.isNotEmpty()) update(id) { it.copy(ping = it.ping + pings) }
        }
        status = "${nodes.count { (it.delay ?: 0) > 0 }} of ${nodes.size} alive"
    }

    fun speedTest(only: Int? = null, link: String = "") = task {
        requireNoVpn()
        val mine = core.ip(true) ?: "unknown"
        val alive = if (only != null) listOf(only) else nodes.indices.filter { (nodes[it].delay ?: 0) > 0 }.sortedBy { nodes[it].delay }
        val id = loaded
        val started = System.currentTimeMillis()
        val marks = mutableMapOf<String, Mark>()
        val web = Web(agent)
        val links = link.ifBlank { urls }.lines().map { it.trim() }.filter { it.startsWith("http") }
        alive.forEachIndexed { done, i ->
            current = i
            progress = done / alive.size.toFloat()
            status = if (only != null) "Testing ${nodes[i].name}" else "Testing ${done + 1} of ${alive.size}: ${nodes[i].name}"
            nodes[i] = nodes[i].copy(speed = null, ip = null, source = null, error = null, progress = 0f, high = null, low = null)
            refresh()
            val key = nodes[i].key
            val server = { host: String? -> nodes[i] = nodes[i].copy(source = host) }
            val result = core.speed(nodes[i], links, seconds, connections, web, server) { speed, part, high, low ->
                nodes[i] = nodes[i].copy(
                    speed = speed, progress = part,
                    high = high.takeIf { it > 0 },
                    low = low.takeIf { high > 0 }
                )
                progress = (done + part) / alive.size
            }
            nodes[i] = nodes[i].copy(speed = result.rate, source = result.source, error = result.error, progress = 1f)
            progress = (done + 1f) / alive.size
            val ip = if (result.rate > 0) core.ip(false) else null
            nodes[i] = nodes[i].copy(ip = ip, progress = null)
            val mark = Mark(nodes[i].name, result.rate, ip, result.source, result.error, System.currentTimeMillis(), result.high, result.low)
            marks[key] = mark
            update(id) {
                val next = it.add(key, mark)
                if (only == null) next.record(Run(started, false, marks.toMap())) else next
            }
            nodes[i] = nodes[i].copy(high = data.range[key]?.high, low = data.range[key]?.low)
        }
        status = "Speed test finished. Your IP: $mine"
    }

    fun stop() { job?.cancel() }

    fun useAgent(value: String) {
        agent = value
        checks = emptyMap()
        prefs.edit().putString("agent", value).apply()
    }

    fun saveAgent(index: Int, item: Agent) {
        val old = agents.getOrNull(index)
        updateAgents(if (old == null) agents + item else agents.mapIndexed { i, a -> if (i == index) item else a })
        if (old == null || old.value == agent) useAgent(item.value)
    }

    fun deleteAgent(index: Int) {
        val old = agents.getOrNull(index) ?: return
        updateAgents(agents.filterIndexed { i, _ -> i != index })
        if (old.value == agent) useAgent(AGENTS[0].value)
    }

    private fun updateAgents(list: List<Agent>) {
        agents = list
        prefs.edit().putString("agents", writeAgents(list)).apply()
    }

    fun testLinks(links: List<String>) {
        if (checking) return
        checking = true
        sortDue = false
        checks = emptyMap()
        val unique = links.distinct()
        checkTotal = unique.size
        val web = Web(agent)
        viewModelScope.launch {
            try {
                unique.map { link ->
                    launch {
                        val result = withContext(Dispatchers.IO) { web.probe(link) }
                        checks = checks + (link to result)
                    }
                }.joinAll()
                sortDue = true
            } finally {
                checking = false
            }
        }
    }

    fun toggleAutoSort() {
        autoSort = !autoSort
        prefs.edit().putBoolean("autoSort", autoSort).apply()
    }

    fun sortLinks(text: String): String {
        sortDue = false
        if (!autoSort) return text
        return text.lines().filter { it.isNotBlank() }
            .sortedBy { checks[it.trim()]?.ms ?: Long.MAX_VALUE }
            .joinToString("\n")
    }

    fun save(newUrls: String, newSeconds: Int, newConnections: Int, newHideTimeout: Boolean) {
        hideTimeout = newHideTimeout
        urls = newUrls.trim().ifEmpty { DEFAULT_URLS }
        seconds = newSeconds.coerceIn(3, 60)
        connections = newConnections.coerceIn(1, 32)
        prefs.edit().putString("urls", urls).putInt("seconds", seconds).putInt("connections", connections).putBoolean("hideTimeout", hideTimeout).apply()
    }

    private fun readLook() = Look(
        prefs.getInt("mode", 0), prefs.getBoolean("black", false), prefs.getInt("color", BLUE),
        prefs.getBoolean("floating", true), prefs.getBoolean("slide", true), prefs.getFloat("scale", 0f), prefs.getFloat("speed", 1f), prefs.getInt("bar", 0)
    )

    fun updateLook(new: Look) {
        look = new
        prefs.edit().putInt("mode", new.mode).putBoolean("black", new.black).putInt("color", new.color)
            .putBoolean("floating", new.floating).putBoolean("slide", new.slide).putFloat("scale", new.scale).putFloat("speed", new.speed).putInt("bar", new.bar).apply()
    }

    override fun onCleared() = core.stop()

    init {
        val old = File(app.filesDir, "import.txt")
        if (old.exists()) {
            add("Imported", old.readText())
            old.delete()
        }
        if (job == null) load()
    }
}
