package app.ftl.speedtest

import android.content.Context
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.yaml.snakeyaml.DumperOptions
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import org.yaml.snakeyaml.nodes.Tag
import org.yaml.snakeyaml.representer.Representer
import org.yaml.snakeyaml.resolver.Resolver
import java.net.HttpURLConnection
import java.net.URL
import java.util.regex.Pattern
import kotlin.coroutines.resume

data class Script(val name: String, val code: String, val on: Boolean = true, val url: String = "", val updated: Long = 0L)

fun readScripts(text: String): List<Script> = runCatching {
    val a = JSONArray(text)
    List(a.length()) { a.getJSONObject(it).run { Script(getString("name"), getString("code"), getBoolean("on"), optString("url"), optLong("updated")) } }
}.getOrDefault(emptyList())

fun writeScripts(list: List<Script>): String =
    JSONArray(list.map { JSONObject().put("name", it.name).put("code", it.code).put("on", it.on).put("url", it.url).put("updated", it.updated) }).toString()

suspend fun fetch(url: String): String = withContext(Dispatchers.IO) {
    val c = URL(url).openConnection() as HttpURLConnection
    c.connectTimeout = 10000
    c.readTimeout = 15000
    c.setRequestProperty("User-Agent", "clash.meta")
    c.inputStream.bufferedReader().use { it.readText() }
}

suspend fun download(text: String): String {
    val t = text.removePrefix("\uFEFF").trim()
    if (!t.startsWith("http") || '\n' in t) return t
    return runCatching { fetch(t) }.getOrDefault(t)
}

suspend fun runScripts(context: Context, original: String, body: String, scripts: List<Script>): String {
    if (scripts.isEmpty()) return original
    val config = withContext(Dispatchers.Default) { parse(body)?.let { json(it).toString() } } ?: return original
    val list = JSONArray(scripts.map { JSONArray().put(it.name).put(it.code) })
    val js = """(function(c, list) {
var name = "";
try {
    list.forEach(function(s) {
        name = s[0];
        c = new Function(s[1] + "\n;return main")()(c) || c;
    });
    var p = c["proxy-providers"];
    return "+" + (!c.proxies && p ? "proxy-providers: " + JSON.stringify(p) : JSON.stringify(c));
} catch (e) {
    return "-" + name + ": " + e.message;
}
})($config, $list)"""
    val result = JSONTokener(evaluate(context, js)).nextValue() as? String ?: error("Script failed")
    if (result.startsWith("-")) error("Script " + result.drop(1))
    return result.drop(1)
}

private suspend fun evaluate(context: Context, js: String): String = withContext(Dispatchers.Main) {
    val web = WebView(context)
    try {
        web.settings.javaScriptEnabled = true
        web.settings.blockNetworkLoads = true
        withTimeoutOrNull(10000) {
            suspendCancellableCoroutine<String> { done ->
                web.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView, url: String) {
                        view.evaluateJavascript(js) { if (done.isActive) done.resume(it) }
                    }

                    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                        if (done.isActive) done.resume("null")
                        return true
                    }
                }
                web.loadData("<html></html>", "text/html", null)
            }
        } ?: error("Script timed out")
    } finally {
        web.destroy()
    }
}

private class PlainResolver : Resolver() {
    override fun addImplicitResolvers() {
        addImplicitResolver(Tag.BOOL, Pattern.compile("^(?:true|True|TRUE|false|False|FALSE)$"), "tTfF")
        addImplicitResolver(Tag.INT, Pattern.compile("^(?:0|-?[1-9][0-9]{0,14})$"), "-0123456789")
        addImplicitResolver(Tag.MERGE, Pattern.compile("^(?:<<)$"), "<")
        addImplicitResolver(Tag.NULL, Pattern.compile("^(?:~|null|Null|NULL)$"), "~nN")
        addImplicitResolver(Tag.NULL, Pattern.compile("^$"), null)
    }
}

private fun parse(text: String): Map<*, *>? = runCatching {
    val load = LoaderOptions().apply {
        maxAliasesForCollections = 1000
        codePointLimit = 20_000_000
    }
    val dump = DumperOptions()
    Yaml(SafeConstructor(load), Representer(dump), dump, load, PlainResolver()).load<Any?>(text) as? Map<*, *>
}.getOrNull()

private fun json(value: Any?): Any = when (value) {
    null -> JSONObject.NULL
    is Map<*, *> -> JSONObject().apply { value.forEach { put(it.key.toString(), json(it.value)) } }
    is List<*> -> JSONArray().apply { value.forEach { put(json(it)) } }
    else -> value
}
