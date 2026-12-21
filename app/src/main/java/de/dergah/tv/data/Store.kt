package de.dergah.tv.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Lokale Einstellungen: Profile, Favoriten, Verlauf, Fortsetzen, PIN, Sperren. */
class Store(ctx: Context) {
    private val p = ctx.getSharedPreferences("dergah_tv", Context.MODE_PRIVATE)

    /** Wird bei jeder Änderung erhöht, damit Compose neu zeichnet. */
    var version by mutableIntStateOf(0)
        private set

    private fun bump() {
        version++
    }

    var lang: String
        get() = p.getString("lang", "de") ?: "de"
        set(v) {
            p.edit().putString("lang", v).apply()
            bump()
        }

    var pin: String
        get() = p.getString("pin", "0000") ?: "0000"
        set(v) {
            p.edit().putString("pin", v).apply()
        }

    var liveFormat: String
        get() = p.getString("live_format", "ts") ?: "ts"
        set(v) {
            p.edit().putString("live_format", v).apply()
            bump()
        }

    var activeProfileId: String?
        get() = p.getString("active_profile", null)
        set(v) {
            p.edit().putString("active_profile", v).apply()
        }

    fun newId(): String = UUID.randomUUID().toString()

    // ---------- Profile ----------
    fun profiles(): List<Profile> {
        val arr = try {
            JSONArray(p.getString("profiles", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        val out = ArrayList<Profile>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += Profile(
                id = o.optString("id"),
                name = o.optString("name"),
                type = if (o.optString("type") == "M3U") ProfileType.M3U else ProfileType.XTREAM,
                server = o.optString("server"),
                username = o.optString("username"),
                password = o.optString("password"),
                m3uUrl = o.optString("m3u"),
                epgUrl = o.optString("epg"),
            )
        }
        return out
    }

    private fun writeProfiles(list: List<Profile>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject()
                    .put("id", it.id).put("name", it.name).put("type", it.type.name)
                    .put("server", it.server).put("username", it.username).put("password", it.password)
                    .put("m3u", it.m3uUrl).put("epg", it.epgUrl)
            )
        }
        p.edit().putString("profiles", arr.toString()).apply()
        bump()
    }

    fun saveProfile(pr: Profile) {
        val list = profiles().toMutableList()
        val i = list.indexOfFirst { it.id == pr.id }
        if (i >= 0) list[i] = pr else list += pr
        writeProfiles(list)
    }

    fun deleteProfile(id: String) {
        writeProfiles(profiles().filter { it.id != id })
        if (activeProfileId == id) activeProfileId = null
    }

    // ---------- Sets ----------
    private fun loadSet(key: String): MutableSet<String> = HashSet(p.getStringSet(key, emptySet()) ?: emptySet())
    private fun saveSet(key: String, set: Set<String>) {
        p.edit().putStringSet(key, HashSet(set)).apply()
        bump()
    }

    private val favs: MutableSet<String> by lazy { loadSet("favs") }
    private val locked: MutableSet<String> by lazy { loadSet("locked") }
    private val unlocked: MutableSet<String> by lazy { loadSet("unlocked") }

    // ---------- Favoriten ----------
    private fun favKey(pid: String, kind: Kind, id: String) = "$pid|$kind|$id"
    fun isFav(pid: String, kind: Kind, id: String) = favKey(pid, kind, id) in favs
    fun toggleFav(pid: String, kind: Kind, id: String): Boolean {
        val k = favKey(pid, kind, id)
        val now = if (k in favs) {
            favs.remove(k); false
        } else {
            favs.add(k); true
        }
        saveSet("favs", favs)
        return now
    }

    fun favIds(pid: String, kind: Kind): Set<String> {
        val prefix = "$pid|$kind|"
        return favs.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }.toHashSet()
    }

    // ---------- Jugendschutz ----------
    private val adultRe = Regex("(?i)(adult|xxx|\\+18|18\\+|porn|erotik|erotic|yeti[sş]kin|for adults)")

    private fun lockKey(pid: String, c: Category) = "$pid|${c.kind}|${c.id}"
    fun isLocked(pid: String, c: Category): Boolean {
        val k = lockKey(pid, c)
        if (k in locked) return true
        if (k in unlocked) return false
        return adultRe.containsMatchIn(c.name)
    }

    fun toggleLock(pid: String, c: Category) {
        val k = lockKey(pid, c)
        if (isLocked(pid, c)) {
            locked.remove(k); unlocked.add(k)
        } else {
            unlocked.remove(k); locked.add(k)
        }
        p.edit().putStringSet("locked", HashSet(locked)).putStringSet("unlocked", HashSet(unlocked)).apply()
        bump()
    }

    // ---------- Zuletzt gesehen ----------
    fun recentChannels(pid: String): List<String> {
        val arr = try {
            JSONArray(p.getString("recent_$pid", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
    }

    fun addRecentChannel(pid: String, id: String) {
        val list = recentChannels(pid).toMutableList()
        list.remove(id)
        list.add(0, id)
        val arr = JSONArray()
        list.take(20).forEach { arr.put(it) }
        p.edit().putString("recent_$pid", arr.toString()).apply()
        bump()
    }

    // ---------- Weiterschauen ----------
    private fun resumeObj(pid: String): JSONObject = try {
        JSONObject(p.getString("resume_$pid", "{}") ?: "{}")
    } catch (e: Exception) {
        JSONObject()
    }

    private fun toEntry(o: JSONObject) = ResumeEntry(
        kind = o.optString("kind"), id = o.optString("id"), title = o.optString("title"),
        subtitle = o.optString("subtitle"), poster = o.optString("poster"), ext = o.optString("ext"),
        seriesId = o.optString("seriesId"), pos = o.optLong("pos"), dur = o.optLong("dur"),
        updated = o.optLong("updated"),
    )

    fun resume(pid: String, kind: String, id: String): ResumeEntry? =
        resumeObj(pid).optJSONObject("$kind|$id")?.let { toEntry(it) }

    fun resumeList(pid: String): List<ResumeEntry> {
        val o = resumeObj(pid)
        val out = ArrayList<ResumeEntry>()
        o.keys().forEach { k -> o.optJSONObject(k)?.let { out += toEntry(it) } }
        return out.sortedByDescending { it.updated }
    }

    fun saveResume(pid: String, e: ResumeEntry) {
        val o = resumeObj(pid)
        o.put(
            "${e.kind}|${e.id}",
            JSONObject().put("kind", e.kind).put("id", e.id).put("title", e.title).put("subtitle", e.subtitle)
                .put("poster", e.poster).put("ext", e.ext).put("seriesId", e.seriesId).put("pos", e.pos)
                .put("dur", e.dur).put("updated", e.updated)
        )
        // Nur die letzten 60 Einträge behalten
        val keys = ArrayList<String>()
        o.keys().forEach { keys += it }
        if (keys.size > 60) {
            keys.sortedBy { o.optJSONObject(it)?.optLong("updated") ?: 0L }.take(keys.size - 60).forEach { o.remove(it) }
        }
        p.edit().putString("resume_$pid", o.toString()).apply()
        bump()
    }

    fun removeResume(pid: String, kind: String, id: String) {
        val o = resumeObj(pid)
        o.remove("$kind|$id")
        p.edit().putString("resume_$pid", o.toString()).apply()
        bump()
    }

    fun clearHistory(pid: String) {
        p.edit().remove("resume_$pid").remove("recent_$pid").apply()
        bump()
    }
}
