package app.ftl.speedtest

import android.content.Context
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.File
import java.net.*
import java.util.UUID

data class Node(val name: String, val type: String, val provider: String, val delay: Int? = null, val speed: Float? = null, val ip: String? = null)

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

    suspend fun speed(n: Node, url: String, seconds: Int, onProgress: (Float) -> Unit): Float = withContext(Dispatchers.IO) {
        var c: HttpURLConnection? = null
        var bytes = 0L
        var start = 0L
        try {
            api("/proxies/$GROUP", "PUT", JSONObject().put("name", n.name).toString())
            api("/connections", "DELETE")
            val con = URL(url).openConnection(local()) as HttpURLConnection
            c = con
            con.connectTimeout = 8000
            con.readTimeout = 8000
            con.setRequestProperty("User-Agent", "Mozilla/5.0")
            con.setRequestProperty("Accept-Encoding", "identity")
            con.setRequestProperty("Connection", "close")
            check(con.responseCode in 200..299)
            val input = con.inputStream
            val buffer = ByteArray(65536)
            start = System.nanoTime()
            var last = start
            while (true) {
                ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                bytes += read
                val now = System.nanoTime()
                if (now - start >= seconds * 1_000_000_000L) break
                if (now - last > 300_000_000L) {
                    last = now
                    onProgress(bytes * 1e9f / (now - start))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        } finally {
            c?.disconnect()
        }
        if (bytes > 0) bytes * 1e9f / (System.nanoTime() - start) else -1f
    }

    suspend fun ip(direct: Boolean): String? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL("https://www.cloudflare.com/cdn-cgi/trace").openConnection(if (direct) Proxy.NO_PROXY else local()) as HttpURLConnection
            c.connectTimeout = 5000
            c.readTimeout = 5000
            c.inputStream.bufferedReader().use { r -> r.readLines().first { it.startsWith("ip=") }.drop(3) }
        }.getOrNull()
    }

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
