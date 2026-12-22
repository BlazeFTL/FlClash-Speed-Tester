package app.ftl.speedtest

import android.app.Application
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class Profile(val id: String, val name: String, val url: String = "", val updated: Long = System.currentTimeMillis())

class ProfileStore(app: Application) {
    private val prefs = app.getSharedPreferences("settings", 0)
    private val dir = File(app.filesDir, "profiles").apply { mkdirs() }

    fun file(id: String) = File(dir, id)

    fun read(): List<Profile> = runCatching {
        val a = JSONArray(prefs.getString("profiles", "[]")!!)
        List(a.length()) { a.getJSONObject(it).run { Profile(getString("id"), getString("name"), getString("url"), getLong("updated")) } }
    }.getOrDefault(emptyList())

    fun write(list: List<Profile>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("url", it.url).put("updated", it.updated)) }
        prefs.edit().putString("profiles", a.toString()).apply()
    }

    fun create(name: String, text: String, url: String): Profile {
        val profile = Profile(UUID.randomUUID().toString(), name, url)
        file(profile.id).writeText(text)
        return profile
    }
}
