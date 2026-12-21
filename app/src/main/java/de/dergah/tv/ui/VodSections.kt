package de.dergah.tv.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.dergah.tv.data.Category
import de.dergah.tv.data.Channel
import de.dergah.tv.data.Kind
import de.dergah.tv.data.Movie
import de.dergah.tv.data.Series
import de.dergah.tv.i18n.L
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Gemeinsames Poster-Element für Filme und Serien. */
private data class VodItem(val id: String, val name: String, val poster: String, val movie: Movie?, val series: Series?)

private fun vodItems(state: AppState, kind: Kind, catId: String): List<VodItem> {
    val repo = state.repo ?: return emptyList()
    val hidden = state.hiddenCats(kind)
    val favs = state.store.favIds(state.pid, kind)
    return if (kind == Kind.MOVIE) {
        val src = when (catId) {
            CAT_ALL -> repo.movies.filter { it.categoryId !in hidden }.sortedByDescending { it.added }
            CAT_FAV -> repo.movies.filter { it.id in favs && it.categoryId !in hidden }
            else -> repo.movies.filter { it.categoryId == catId }
        }
        src.map { VodItem(it.id, it.name, it.poster, it, null) }
    } else {
        val src = when (catId) {
            CAT_ALL -> repo.series.filter { it.categoryId !in hidden }.sortedByDescending { it.updated }
            CAT_FAV -> repo.series.filter { it.id in favs && it.categoryId !in hidden }
            else -> repo.series.filter { it.categoryId == catId }
        }
        src.map { VodItem(it.id, it.name, it.poster, null, it) }
    }
}

@Composable
fun VodSection(state: AppState, kind: Kind) {
    val repo = state.repo ?: return
    @Suppress("UNUSED_VARIABLE") val v = state.store.version
    var selCat by rememberSaveable(kind) { mutableStateOf(CAT_ALL) }
    val gridState = rememberLazyGridState()
    val cats: List<Category> = listOf(
        Category(CAT_ALL, if (kind == Kind.MOVIE) L.t("all_movies") else L.t("all_series"), kind),
        Category(CAT_FAV, L.t("favorites"), kind),
    ) + state.visibleCats(kind)
    val list = remember(kind, selCat, v, state.unlockedSession.size, repo) { vodItems(state, kind, selCat) }
    val prefix = if (kind == Kind.MOVIE) "vm_" else "vs_"

    LaunchedEffect(Unit) {
        val pf = state.pendingFocusId
        if (pf != null && pf.startsWith(prefix)) {
            val idx = list.indexOfFirst { prefix + it.id == pf }
            if (idx >= 0) runCatching { gridState.scrollToItem(idx) }
        }
    }

    Row(
        Modifier
            .fillMaxSize()
            .padding(top = 28.dp, end = 24.dp)
    ) {
        Column(Modifier.width(270.dp)) {
            SectionTitle(L.t("categories"), Modifier.padding(start = 10.dp, bottom = 12.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(6.dp)) {
                items(cats, key = { it.id }) { c ->
                    val locked = c.id != CAT_ALL && c.id != CAT_FAV && state.isLocked(c)
                    CategoryItem(c.name, null, c.id == selCat, locked) {
                        if (c.id == CAT_ALL || c.id == CAT_FAV) selCat = c.id
                        else state.withCategory(c) { selCat = c.id }
                    }
                }
            }
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)) {
                SectionTitle(cats.firstOrNull { it.id == selCat }?.name ?: "")
                Spacer(Modifier.width(12.dp))
                Text("${list.size}", color = Pal.Sub, fontSize = 16.sp)
            }
            if (list.isEmpty()) Text(L.t("no_content"), color = Pal.Sub, modifier = Modifier.padding(10.dp))
            LazyVerticalGrid(
                columns = GridCells.Adaptive(150.dp),
                state = gridState,
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                items(list, key = { it.id }) { item ->
                    val fid = prefix + item.id
                    val resume = if (item.movie != null) state.store.resume(state.pid, "movie", item.id) else null
                    PosterCard(
                        title = item.name,
                        image = item.poster,
                        onClick = {
                            val m = item.movie
                            val s = item.series
                            if (m != null) state.openMovie(m, fid) else if (s != null) state.openSeries(s, fid)
                        },
                        progress = resume?.fraction,
                        focusRequester = autoFocus(state, fid),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Favoriten

@Composable
fun FavoritesSection(state: AppState) {
    val repo = state.repo ?: return
    @Suppress("UNUSED_VARIABLE") val v = state.store.version
    val chs = state.store.favIds(state.pid, Kind.LIVE).mapNotNull { repo.channelMap[it] }.sortedBy { it.num }
    val mvs = state.store.favIds(state.pid, Kind.MOVIE).mapNotNull { repo.movieMap[it] }.sortedBy { it.name }
    val srs = state.store.favIds(state.pid, Kind.SERIES).mapNotNull { repo.seriesMap[it] }.sortedBy { it.name }
    LazyColumn(
        contentPadding = PaddingValues(start = 24.dp, end = 40.dp, top = 32.dp, bottom = 60.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        item { Text(L.t("nav_favorites"), color = Pal.Text, fontSize = 32.sp) }
        if (chs.isNotEmpty()) item {
            ContentRow(L.t("channels")) { items(chs, key = { it.id }) { ch -> ChannelTile(state, ch, chs) } }
        }
        if (mvs.isNotEmpty()) item {
            ContentRow(L.t("nav_movies")) {
                items(mvs, key = { it.id }) { m ->
                    PosterCard(m.name, m.poster, { state.openMovie(m, "fav_m_${m.id}") }, focusRequester = autoFocus(state, "fav_m_${m.id}"))
                }
            }
        }
        if (srs.isNotEmpty()) item {
            ContentRow(L.t("nav_series")) {
                items(srs, key = { it.id }) { s ->
                    PosterCard(s.name, s.poster, { state.openSeries(s, "fav_s_${s.id}") }, focusRequester = autoFocus(state, "fav_s_${s.id}"))
                }
            }
        }
        if (chs.isEmpty() && mvs.isEmpty() && srs.isEmpty()) item {
            Text(L.t("fav_empty"), color = Pal.Sub, fontSize = 18.sp)
        }
    }
}

// ---------------------------------------------------------------- Suche

private class SearchResult(val channels: List<Channel>, val movies: List<Movie>, val series: List<Series>)

@Composable
fun SearchSection(state: AppState) {
    val repo = state.repo ?: return
    var query by rememberSaveable { mutableStateOf("") }
    var result by remember { mutableStateOf<SearchResult?>(null) }
    val fieldFr = remember { FocusRequester() }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val text = res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!text.isNullOrBlank()) query = text
    }

    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            result = null; return@LaunchedEffect
        }
        delay(350)
        val hl = state.hiddenCats(Kind.LIVE)
        val hm = state.hiddenCats(Kind.MOVIE)
        val hs = state.hiddenCats(Kind.SERIES)
        result = withContext(Dispatchers.Default) {
            SearchResult(
                repo.channels.filter { it.categoryId !in hl && it.name.contains(q, true) }.take(40),
                repo.movies.filter { it.categoryId !in hm && it.name.contains(q, true) }.take(40),
                repo.series.filter { it.categoryId !in hs && it.name.contains(q, true) }.take(40),
            )
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 24.dp, end = 40.dp, top = 32.dp, bottom = 60.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Search, null, tint = Pal.Gold)
                Spacer(Modifier.width(12.dp))
                TvTextField(query, { query = it }, L.t("search_hint"), Modifier.fillMaxWidth(0.6f), focusRequester = fieldFr)
                Spacer(Modifier.width(14.dp))
                TvButton(L.t("voice_search"), {
                    try {
                        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (L.lang == "tr") "tr-TR" else "de-DE")
                            .putExtra(RecognizerIntent.EXTRA_PROMPT, L.t("search_hint"))
                        voice.launch(i)
                    } catch (e: ActivityNotFoundException) {
                        state.showToast(L.t("no_voice"))
                    } catch (e: Exception) {
                        state.showToast(L.t("no_voice"))
                    }
                }, icon = DIcons.Mic)
            }
        }
        val r = result
        if (r != null) {
            if (r.channels.isNotEmpty()) item {
                ContentRow(L.t("channels")) { items(r.channels, key = { it.id }) { ch -> ChannelTile(state, ch, r.channels) } }
            }
            if (r.movies.isNotEmpty()) item {
                ContentRow(L.t("nav_movies")) {
                    items(r.movies, key = { it.id }) { m ->
                        PosterCard(m.name, m.poster, { state.openMovie(m, "srch_m_${m.id}") }, focusRequester = autoFocus(state, "srch_m_${m.id}"))
                    }
                }
            }
            if (r.series.isNotEmpty()) item {
                ContentRow(L.t("nav_series")) {
                    items(r.series, key = { it.id }) { s ->
                        PosterCard(s.name, s.poster, { state.openSeries(s, "srch_s_${s.id}") }, focusRequester = autoFocus(state, "srch_s_${s.id}"))
                    }
                }
            }
            if (r.channels.isEmpty() && r.movies.isEmpty() && r.series.isEmpty()) item {
                Text(L.t("no_results"), color = Pal.Sub, fontSize = 18.sp)
            }
        }
    }
}
