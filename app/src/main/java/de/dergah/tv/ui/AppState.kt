package de.dergah.tv.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.dergah.tv.data.Category
import de.dergah.tv.data.Channel
import de.dergah.tv.data.Kind
import de.dergah.tv.data.Movie
import de.dergah.tv.data.PlayItem
import de.dergah.tv.data.Profile
import de.dergah.tv.data.Reminder
import de.dergah.tv.data.Repository
import de.dergah.tv.data.ResumeEntry
import de.dergah.tv.data.Series
import de.dergah.tv.data.Store
import de.dergah.tv.i18n.L
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class Screen {
    object Profiles : Screen()
    data class EditProfile(val profile: Profile?) : Screen()
    object Loading : Screen()
    object Home : Screen()
    data class LivePlayer(val channels: List<Channel>, val index: Int) : Screen()
    data class MovieDetail(val movie: Movie) : Screen()
    data class SeriesDetail(val series: Series) : Screen()
    data class VodPlayer(val item: PlayItem) : Screen()
    data class Catchup(val channel: Channel) : Screen()
    data class Multiview(val channels: List<Channel>, val first: Channel) : Screen()
}

class PinRequest(val setMode: Boolean, val onSuccess: () -> Unit)

class AppState(val ctx: Context, val scope: CoroutineScope) {
    val store = Store(ctx)

    class Entry(val id: Long, val screen: Screen)

    private var nextId = 1L
    val stack = mutableStateListOf<Entry>()
    var repo by mutableStateOf<Repository?>(null)
    var pendingFocusId by mutableStateOf<String?>(null)
    var pinRequest by mutableStateOf<PinRequest?>(null)
    val unlockedSession = mutableStateListOf<String>()
    var lastLiveChannelId: String? = null

    /** Kurze Einblendung unten am Bildschirm. */
    var toast by mutableStateOf<String?>(null)
    var toastToken by mutableIntStateOf(0)

    /** Sleep-Timer: Zeitpunkt, an dem die App beendet wird. */
    var sleepAt by mutableStateOf<Long?>(null)
    var sleepDialog by mutableStateOf(false)

    /** Gerade fällige Erinnerung. */
    var activeReminder by mutableStateOf<Reminder?>(null)

    private var autostartDone = false
    var refreshing by mutableStateOf(false)

    init {
        L.lang = store.lang
    }

    val pid: String get() = repo?.profile?.id ?: ""

    fun push(s: Screen) {
        stack.add(Entry(nextId++, s))
    }

    fun pop() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    fun replaceAll(s: Screen) {
        stack.clear()
        push(s)
    }

    fun showToast(msg: String) {
        toast = msg
        toastToken++
    }

    fun start() {
        if (stack.isNotEmpty()) return
        val ps = store.profiles()
        val act = ps.firstOrNull { it.id == store.activeProfileId }
        when {
            act != null -> openProfile(act)
            ps.isEmpty() -> replaceAll(Screen.EditProfile(null))
            else -> replaceAll(Screen.Profiles)
        }
    }

    /** Nach einem Import der Sicherung alles neu starten. */
    fun restart() {
        L.lang = store.lang
        repo = null
        stack.clear()
        start()
    }

    fun openProfile(p: Profile, forceFresh: Boolean = false) {
        store.activeProfileId = p.id
        unlockedSession.clear()
        pendingFocusId = null
        repo = Repository(p, store, ctx.filesDir)
        if (forceFresh) loadFresh = true
        replaceAll(Screen.Loading)
    }

    /** true = beim nächsten Laden den Zwischenspeicher ignorieren */
    var loadFresh = false

    fun reload() {
        val r = repo ?: return
        openProfile(r.profile, forceFresh = true)
    }

    /** Aktualisiert die Inhalte im Hintergrund und tauscht sie danach aus. */
    fun refreshInBackground() {
        val old = repo ?: return
        if (refreshing) return
        refreshing = true
        scope.launch {
            try {
                val fresh = Repository(old.profile, store, ctx.filesDir)
                fresh.load({ }, useCache = false)
                if (repo === old) {
                    repo = fresh
                    fresh.startBackground(scope)
                    store.touch()
                }
            } catch (e: Exception) {
                // Alte Inhalte bleiben erhalten
            } finally {
                refreshing = false
            }
        }
    }

    /** Wird nach dem Laden aufgerufen: Autostart mit letztem Sender, Abo-Hinweis. */
    fun afterLoad() {
        val r = repo ?: return
        // Abo-Hinweis
        val exp = r.account?.expiry
        if (exp != null) {
            val left = exp - System.currentTimeMillis()
            val today = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
            if (left in 1..7L * 86_400_000L && store.expiryWarnDay != today) {
                store.expiryWarnDay = today
                val days = (left / 86_400_000L).toInt()
                showToast(L.f("expiry_warning", days, fmtDateShort(exp)))
            }
        }
        // Autostart
        if (!autostartDone && store.autostartLast) {
            autostartDone = true
            val id = store.lastChannel(pid)
            val ch = if (id != null) r.channelMap[id] else null
            if (ch != null && r.cat(Kind.LIVE, ch.categoryId)?.let { isLocked(it) } != true) {
                val all = channelsFor(this, CAT_ALL)
                if (all.isNotEmpty()) playChannel(all, ch)
            }
        }
        autostartDone = true
    }

    private fun catKey(c: Category) = "${c.kind}|${c.id}"

    fun isLocked(c: Category): Boolean = store.isLocked(pid, c) && catKey(c) !in unlockedSession

    /** Kategorie-IDs, die gesperrt (und nicht entsperrt) oder ausgeblendet sind. */
    fun hiddenCats(kind: Kind): Set<String> {
        val r = repo ?: return emptySet()
        @Suppress("UNUSED_VARIABLE") val v = store.version
        return r.cats(kind).filter { isLocked(it) || store.isHiddenCat(pid, it) }.map { it.id }.toHashSet()
    }

    /** Sichtbare Kategorien (ohne ausgeblendete). */
    fun visibleCats(kind: Kind): List<Category> {
        val r = repo ?: return emptyList()
        return r.cats(kind).filter { !store.isHiddenCat(pid, it) }
    }

    fun withCategory(c: Category, action: () -> Unit) {
        if (!isLocked(c)) {
            action()
        } else {
            pinRequest = PinRequest(false) {
                unlockedSession.add(catKey(c))
                action()
            }
        }
    }

    fun verifyPin(action: () -> Unit) {
        pinRequest = PinRequest(false, action)
    }

    // ---------- Abspielen ----------
    fun playChannel(list: List<Channel>, ch: Channel) {
        val idx = list.indexOfFirst { it.id == ch.id }.coerceAtLeast(0)
        pendingFocusId = "ch_${ch.id}"
        push(Screen.LivePlayer(list, idx))
    }

    fun playResume(e: ResumeEntry) {
        val r = repo ?: return
        val url = if (e.kind == "episode") r.episodeUrl(e.id, e.ext) else r.movieUrl(e.id, e.ext)
        pendingFocusId = "res_${e.kind}_${e.id}"
        push(
            Screen.VodPlayer(
                PlayItem(
                    url = url, title = e.title, subtitle = e.subtitle, kind = e.kind, id = e.id,
                    poster = e.poster, ext = e.ext, seriesId = e.seriesId, startPos = e.pos,
                )
            )
        )
    }

    fun openMovie(m: Movie, focusId: String) {
        pendingFocusId = focusId
        push(Screen.MovieDetail(m))
    }

    fun openSeries(s: Series, focusId: String) {
        pendingFocusId = focusId
        push(Screen.SeriesDetail(s))
    }

    /** Öffnet einen Stream in einem externen Player (z. B. VLC). */
    fun openExternal(url: String, title: String): Boolean {
        return try {
            val i = Intent(Intent.ACTION_VIEW)
                .setDataAndType(Uri.parse(url), "video/*")
                .putExtra("title", title)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(i)
            true
        } catch (e: ActivityNotFoundException) {
            showToast(L.t("no_external"))
            false
        } catch (e: Exception) {
            showToast(L.t("no_external"))
            false
        }
    }

    /** Senderwechsel aus einer Erinnerung heraus. */
    fun openReminder(r: Reminder) {
        val repo = repo ?: return
        val ch = repo.channelMap[r.channelId] ?: return
        val all = channelsFor(this, CAT_ALL)
        if (stack.lastOrNull()?.screen is Screen.LivePlayer) pop()
        playChannel(if (all.any { it.id == ch.id }) all else listOf(ch), ch)
    }
}
