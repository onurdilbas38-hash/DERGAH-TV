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

    private var favs: MutableSet<String> = loadSet("favs")
    private var locked: MutableSet<String> = loadSet("locked")
    private var unlocked: MutableSet<String> = loadSet("unlocked")
    private var hiddenCatSet: MutableSet<String> = loadSet("hidden_cats")

    /** Nach einem Import alle Zwischenspeicher neu laden. */
    fun reloadSets() {
        favs = loadSet("favs")
        locked = loadSet("locked")
        unlocked = loadSet("unlocked")
        hiddenCatSet = loadSet("hidden_cats")
        bump()
    }

    fun touch() = bump()

    // ---------- Weitere Einstellungen ----------
    var autostartLast: Boolean
        get() = p.getBoolean("autostart_last", false)
        set(v) {
            p.edit().putBoolean("autostart_last", v).apply(); bump()
        }

    var bootStart: Boolean
        get() = p.getBoolean("boot_start", false)
        set(v) {
            p.edit().putBoolean("boot_start", v).apply(); bump()
        }

    /** 0 = Original, 1 = Strecken, 2 = Zoom */
    var aspect: Int
        get() = p.getInt("aspect", 0)
        set(v) {
            p.edit().putInt("aspect", v).apply(); bump()
        }

    var previewEnabled: Boolean
        get() = p.getBoolean("preview", true)
        set(v) {
            p.edit().putBoolean("preview", v).apply(); bump()
        }

    var expiryWarnDay: String
        get() = p.getString("expiry_warn_day", "") ?: ""
        set(v) {
            p.edit().putString("expiry_warn_day", v).apply()
        }

    fun lastChannel(pid: String): String? = p.getString("last_ch_$pid", null)
    fun setLastChannel(pid: String, id: String) {
        p.edit().putString("last_ch_$pid", id).apply()
    }

    // ---------- Ausgeblendete Kategorien ----------
    fun isHiddenCat(pid: String, c: Category) = "$pid|${c.kind}|${c.id}" in hiddenCatSet
    fun toggleHiddenCat(pid: String, c: Category) {
        val k = "$pid|${c.kind}|${c.id}"
        if (k in hiddenCatSet) hiddenCatSet.remove(k) else hiddenCatSet.add(k)
        saveSet("hidden_cats", hiddenCatSet)
    }

    // ---------- Eigene Senderlisten ----------
    fun lists(pid: String): List<ChannelList> {
        val arr = try {
            JSONArray(p.getString("lists_$pid", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        val out = ArrayList<ChannelList>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val ids = o.optJSONArray("ids") ?: JSONArray()
            out += ChannelList(o.optString("id"), o.optString("name"), (0 until ids.length()).map { ids.optString(it) })
        }
        return out
    }

    private fun saveLists(pid: String, lists: List<ChannelList>) {
        val arr = JSONArray()
        lists.forEach { l ->
            val ids = JSONArray()
            l.ids.forEach { ids.put(it) }
            arr.put(JSONObject().put("id", l.id).put("name", l.name).put("ids", ids))
        }
        p.edit().putString("lists_$pid", arr.toString()).apply()
        bump()
    }

    fun createList(pid: String, name: String): ChannelList {
        val l = ChannelList(newId().take(8), name, emptyList())
        saveLists(pid, lists(pid) + l)
        return l
    }

    fun deleteList(pid: String, listId: String) = saveLists(pid, lists(pid).filter { it.id != listId })

    fun toggleInList(pid: String, listId: String, chId: String) {
        saveLists(pid, lists(pid).map { l ->
            if (l.id != listId) l else if (chId in l.ids) l.copy(ids = l.ids - chId) else l.copy(ids = l.ids + chId)
        })
    }

    fun moveInList(pid: String, listId: String, chId: String, delta: Int) {
        saveLists(pid, lists(pid).map { l ->
            if (l.id != listId) {
                l
            } else {
                val ids = l.ids.toMutableList()
                val i = ids.indexOf(chId)
                val j = i + delta
                if (i >= 0 && j >= 0 && j < ids.size) {
                    ids.removeAt(i); ids.add(j, chId)
                }
                l.copy(ids = ids)
            }
        })
    }

    // ---------- Erinnerungen ----------
    fun reminders(): List<Reminder> {
        val arr = try {
            JSONArray(p.getString("reminders", "[]"))
        } catch (e: Exception) {
            JSONArray()
        }
        val out = ArrayList<Reminder>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += Reminder(o.optString("pid"), o.optString("ch"), o.optString("chName"), o.optString("title"), o.optLong("start"), o.optLong("end"))
        }
        return out
    }

    private fun saveReminders(list: List<Reminder>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(
                JSONObject().put("pid", it.pid).put("ch", it.channelId).put("chName", it.channelName)
                    .put("title", it.title).put("start", it.start).put("end", it.end)
            )
        }
        p.edit().putString("reminders", arr.toString()).apply()
        bump()
    }

    fun hasReminder(pid: String, chId: String, start: Long) =
        reminders().any { it.pid == pid && it.channelId == chId && it.start == start }

    /** Schaltet eine Erinnerung um, Rückgabe: jetzt gesetzt? */
    fun toggleReminder(r: Reminder): Boolean {
        val list = reminders()
        val exists = list.any { it.pid == r.pid && it.channelId == r.channelId && it.start == r.start }
        if (exists) {
            saveReminders(list.filterNot { it.pid == r.pid && it.channelId == r.channelId && it.start == r.start })
        } else {
            saveReminders(list + r)
        }
        return !exists
    }

    fun removeReminder(r: Reminder) =
        saveReminders(reminders().filterNot { it.pid == r.pid && it.channelId == r.channelId && it.start == r.start })

    fun pruneReminders() {
        val now = System.currentTimeMillis()
        val list = reminders()
        val keep = list.filter { it.start > now - 5 * 60_000 }
        if (keep.size != list.size) saveReminders(keep)
    }

    // ---------- Sicherung ----------
    fun exportJson(): String {
        val root = JSONObject()
        root.put("app", "DERGAH TV").put("version", 1)
        val data = JSONObject()
        for ((k, v) in p.all) {
            val e = JSONObject()
            when (v) {
                is String -> e.put("t", "s").put("v", v)
                is Boolean -> e.put("t", "b").put("v", v)
                is Int -> e.put("t", "i").put("v", v)
                is Long -> e.put("t", "l").put("v", v)
                is Float -> e.put("t", "f").put("v", v.toDouble())
                is Set<*> -> {
                    val a = JSONArray()
                    v.forEach { a.put(it.toString()) }
                    e.put("t", "set").put("v", a)
                }
                else -> continue
            }
            data.put(k, e)
        }
        root.put("data", data)
        return root.toString(2)
    }

    /** Ersetzt alle Einstellungen durch die Sicherung. Wirft eine Exception bei ungültiger Datei. */
    fun importJson(text: String) {
        val root = JSONObject(text)
        if (root.optString("app") != "DERGAH TV") throw IllegalArgumentException("Keine DERGAH-TV-Sicherung")
        val data = root.getJSONObject("data")
        val ed = p.edit().clear()
        val keys = data.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val e = data.optJSONObject(k) ?: continue
            when (e.optString("t")) {
                "s" -> ed.putString(k, e.optString("v"))
                "b" -> ed.putBoolean(k, e.optBoolean("v"))
                "i" -> ed.putInt(k, e.optInt("v"))
                "l" -> ed.putLong(k, e.optLong("v"))
                "f" -> ed.putFloat(k, e.optDouble("v").toFloat())
                "set" -> {
                    val a = e.optJSONArray("v") ?: JSONArray()
                    ed.putStringSet(k, (0 until a.length()).map { a.optString(it) }.toHashSet())
                }
            }
        }
        ed.commit()
        reloadSets()
    }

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
