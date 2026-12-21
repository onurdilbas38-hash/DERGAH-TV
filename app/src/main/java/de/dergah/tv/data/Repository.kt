package de.dergah.tv.data

import android.util.Base64
import android.util.Xml
import de.dergah.tv.i18n.L
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.BufferedInputStream
import java.io.File
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

/** Liefert einen JSON-Wert als String, "" für null/fehlend. */
fun JSONObject.s(k: String): String {
    val v = opt(k)
    return if (v == null || v == JSONObject.NULL) "" else v.toString().trim()
}

class Repository(val profile: Profile, private val store: Store, private val dataDir: File) {

    companion object {
        const val UA = "DERGAH TV/1.0 (Linux; Android TV)"
        val http: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(90, TimeUnit.SECONDS)
                .followRedirects(true)
                .followSslRedirects(true)
                .retryOnConnectionFailure(true)
                .build()
        }
    }

    val isXtream: Boolean get() = profile.type == ProfileType.XTREAM

    var liveCats: List<Category> = emptyList(); private set
    var movieCats: List<Category> = emptyList(); private set
    var seriesCats: List<Category> = emptyList(); private set
    var channels: List<Channel> = emptyList(); private set
    var movies: List<Movie> = emptyList(); private set
    var series: List<Series> = emptyList(); private set
    var channelMap: Map<String, Channel> = emptyMap(); private set
    var movieMap: Map<String, Movie> = emptyMap(); private set
    var seriesMap: Map<String, Series> = emptyMap(); private set
    var account: AccountInfo? = null; private set
    private var catMap: Map<String, Category> = emptyMap()
    private var m3uEpgUrl = ""

    /** Wird erhöht, sobald der komplette EPG (XMLTV) geladen ist. */
    var xmltvVersion by mutableIntStateOf(0)
        private set
    private val fullCache = HashMap<String, Pair<Long, List<EpgEntry>>>()

    @Volatile private var xmltv: Map<String, List<EpgEntry>> = emptyMap()
    @Volatile private var xmltvNames: Map<String, String> = emptyMap()
    private val epgCache = HashMap<String, Pair<Long, List<EpgEntry>>>()

    // ---------------- URLs ----------------
    val base: String
        get() {
            var s = profile.server.trim().trimEnd('/')
            if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "http://$s"
            return s
        }
    private val u: String get() = profile.username.trim()
    private val pw: String get() = profile.password.trim()
    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun api(action: String?, extra: String = ""): String = buildString {
        append(base).append("/player_api.php?username=").append(enc(u)).append("&password=").append(enc(pw))
        if (action != null) append("&action=").append(action)
        append(extra)
    }

    fun liveUrl(ch: Channel): String =
        if (!isXtream) ch.directUrl else "$base/live/$u/$pw/${ch.id}.${store.liveFormat}"

    fun movieUrl(id: String, ext: String): String {
        movieMap[id]?.let { if (it.directUrl.isNotBlank()) return it.directUrl }
        return "$base/movie/$u/$pw/$id.${ext.ifBlank { "mp4" }}"
    }

    fun episodeUrl(id: String, ext: String): String = "$base/series/$u/$pw/$id.${ext.ifBlank { "mp4" }}"

    fun catchupUrl(ch: Channel, e: EpgEntry): String {
        val dur = ((e.end - e.start) / 60000).coerceAtLeast(1)
        val start = if (e.startRaw.length >= 16) {
            e.startRaw.substring(0, 10) + ":" + e.startRaw.substring(11, 16).replace(':', '-')
        } else {
            SimpleDateFormat("yyyy-MM-dd:HH-mm", Locale.US).format(Date(e.start))
        }
        return "$base/timeshift/$u/$pw/$dur/$start/${ch.id}.ts"
    }

    // ---------------- HTTP ----------------
    private suspend fun open(url: String): Response = withContext(Dispatchers.IO) {
        val r = http.newCall(Request.Builder().url(url).header("User-Agent", UA).build()).execute()
        if (!r.isSuccessful) {
            val code = r.code
            r.close()
            throw IOException("HTTP $code")
        }
        r
    }

    suspend fun getText(url: String): String = withContext(Dispatchers.IO) {
        open(url).use { it.body?.string() ?: "" }
    }

    // ---------------- Zwischenspeicher ----------------
    private fun cacheFile(name: String): File {
        val dir = File(dataDir, "content")
        dir.mkdirs()
        return File(dir, "${profile.id}_$name.txt")
    }

    private var fresh = true

    /** Lädt aus dem Zwischenspeicher (falls erlaubt), sonst aus dem Netz und speichert. */
    private suspend fun fetch(name: String, url: String): String {
        val f = cacheFile(name)
        if (!fresh && f.exists()) {
            return withContext(Dispatchers.IO) { f.readText() }
        }
        val t = getText(url)
        withContext(Dispatchers.IO) { runCatching { f.writeText(t) } }
        return t
    }

    fun hasCache(): Boolean = cacheFile(if (isXtream) "live_streams" else "playlist").exists()

    fun cacheAgeMs(): Long {
        val f = cacheFile(if (isXtream) "live_streams" else "playlist")
        return if (f.exists()) System.currentTimeMillis() - f.lastModified() else Long.MAX_VALUE
    }

    // ---------------- Laden ----------------
    suspend fun load(progress: (String) -> Unit, useCache: Boolean = false) {
        fresh = !useCache
        if (isXtream) loadXtream(progress) else loadM3u(progress)
        // Doppelte IDs entfernen (manche Anbieter liefern Einträge mehrfach)
        liveCats = liveCats.distinctBy { it.id }
        movieCats = movieCats.distinctBy { it.id }
        seriesCats = seriesCats.distinctBy { it.id }
        channels = channels.filter { it.id.isNotBlank() }.distinctBy { it.id }
        movies = movies.filter { it.id.isNotBlank() }.distinctBy { it.id }
        series = series.filter { it.id.isNotBlank() }.distinctBy { it.id }
        val cm = HashMap<String, Category>()
        (liveCats + movieCats + seriesCats).forEach { cm["${it.kind}|${it.id}"] = it }
        catMap = cm
        channelMap = channels.associateBy { it.id }
        movieMap = movies.associateBy { it.id }
        seriesMap = series.associateBy { it.id }
    }

    fun cats(kind: Kind): List<Category> = when (kind) {
        Kind.LIVE -> liveCats
        Kind.MOVIE -> movieCats
        Kind.SERIES -> seriesCats
    }

    fun cat(kind: Kind, id: String): Category? = catMap["$kind|$id"]

    private fun arrOf(txt: String): JSONArray? = try {
        JSONArray(txt)
    } catch (e: Exception) {
        null
    }

    private suspend fun loadXtream(progress: (String) -> Unit) {
        progress(L.t("load_login"))
        val authTxt = fetch("auth", api(null))
        val auth = try {
            JSONObject(authTxt)
        } catch (e: Exception) {
            throw IOException(L.t("err_server"))
        }
        val ui = auth.optJSONObject("user_info") ?: throw IOException(L.t("err_auth"))
        if (ui.s("auth") == "0") throw IOException(L.t("err_auth"))
        account = AccountInfo(
            status = ui.s("status"),
            expiry = ui.s("exp_date").toLongOrNull()?.let { it * 1000 },
            maxConnections = ui.s("max_connections"),
            activeConnections = ui.s("active_cons"),
        )

        progress(L.t("load_live"))
        val lc = fetch("live_cats", api("get_live_categories"))
        val ls = fetch("live_streams", api("get_live_streams"))
        withContext(Dispatchers.Default) {
            liveCats = parseCats(lc, Kind.LIVE)
            channels = parseChannels(ls)
        }

        progress(L.t("load_movies"))
        val mc = fetch("vod_cats", api("get_vod_categories"))
        val ms = fetch("vod_streams", api("get_vod_streams"))
        withContext(Dispatchers.Default) {
            movieCats = parseCats(mc, Kind.MOVIE)
            movies = parseMovies(ms)
        }

        progress(L.t("load_series"))
        val sc = fetch("series_cats", api("get_series_categories"))
        val ss = fetch("series", api("get_series"))
        withContext(Dispatchers.Default) {
            seriesCats = parseCats(sc, Kind.SERIES)
            series = parseSeries(ss)
        }
    }

    private fun parseCats(txt: String, kind: Kind): List<Category> {
        val arr = arrOf(txt) ?: return emptyList()
        val out = ArrayList<Category>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += Category(o.s("category_id"), o.s("category_name"), kind)
        }
        return out
    }

    private fun parseChannels(txt: String): List<Channel> {
        val arr = arrOf(txt) ?: return emptyList()
        val out = ArrayList<Channel>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += Channel(
                id = o.s("stream_id"),
                num = o.s("num").toIntOrNull() ?: (i + 1),
                name = o.s("name"),
                logo = o.s("stream_icon"),
                categoryId = o.s("category_id"),
                epgId = o.s("epg_channel_id"),
                hasArchive = o.s("tv_archive") == "1",
                archiveDays = o.s("tv_archive_duration").toIntOrNull() ?: 0,
            )
        }
        return out
    }

    private fun parseMovies(txt: String): List<Movie> {
        val arr = arrOf(txt) ?: return emptyList()
        val out = ArrayList<Movie>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += Movie(
                id = o.s("stream_id"),
                name = o.s("name"),
                poster = o.s("stream_icon"),
                categoryId = o.s("category_id"),
                rating = o.s("rating"),
                ext = o.s("container_extension"),
                added = o.s("added").toLongOrNull() ?: 0L,
            )
        }
        return out
    }

    private fun parseSeries(txt: String): List<Series> {
        val arr = arrOf(txt) ?: return emptyList()
        val out = ArrayList<Series>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += Series(
                id = o.s("series_id"),
                name = o.s("name"),
                poster = o.s("cover"),
                categoryId = o.s("category_id"),
                rating = o.s("rating"),
                plot = o.s("plot"),
                updated = o.s("last_modified").toLongOrNull() ?: 0L,
            )
        }
        return out
    }

    private suspend fun loadM3u(progress: (String) -> Unit) {
        progress(L.t("load_playlist"))
        val txt = fetch("playlist", profile.m3uUrl.trim())
        if (!txt.contains("#EXTINF")) throw IOException(L.t("err_playlist"))
        val r = withContext(Dispatchers.Default) { M3uParser.parse(txt) }
        liveCats = r.liveCats
        channels = r.channels
        movieCats = r.movieCats
        movies = r.movies
        seriesCats = emptyList()
        series = emptyList()
        m3uEpgUrl = profile.epgUrl.trim().ifBlank { r.epgUrl }
    }

    /** Lädt im Hintergrund den XMLTV-EPG (nur M3U-Profile). */
    fun startBackground(scope: CoroutineScope) {
        val url = if (isXtream) {
            "$base/xmltv.php?username=${enc(u)}&password=${enc(pw)}"
        } else {
            m3uEpgUrl
        }
        if (url.isNotBlank()) {
            scope.launch {
                try {
                    loadXmltv(url)
                    xmltvVersion++
                } catch (e: Exception) {
                    // EPG ist optional
                }
            }
        }
    }

    private suspend fun loadXmltv(url: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val from = now - 3 * 3600_000L
        val to = now + 36 * 3600_000L
        val map = HashMap<String, MutableList<EpgEntry>>()
        val names = HashMap<String, String>()
        open(url).use { resp ->
            val body = resp.body ?: return@use
            var input: InputStream = BufferedInputStream(body.byteStream())
            input.mark(4)
            val b1 = input.read()
            val b2 = input.read()
            input.reset()
            if (b1 == 0x1f && b2 == 0x8b) input = GZIPInputStream(input)
            val xp = Xml.newPullParser()
            xp.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            xp.setInput(input, null)
            var ev = xp.eventType
            var chanId: String? = null
            var curCh: String? = null
            var start = 0L
            var stop = 0L
            var title = ""
            var desc = ""
            var inProg = false
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG) {
                    when (xp.name) {
                        "channel" -> chanId = xp.getAttributeValue(null, "id")?.lowercase()
                        "display-name" -> {
                            val cid = chanId
                            if (cid != null) names[xp.nextText().trim().lowercase()] = cid
                        }
                        "programme" -> {
                            inProg = true
                            curCh = xp.getAttributeValue(null, "channel")?.lowercase()
                            start = parseXmltvTime(xp.getAttributeValue(null, "start"))
                            stop = parseXmltvTime(xp.getAttributeValue(null, "stop"))
                            title = ""
                            desc = ""
                        }
                        "title" -> if (inProg && title.isEmpty()) title = xp.nextText().trim()
                        "desc" -> if (inProg && desc.isEmpty()) desc = xp.nextText().trim()
                    }
                } else if (ev == XmlPullParser.END_TAG) {
                    if (xp.name == "channel") {
                        chanId = null
                    } else if (xp.name == "programme") {
                        inProg = false
                        val c = curCh
                        if (c != null && stop > from && start < to) {
                            map.getOrPut(c) { ArrayList() }.add(EpgEntry(title, desc, start, stop))
                        }
                    }
                }
                ev = xp.next()
            }
        }
        map.values.forEach { list -> list.sortBy { it.start } }
        xmltv = map
        xmltvNames = names
        Unit
    }

    private fun parseXmltvTime(s: String?): Long {
        if (s.isNullOrBlank()) return 0L
        val c = s.trim().replace(" ", "")
        return try {
            if (c.length > 14) {
                SimpleDateFormat("yyyyMMddHHmmssZ", Locale.US).parse(c)?.time ?: 0L
            } else {
                val f = SimpleDateFormat("yyyyMMddHHmmss", Locale.US)
                f.timeZone = TimeZone.getTimeZone("UTC")
                f.parse(c.take(14))?.time ?: 0L
            }
        } catch (e: Exception) {
            0L
        }
    }

    private fun parseServerTime(s: String): Long = try {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse(s)?.time ?: 0L
    } catch (e: Exception) {
        0L
    }

    private val b64Re = Regex("^[A-Za-z0-9+/=\\s]+$")
    private fun b64(s: String): String {
        if (s.isBlank()) return ""
        if (!b64Re.matches(s)) return s
        return try {
            val d = String(Base64.decode(s, Base64.DEFAULT), Charsets.UTF_8).trim()
            if (d.any { it == '\uFFFD' || (it.code < 32 && it != '\n' && it != '\r' && it != '\t') }) s else d
        } catch (e: Exception) {
            s
        }
    }

    private fun parseListings(txt: String): List<EpgEntry> {
        val o = try {
            JSONObject(txt)
        } catch (e: Exception) {
            return emptyList()
        }
        val arr = o.optJSONArray("epg_listings") ?: return emptyList()
        val out = ArrayList<EpgEntry>()
        for (i in 0 until arr.length()) {
            val e = arr.optJSONObject(i) ?: continue
            val startRaw = e.s("start")
            val st = e.s("start_timestamp").toLongOrNull()?.times(1000) ?: parseServerTime(startRaw)
            val en = e.s("stop_timestamp").toLongOrNull()?.times(1000)
                ?: parseServerTime(e.s("end").ifBlank { e.s("stop") })
            out += EpgEntry(b64(e.s("title")), b64(e.s("description")), st, en, startRaw, e.s("has_archive") == "1")
        }
        return out.sortedBy { it.start }
    }

    // ---------------- EPG ----------------
    suspend fun shortEpg(ch: Channel): List<EpgEntry> {
        val now = System.currentTimeMillis()
        if (!isXtream) {
            val list = xmltvFor(ch) ?: return emptyList()
            return list.filter { it.end > now }.take(4)
        }
        synchronized(epgCache) {
            val c = epgCache[ch.id]
            if (c != null && now - c.first < 120_000 && (c.second.firstOrNull()?.end ?: 0L) > now) return c.second
        }
        val list = parseListings(getText(api("get_short_epg", "&stream_id=${ch.id}&limit=4"))).filter { it.end > now }
        synchronized(epgCache) { epgCache[ch.id] = now to list }
        return list
    }

    private fun xmltvFor(ch: Channel): List<EpgEntry>? =
        (if (ch.epgId.isNotBlank()) xmltv[ch.epgId.lowercase()] else null)
            ?: xmltvNames[ch.name.lowercase()]?.let { xmltv[it] }

    /** Vollständiges Programm (für den TV-Guide). */
    suspend fun fullEpg(ch: Channel): List<EpgEntry> {
        val x = xmltvFor(ch)
        if (!x.isNullOrEmpty()) return x
        if (!isXtream) return emptyList()
        val now = System.currentTimeMillis()
        synchronized(fullCache) {
            val c = fullCache[ch.id]
            if (c != null && now - c.first < 10 * 60_000) return c.second
        }
        val list = parseListings(getText(api("get_simple_data_table", "&stream_id=${ch.id}")))
        synchronized(fullCache) { fullCache[ch.id] = now to list }
        return list
    }

    suspend fun archive(ch: Channel): List<EpgEntry> {
        if (!isXtream) return emptyList()
        val list = parseListings(getText(api("get_simple_data_table", "&stream_id=${ch.id}")))
        val now = System.currentTimeMillis()
        val minStart = now - ch.archiveDays.coerceAtLeast(1) * 86_400_000L
        val anyFlag = list.any { it.hasArchive }
        return list.filter { it.end in 1..now && it.start >= minStart && (it.hasArchive || !anyFlag) }
            .sortedByDescending { it.start }
    }

    // ---------------- Details ----------------
    suspend fun vodInfo(m: Movie): MovieInfo? {
        if (!isXtream) return null
        val o = try {
            JSONObject(getText(api("get_vod_info", "&vod_id=${m.id}")))
        } catch (e: Exception) {
            return null
        }
        val i = o.optJSONObject("info") ?: return null
        val backdrop = i.optJSONArray("backdrop_path")?.optString(0)?.takeIf { it.isNotBlank() } ?: i.s("backdrop_path")
        return MovieInfo(
            plot = i.s("plot").ifBlank { i.s("description") },
            genre = i.s("genre"),
            cast = i.s("cast").ifBlank { i.s("actors") },
            director = i.s("director"),
            year = i.s("releasedate").ifBlank { i.s("release_date") }.take(4),
            duration = i.s("duration"),
            rating = i.s("rating"),
            backdrop = backdrop,
            poster = i.s("movie_image").ifBlank { i.s("cover_big") },
        )
    }

    suspend fun seriesInfo(s: Series): SeriesInfo? {
        if (!isXtream) return null
        val o = try {
            JSONObject(getText(api("get_series_info", "&series_id=${s.id}")))
        } catch (e: Exception) {
            return null
        }
        val i = o.optJSONObject("info") ?: JSONObject()
        val eps = HashMap<Int, MutableList<Episode>>()

        fun addEp(e: JSONObject, seasonHint: Int) {
            val season = e.s("season").toIntOrNull() ?: seasonHint
            val inf = e.optJSONObject("info")
            eps.getOrPut(season) { ArrayList() }.add(
                Episode(
                    id = e.s("id"),
                    title = e.s("title"),
                    season = season,
                    num = e.s("episode_num").toIntOrNull() ?: 0,
                    ext = e.s("container_extension"),
                    plot = inf?.s("plot") ?: "",
                    image = inf?.s("movie_image") ?: "",
                    duration = inf?.s("duration") ?: "",
                )
            )
        }

        val raw = o.opt("episodes")
        if (raw is JSONObject) {
            val keys = raw.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val arr = raw.optJSONArray(k) ?: continue
                for (j in 0 until arr.length()) {
                    val e = arr.optJSONObject(j) ?: continue
                    addEp(e, k.toIntOrNull() ?: 0)
                }
            }
        } else if (raw is JSONArray) {
            for (j in 0 until raw.length()) {
                val el = raw.opt(j)
                if (el is JSONArray) {
                    for (x in 0 until el.length()) {
                        val e = el.optJSONObject(x) ?: continue
                        addEp(e, j + 1)
                    }
                } else if (el is JSONObject) {
                    addEp(el, 1)
                }
            }
        }
        eps.keys.toList().forEach { k ->
            eps[k] = eps[k].orEmpty().filter { it.id.isNotBlank() }.distinctBy { it.id }.sortedBy { it.num }.toMutableList()
        }
        val backdrop = i.optJSONArray("backdrop_path")?.optString(0)?.takeIf { it.isNotBlank() } ?: i.s("backdrop_path")
        return SeriesInfo(
            plot = i.s("plot"),
            genre = i.s("genre"),
            cast = i.s("cast"),
            year = i.s("releaseDate").ifBlank { i.s("release_date") }.take(4),
            rating = i.s("rating"),
            backdrop = backdrop,
            episodes = eps.toSortedMap(),
        )
    }
}
