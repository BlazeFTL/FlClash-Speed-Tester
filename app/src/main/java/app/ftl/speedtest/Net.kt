package app.ftl.speedtest

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.SSLException

data class Agent(val name: String, val value: String)
data class Check(val ok: Boolean, val text: String, val ms: Long = Long.MAX_VALUE)

private const val CHROME = "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/159.0.0.0"

val AGENTS = listOf(
    Agent("Chrome (Android)", "Mozilla/5.0 (Linux; Android 10; K) $CHROME Mobile Safari/537.36"),
    Agent("Chrome (Windows)", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) $CHROME Safari/537.36"),
    Agent("Firefox (Android)", "Mozilla/5.0 (Android 10; Mobile; rv:159.0) Gecko/159.0 Firefox/159.0"),
    Agent("Firefox (Windows)", "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:159.0) Gecko/20100101 Firefox/159.0"),
    Agent("Safari (iPhone)", "Mozilla/5.0 (iPhone; CPU iPhone OS 18_7 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Mobile/15E148 Safari/604.1"),
    Agent("curl", "curl/8.10.1")
)

fun readAgents(text: String): List<Agent> = runCatching {
    val list = JSONArray(text)
    (0 until list.length()).map {
        val o = list.getJSONObject(it)
        Agent(o.getString("name"), o.getString("value"))
    }
}.getOrDefault(emptyList())

fun writeAgents(list: List<Agent>) = JSONArray(list.map { JSONObject().put("name", it.name).put("value", it.value) }).toString()

fun why(e: Exception) = when (e) {
    is SocketTimeoutException -> "Timeout"
    is UnknownHostException -> "DNS error"
    is SSLException -> "TLS error"
    else -> "Unreachable"
}

val HttpURLConnection.isPage get() = contentType?.startsWith("text/html", true) == true

class Web(private val agent: String) {
    private val cookies = ConcurrentHashMap<String, ConcurrentHashMap<String, String>>()

    fun open(link: String, proxy: Proxy, timeout: Int): HttpURLConnection {
        var url = URL(link)
        val origin = url.authority
        val referer = "${url.protocol}://$origin/"
        repeat(10) {
            val c = url.openConnection(proxy) as HttpURLConnection
            try {
                c.connectTimeout = timeout
                c.readTimeout = timeout
                c.instanceFollowRedirects = false
                headers(c, referer, url.authority == origin)
                cookies[url.host]?.let { jar -> c.setRequestProperty("Cookie", jar.entries.joinToString("; ") { "${it.key}=${it.value}" }) }
                val code = c.responseCode
                c.headerFields.filterKeys { it.equals("Set-Cookie", true) }.values.flatten().forEach { line ->
                    val pair = line.substringBefore(';')
                    if ('=' in pair) cookies.getOrPut(url.host) { ConcurrentHashMap() }[pair.substringBefore('=').trim()] = pair.substringAfter('=').trim()
                }
                val next = if (code in 300..399) c.getHeaderField("Location") else null
                if (next == null) return c
                c.disconnect()
                url = URL(url, next)
            } catch (e: Exception) {
                c.disconnect()
                throw e
            }
        }
        throw IOException("Too many redirects")
    }

    private fun headers(c: HttpURLConnection, referer: String, same: Boolean) {
        c.setRequestProperty("User-Agent", agent)
        c.setRequestProperty("Accept-Encoding", "identity")
        if (!agent.startsWith("Mozilla/")) {
            c.setRequestProperty("Accept", "*/*")
            return
        }
        c.setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
        c.setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        c.setRequestProperty("Referer", referer)
        c.setRequestProperty("Upgrade-Insecure-Requests", "1")
        c.setRequestProperty("Sec-Fetch-Dest", "document")
        c.setRequestProperty("Sec-Fetch-Mode", "navigate")
        c.setRequestProperty("Sec-Fetch-Site", if (same) "same-origin" else "cross-site")
        c.setRequestProperty("Sec-Fetch-User", "?1")
        val version = Regex("Chrome/(\\d+)").find(agent)?.groupValues?.get(1) ?: return
        val platform = when {
            "Android" in agent -> "Android"
            "Windows" in agent -> "Windows"
            "Mac OS" in agent -> "macOS"
            else -> "Linux"
        }
        c.setRequestProperty("sec-ch-ua", "\"Chromium\";v=\"$version\", \"Google Chrome\";v=\"$version\", \"Not=A?Brand\";v=\"99\"")
        c.setRequestProperty("sec-ch-ua-mobile", if ("Mobile" in agent) "?1" else "?0")
        c.setRequestProperty("sec-ch-ua-platform", "\"$platform\"")
    }

    fun probe(link: String): Check = try {
        val start = System.nanoTime()
        val c = open(link, Proxy.NO_PROXY, 10000)
        try {
            val code = c.responseCode
            when {
                code !in 200..299 -> Check(false, "HTTP $code")
                c.isPage -> Check(false, "Web page")
                c.inputStream.use { it.read(ByteArray(8192)) } <= 0 -> Check(false, "Empty")
                else -> {
                    val ms = (System.nanoTime() - start) / 1_000_000
                    Check(true, "OK $ms ms", ms)
                }
            }
        } finally {
            c.disconnect()
        }
    } catch (e: Exception) {
        Check(false, why(e))
    }
}
