package app.ftl.speedtest

import android.content.Context
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.net.*
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

data class Node(val name: String, val type: String, val provider: String, val delay: Int? = null, val speed: Float? = null, val ip: String? = null, val source: String? = null, val error: String? = null, val progress: Float? = null, val high: Float? = null, val low: Float? = null)
data class Speed(val rate: Float, val source: String?, val error: String?, val high: Float = rate, val low: Float = rate)

private const val SECOND = 1_000_000_000L
private const val RETRY_CONNECTIONS = 4
private val RETRY = setOf("Timeout", "Unreachable", "HTTP 429", "HTTP 503")

private const val DELAY_URL = "https://www.gstatic.com/generate_204"
private const val GROUP = "__speedtest"

class Core(private val ctx: Context) {
    private var process: Process? = null
    private var apiPort = 0
    private var proxyPort = 0
    private val secret = UUID.randomUUID().toString()

    init { System.setProperty("http.keepAlive", "false") }

    fun stop() { process?.destroy(); process = null }

    suspend fun start(text: String): List<Node> = withContext(Dispatchers.IO) {
        stop()
        val dir = File(ctx.filesDir, "core").apply { deleteRecursively(); mkdirs() }
        val t = text.removePrefix("\uFEFF").trim()
        val link = t.startsWith("http") && '\n' !in t
        if (!link) File(dir, "sub.txt").writeText(t)
        val lines = t.lines()
        val at = lines.indexOfFirst { it.startsWith("proxy-providers:") }
        val providers = when {
            link -> "proxy-providers:\n  sub: {type: http, url: '${t.replace("'", "''")}', path: ./sub.txt}"
            at >= 0 && lines.none { it.startsWith("proxies:") } ->
                (listOf(lines[at]) + lines.drop(at + 1).takeWhile { it.isBlank() || it[0] == ' ' || it[0] == '#' }).joinToString("\n")
            else -> "proxy-providers:\n  sub: {type: file, path: ./sub.txt}"
        }
        apiPort = freePort()
        proxyPort = freePort()
        val config = File(dir, "config.yaml")
        config.writeText(listOf(
            "mixed-port: $proxyPort",
            "external-controller: 127.0.0.1:$apiPort",
            "secret: '$secret'",
            "mode: rule",
            "log-level: warning",
            "ipv6: false",
            "unified-delay: true",
            "tcp-concurrent: true",
            "dns: {enable: true, default-nameserver: [8.8.8.8, 1.1.1.1], nameserver: [8.8.8.8, 1.1.1.1]}",
            providers,
            "proxy-groups:",
            "  - {name: $GROUP, type: select, include-all-providers: true}",
            "rules:",
            "  - MATCH,$GROUP"
        ).joinToString("\n"))
        val log = File(dir, "core.log")
        val binary = File(ctx.applicationInfo.nativeLibraryDir, "libmihomo.so")
        val p = ProcessBuilder(binary.path, "-d", dir.path, "-f", config.path)
            .redirectErrorStream(true).redirectOutput(log).start()
        process = p
        repeat(60) {
            delay(500)
            val nodes = runCatching { nodes() }.getOrDefault(emptyList())
            if (nodes.isNotEmpty()) return@withContext nodes
            if (!p.isAlive) error(reason(log))
        }
        error(reason(log))
    }

    private fun reason(log: File) = runCatching {
        log.readLines().filter { "error" in it || "fatal" in it }.takeLast(3).joinToString("\n")
    }.getOrDefault("").ifEmpty { "No proxies found" }

    private fun nodes(): List<Node> {
        val all = JSONObject(api("/providers/proxies")).getJSONObject("providers")
        return all.keys().asSequence().flatMap { key ->
            val provider = all.getJSONObject(key)
            val list = provider.optJSONArray("proxies")
            if (list == null || provider.optString("vehicleType") == "Compatible") emptySequence()
            else (0 until list.length()).asSequence().map {
                val o = list.getJSONObject(it)
                Node(o.getString("name"), o.getString("type"), key)
            }
        }.toList()
    }

    suspend fun ping(n: Node): Int = withContext(Dispatchers.IO) {
        runCatching {
            JSONObject(api("/providers/proxies/${enc(n.provider)}/${enc(n.name)}/healthcheck?url=${enc(DELAY_URL)}&timeout=8000")).getInt("delay")
        }.getOrDefault(-1)
    }

    suspend fun speed(n: Node, urls: List<String>, seconds: Int, connections: Int, web: Web, onServer: (String?) -> Unit, onProgress: (Float, Float, Float, Float) -> Unit): Speed = withContext(Dispatchers.IO) {
        runCatching {
            api("/proxies/$GROUP", "PUT", JSONObject().put("name", n.name).toString())
            api("/connections", "DELETE")
        }.onFailure { return@withContext Speed(-1f, null, "Cannot select proxy") }
        val failed = linkedMapOf<String, String>()
        suspend fun attempt(list: List<String>, count: Int): Speed? {
            for (url in list) {
                val host = runCatching { URL(url).host }.getOrNull()
                onServer(host)
                val result = measure(web, url, seconds, count, onProgress)
                if (result.rate > 0) return result.copy(source = host, error = null)
                failed[url] = result.error ?: "Unreachable"
            }
            return null
        }
        attempt(urls, connections)?.let { return@withContext it }
        if (connections > RETRY_CONNECTIONS) {
            val again = urls.filter { failed[it] in RETRY }.take(3)
            attempt(again, RETRY_CONNECTIONS)?.let { return@withContext it }
        }
        val kinds = failed.values.groupingBy { it }.eachCount()
        val reason = when (kinds.size) {
            0 -> "No links set"
            1 -> "${kinds.keys.first()} on all links"
            else -> "All links failed: " + kinds.entries.joinToString { "${it.value} ${it.key}" }
        }
        Speed(-1f, null, reason)
    }

    private suspend fun measure(web: Web, url: String, seconds: Int, connections: Int, onProgress: (Float, Float, Float, Float) -> Unit): Speed = coroutineScope {
        val total = AtomicLong()
        val active = AtomicBoolean(true)
        var reason = "Timeout"
        val workers = List(connections) { launch(Dispatchers.IO) { pull(web, url, total, active) { reason = it } } }
        var rate = -1f
        var high = 0f
        var low = Float.MAX_VALUE
        val window = ArrayDeque<Pair<Long, Long>>()
        val warmup = minOf(3 * SECOND, seconds * SECOND / 4)
        try {
            val begin = System.nanoTime()
            var first = 0L
            var mark = 0L
            var markBytes = 0L
            while (true) {
                delay(200)
                val now = System.nanoTime()
                val bytes = total.get()
                val done = workers.all { it.isCompleted }
                if (bytes == 0L) {
                    if (done || now - begin > 12 * SECOND) break
                    continue
                }
                if (first == 0L) first = now
                rate = if (mark != 0L && bytes > markBytes) (bytes - markBytes) * 1e9f / (now - mark) else bytes * 1e9f / (now - begin)
                if (mark == 0L && now - first >= warmup) {
                    mark = now
                    markBytes = bytes
                }
                window.addLast(now to bytes)
                while (window.size > 1 && now - window[1].first >= SECOND) window.removeFirst()
                val (since, before) = window.first()
                if (now - since >= SECOND) {
                    val sample = (bytes - before) * 1e9f / (now - since)
                    high = maxOf(high, sample)
                    if (mark != 0L && since >= mark) low = minOf(low, sample)
                }
                onProgress(rate, ((now - first).toFloat() / (seconds * SECOND)).coerceIn(0f, 1f), high, if (low < Float.MAX_VALUE) low else -1f)
                if (done || now - first >= seconds * SECOND) break
            }
        } finally {
            active.set(false)
            runCatching { api("/connections", "DELETE") }
        }
        Speed(rate, null, reason, if (high > 0) high else rate, if (low < Float.MAX_VALUE) low else rate)
    }

    private fun pull(web: Web, url: String, total: AtomicLong, active: AtomicBoolean, fail: (String) -> Unit) {
        val buffer = ByteArray(65536)
        var fails = 0
        while (active.get()) {
            var received = false
            var timeout = false
            var con: HttpURLConnection? = null
            try {
                val c = web.open(url, tunnel(), 10000)
                con = c
                val code = c.responseCode
                if (code !in 200..299) {
                    fail("HTTP $code")
                } else if (c.isPage) {
                    fail("Web page, not a file")
                    return
                } else {
                    val input = c.inputStream
                    while (active.get()) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total.addAndGet(read.toLong())
                        received = true
                    }
                }
            } catch (e: Exception) {
                timeout = e is SocketTimeoutException
                if (active.get()) fail(why(e))
            } finally {
                con?.disconnect()
            }
            if (received) {
                fails = 0
            } else {
                if (total.get() == 0L && (timeout || ++fails >= 3)) return
                if (active.get()) Thread.sleep(500)
            }
        }
    }

    suspend fun ip(direct: Boolean): String? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL("https://www.cloudflare.com/cdn-cgi/trace").openConnection(if (direct) Proxy.NO_PROXY else local()) as HttpURLConnection
            c.connectTimeout = 5000
            c.readTimeout = 5000
            c.inputStream.bufferedReader().use { r -> r.readLines().first { it.startsWith("ip=") }.drop(3) }
        }.getOrNull()
    }

    private fun tunnel() = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", proxyPort))

    private fun local() = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", proxyPort))

    private fun api(path: String, method: String = "GET", body: String? = null): String {
        val c = URL("http://127.0.0.1:$apiPort$path").openConnection(Proxy.NO_PROXY) as HttpURLConnection
        c.requestMethod = method
        c.connectTimeout = 2000
        c.readTimeout = 12000
        c.setRequestProperty("Authorization", "Bearer $secret")
        if (body != null) {
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
        }
        return c.inputStream.bufferedReader().use { it.readText() }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun freePort() = ServerSocket(0).use { it.localPort }
}
