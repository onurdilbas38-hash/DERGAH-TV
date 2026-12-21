package de.dergah.tv.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import de.dergah.tv.data.Category
import de.dergah.tv.data.Channel
import de.dergah.tv.data.Kind
import de.dergah.tv.data.Movie
import de.dergah.tv.data.PlayItem
import de.dergah.tv.data.Profile
import de.dergah.tv.data.Repository
import de.dergah.tv.data.ResumeEntry
import de.dergah.tv.data.Series
import de.dergah.tv.data.Store
import de.dergah.tv.i18n.L
import kotlinx.coroutines.CoroutineScope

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

    fun openProfile(p: Profile) {
        store.activeProfileId = p.id
        unlockedSession.clear()
        pendingFocusId = null
        repo = Repository(p, store)
        replaceAll(Screen.Loading)
    }

    fun reload() {
        val r = repo ?: return
        openProfile(r.profile)
    }

    private fun catKey(c: Category) = "${c.kind}|${c.id}"

    fun isLocked(c: Category): Boolean = store.isLocked(pid, c) && catKey(c) !in unlockedSession

    /** Kategorie-IDs, die gerade gesperrt (und nicht per PIN entsperrt) sind. */
    fun hiddenCats(kind: Kind): Set<String> {
        val r = repo ?: return emptySet()
        @Suppress("UNUSED_VARIABLE") val v = store.version
        return r.cats(kind).filter { isLocked(it) }.map { it.id }.toHashSet()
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
}
