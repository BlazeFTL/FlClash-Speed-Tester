package app.ftl.speedtest

import android.app.Application
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val PING_TTL = 3_600_000L
private const val AUTO_KEEP = 3

data class Ping(val delay: Int, val time: Long)
data class Mark(val name: String, val speed: Float, val ip: String?, val source: String?, val error: String?, val time: Long, val high: Float = speed, val low: Float = speed)
data class Range(val high: Float, val low: Float)
data class Run(val time: Long, val saved: Boolean, val marks: Map<String, Mark>)
data class Results(val ping: Map<String, Ping> = emptyMap(), val speed: Map<String, Mark> = emptyMap(), val history: List<Run> = emptyList(), val range: Map<String, Range> = emptyMap()) {
    fun add(key: String, mark: Mark): Results {
        if (mark.speed <= 0) return copy(speed = speed + (key to mark))
        val old = range[key]
        val next = Range(maxOf(mark.high, old?.high ?: mark.high), minOf(mark.low, old?.low ?: mark.low))
        return copy(speed = speed + (key to mark), range = range + (key to next))
    }

    fun fresh(now: Long = System.currentTimeMillis()) = copy(ping = ping.filterValues { now - it.time < PING_TTL })

    fun record(run: Run) = copy(history = trim(listOf(run) + history.filter { it.time != run.time }))

    private fun trim(list: List<Run>): List<Run> {
        var auto = 0
        return list.filter { it.saved || ++auto <= AUTO_KEEP }
    }
}

val Node.key get() = "$provider\n$name"

fun age(time: Long, now: Long = System.currentTimeMillis()): String {
    val m = (now - time).coerceAtLeast(0) / 60000
    return when {
        m < 1 -> "just now"
        m < 60 -> "${m}m ago"
        m < 1440 -> "${m / 60}h ${m % 60}m ago"
        else -> "${m / 1440}d ${m % 1440 / 60}h ago"
    }
}

fun stamp(time: Long): String = SimpleDateFormat("dd MMM yyyy, h:mm a", Locale.getDefault()).format(Date(time))

class ResultStore(app: Application) {
    private val dir = File(app.filesDir, "results").apply { mkdirs() }

    fun delete(id: String) {
        File(dir, id).delete()
    }

    fun read(id: String): Results = runCatching {
        val o = JSONObject(File(dir, id).readText())
        val ping = o.getJSONObject("ping")
        val history = o.getJSONArray("history")
        val range = o.optJSONObject("range") ?: JSONObject()
        Results(
            ping.keys().asSequence().associateWith { k -> ping.getJSONObject(k).run { Ping(getInt("d"), getLong("t")) } },
            marks(o.getJSONObject("speed")),
            List(history.length()) { i -> history.getJSONObject(i).run { Run(getLong("t"), getBoolean("saved"), marks(getJSONObject("marks"))) } },
            range.keys().asSequence().associateWith { k -> range.getJSONObject(k).run { Range(getDouble("h").toFloat(), getDouble("l").toFloat()) } }
        ).fresh()
    }.getOrDefault(Results())

    fun write(id: String, data: Results) {
        val ping = JSONObject()
        data.ping.forEach { (k, v) -> ping.put(k, JSONObject().put("d", v.delay).put("t", v.time)) }
        val history = JSONArray()
        data.history.forEach { history.put(JSONObject().put("t", it.time).put("saved", it.saved).put("marks", json(it.marks))) }
        val range = JSONObject()
        data.range.forEach { (k, v) -> range.put(k, JSONObject().put("h", v.high.toDouble()).put("l", v.low.toDouble())) }
        val temp = File(dir, "$id.tmp")
        temp.writeText(JSONObject().put("ping", ping).put("speed", json(data.speed)).put("history", history).put("range", range).toString())
        temp.renameTo(File(dir, id))
    }

    private fun json(map: Map<String, Mark>) = JSONObject().also { o ->
        map.forEach { (k, v) ->
            o.put(k, JSONObject().put("n", v.name).put("s", v.speed.toDouble()).put("ip", v.ip).put("src", v.source).put("err", v.error).put("t", v.time).put("h", v.high.toDouble()).put("l", v.low.toDouble()))
        }
    }

    private fun marks(o: JSONObject) = o.keys().asSequence().associateWith { k ->
        o.getJSONObject(k).run {
            val s = getDouble("s")
            Mark(getString("n"), s.toFloat(), text("ip"), text("src"), text("err"), getLong("t"), optDouble("h", s).toFloat(), optDouble("l", s).toFloat())
        }
    }

    private fun JSONObject.text(name: String) = if (has(name)) getString(name) else null
}
