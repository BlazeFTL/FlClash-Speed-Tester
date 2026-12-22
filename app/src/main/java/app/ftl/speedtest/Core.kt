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

    suspend fun speed(n: Node, urls: List<String>, seconds: Int, connections: Int, onServer: (String?) -> Unit, onProgress: (Float, Float, Float, Float) -> Unit): Speed = withContext(Dispatchers.IO) {
        runCatching {
            api("/proxies/$GROUP", "PUT", JSONObject().put("name", n.name).toString())
            api("/connections", "DELETE")
        }.onFailure { return@withContext Speed(-1f, null, "Cannot select proxy") }
        var reason = "No links set"
        for (url in urls) {
            val host = runCatching { URL(url).host }.getOrNull()
            onServer(host)
            val result = measure(url, seconds, connections, onProgress)
            if (result.rate > 0) return@withContext result.copy(source = host, error = null)
            reason = "${result.error} on all links"
        }
        Speed(-1f, null, reason)
    }

    private suspend fun measure(url: String, seconds: Int, connections: Int, onProgress: (Float, Float, Float, Float) -> Unit): Speed = coroutineScope {
        val total = AtomicLong()
        val active = AtomicBoolean(true)
        var reason = "Timeout"
        val workers = List(connections) { launch(Dispatchers.IO) { pull(url, total, active) { reason = it } } }
        var rate = -1f
        var high = 0f
        var low = Float.MAX_VALUE
        val warmup = minOf(3 * SECOND, seconds * SECOND / 4)
        try {
            val begin = System.nanoTime()
            var first = 0L
            var mark = 0L
            var markBytes = 0L
            var last = 0L
            var lastBytes = 0L
            while (true) {
                delay(200)
                val now = System.nanoTime()
                val bytes = total.get()
                val done = workers.all { it.isCompleted }
                if (bytes == 0L) {
                    if (done || now - begin > 10 * SECOND) break
                    continue
                }
                if (first == 0L) first = now
                rate = if (mark != 0L) (bytes - markBytes) * 1e9f / (now - mark) else bytes * 1e9f / (now - begin)
                if (mark == 0L && now - first >= warmup) {
                    mark = now
                    markBytes = bytes
                    last = now
                    lastBytes = bytes
                } else if (mark != 0L && now - last >= SECOND) {
                    val sample = (bytes - lastBytes) * 1e9f / (now - last)
                    high = maxOf(high, sample)
                    low = minOf(low, sample)
                    last = now
                    lastBytes = bytes
                }
                onProgress(rate, ((now - first).toFloat() / (seconds * SECOND)).coerceIn(0f, 1f), high, if (high > 0) low else 0f)
                if (done || now - first >= seconds * SECOND) break
            }
        } finally {
            active.set(false)
            runCatching { api("/connections", "DELETE") }
        }
        Speed(rate, null, reason, if (high > 0) high else rate, if (high > 0) low else rate)
    }

    private fun pull(url: String, total: AtomicLong, active: AtomicBoolean, fail: (String) -> Unit) {
        val buffer = ByteArray(65536)
        var received = true
        while (active.get() && received) {
            received = false
            var con: HttpURLConnection? = null
            try {
                val c = URL(url).openConnection(tunnel()) as HttpURLConnection
                con = c
                c.connectTimeout = 8000
                c.readTimeout = 8000
                c.setRequestProperty("User-Agent", "Mozilla/5.0")
                c.setRequestProperty("Accept-Encoding", "identity")
                c.setRequestProperty("Connection", "close")
                val code = c.responseCode
                if (code !in 200..299) {
                    fail("HTTP $code")
                    return
                }
                val input = c.inputStream
                while (active.get()) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    total.addAndGet(read.toLong())
                    received = true
                }
            } catch (e: Exception) {
                fail(if (e is SocketTimeoutException) "Timeout" else "Unreachable")
            } finally {
                con?.disconnect()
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
