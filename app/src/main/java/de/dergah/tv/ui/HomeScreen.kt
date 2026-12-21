package de.dergah.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.dergah.tv.data.Channel
import de.dergah.tv.data.Kind
import de.dergah.tv.i18n.L
import kotlinx.coroutines.delay

enum class Section { START, LIVE, GUIDE, MOVIES, SERIES, FAVORITES, SEARCH, SETTINGS }

@Composable
fun HomeScreen(state: AppState) {
    var section by rememberSaveable { mutableStateOf(Section.START) }
    val railFr = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        if (state.pendingFocusId == null) {
            delay(60)
            runCatching { railFr.requestFocus() }
        } else {
            delay(600)
            if (state.pendingFocusId != null) {
                state.pendingFocusId = null
                runCatching { railFr.requestFocus() }
            }
        }
    }

    Row(
        Modifier
            .fillMaxSize()
            .background(Pal.bgBrush)
    ) {
        NavRail(section, railFr) { section = it }
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            when (section) {
                Section.START -> StartSection(state)
                Section.LIVE -> LiveSection(state)
                Section.GUIDE -> GuideSection(state)
                Section.MOVIES -> VodSection(state, Kind.MOVIE)
                Section.SERIES -> VodSection(state, Kind.SERIES)
                Section.FAVORITES -> FavoritesSection(state)
                Section.SEARCH -> SearchSection(state)
                Section.SETTINGS -> SettingsSection(state)
            }
        }
    }
}

@Composable
private fun NavRail(current: Section, selectedFr: FocusRequester, onSelect: (Section) -> Unit) {
    val items: List<Triple<Section, ImageVector, String>> = listOf(
        Triple(Section.START, Icons.Filled.Home, L.t("nav_home")),
        Triple(Section.LIVE, DIcons.Tv, L.t("nav_live")),
        Triple(Section.GUIDE, Icons.Filled.DateRange, L.t("nav_guide")),
        Triple(Section.MOVIES, DIcons.Movie, L.t("nav_movies")),
        Triple(Section.SERIES, DIcons.Series, L.t("nav_series")),
        Triple(Section.FAVORITES, Icons.Filled.Favorite, L.t("nav_favorites")),
        Triple(Section.SEARCH, Icons.Filled.Search, L.t("nav_search")),
        Triple(Section.SETTINGS, Icons.Filled.Settings, L.t("nav_settings")),
    )
    Column(
        Modifier
            .width(230.dp)
            .fillMaxHeight()
            .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)))
            .padding(horizontal = 18.dp, vertical = 30.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.padding(start = 8.dp, bottom = 26.dp)) { Logo(26) }
        items.forEach { (sec, icon, label) ->
            val sel = sec == current
            Focusable(
                onClick = { onSelect(sec) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(26.dp),
                scale = 1.03f,
                focusRequester = if (sel) selectedFr else null,
                bg = if (sel) Pal.Gold.copy(alpha = 0.16f) else Color.Transparent,
                focusedBg = Pal.Gold,
                showBorder = false,
            ) { f ->
                val col = when {
                    f -> Color.Black
                    sel -> Pal.Gold
                    else -> Pal.Sub
                }
                Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = col, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.width(14.dp))
                    Text(label, color = col, fontSize = 17.sp, fontWeight = if (sel || f) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Start

@Composable
fun StartSection(state: AppState) {
    val repo = state.repo ?: return
    val store = state.store
    @Suppress("UNUSED_VARIABLE") val v = store.version
    val now = rememberNow(30_000L)
    val hiddenLive = state.hiddenCats(Kind.LIVE)
    val hiddenMovie = state.hiddenCats(Kind.MOVIE)
    val hiddenSeries = state.hiddenCats(Kind.SERIES)

    val resume = store.resumeList(state.pid).take(20)
    val recents = store.recentChannels(state.pid).mapNotNull { repo.channelMap[it] }.filter { it.categoryId !in hiddenLive }
    val favChannels = store.favIds(state.pid, Kind.LIVE).mapNotNull { repo.channelMap[it] }.sortedBy { it.num }
        .filter { it.categoryId !in hiddenLive }
    val newMovies = remember(repo, hiddenMovie, v) {
        repo.movies.filter { it.categoryId !in hiddenMovie }.sortedByDescending { it.added }.take(24)
    }
    val newSeries = remember(repo, hiddenSeries, v) {
        repo.series.filter { it.categoryId !in hiddenSeries }.sortedByDescending { it.updated }.take(24)
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 24.dp, end = 40.dp, top = 32.dp, bottom = 60.dp),
        verticalArrangement = Arrangement.spacedBy(30.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(L.t("welcome"), color = Pal.Sub, fontSize = 18.sp)
                    Text(repo.profile.name, color = Pal.Text, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    val acc = repo.account
                    val exp = acc?.expiry
                    if (exp != null) {
                        val soon = exp - now < 7 * 86_400_000L
                        Text(
                            L.t("valid_until") + " " + fmtDateShort(exp) + if (soon) "  ⚠ " + L.t("expires_soon") else "",
                            color = if (soon) Pal.Red else Pal.Sub, fontSize = 14.sp,
                        )
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(fmtTime(now), color = Pal.Text, fontSize = 40.sp, fontWeight = FontWeight.Light)
                    Text(fmtDate(now), color = Pal.Sub, fontSize = 16.sp)
                }
            }
        }
        if (resume.isNotEmpty()) {
            item {
                ContentRow(L.t("continue_watching")) {
                    items(resume, key = { "${it.kind}_${it.id}" }) { e ->
                        PosterCard(
                            title = e.title, image = e.poster, onClick = { state.playResume(e) },
                            progress = e.fraction, subtitle = e.subtitle.ifBlank { null },
                            focusRequester = autoFocus(state, "res_${e.kind}_${e.id}"),
                        )
                    }
                }
            }
        }
        if (recents.isNotEmpty()) {
            item {
                ContentRow(L.t("recent_channels")) {
                    items(recents, key = { it.id }) { ch -> ChannelTile(state, ch, recents) }
                }
            }
        }
        if (favChannels.isNotEmpty()) {
            item {
                ContentRow(L.t("fav_channels")) {
                    items(favChannels, key = { it.id }) { ch -> ChannelTile(state, ch, favChannels) }
                }
            }
        }
        if (newMovies.isNotEmpty()) {
            item {
                ContentRow(L.t("new_movies")) {
                    items(newMovies, key = { it.id }) { m ->
                        PosterCard(
                            m.name, m.poster, { state.openMovie(m, "start_m_${m.id}") },
                            focusRequester = autoFocus(state, "start_m_${m.id}"),
                        )
                    }
                }
            }
        }
        if (newSeries.isNotEmpty()) {
            item {
                ContentRow(L.t("new_series")) {
                    items(newSeries, key = { it.id }) { s ->
                        PosterCard(
                            s.name, s.poster, { state.openSeries(s, "start_s_${s.id}") },
                            focusRequester = autoFocus(state, "start_s_${s.id}"),
                        )
                    }
                }
            }
        }
        if (resume.isEmpty() && recents.isEmpty() && favChannels.isEmpty() && newMovies.isEmpty() && newSeries.isEmpty()) {
            item { Text(L.t("start_empty"), color = Pal.Sub, fontSize = 18.sp) }
        }
    }
}

@Composable
fun ContentRow(title: String, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column {
        SectionTitle(title, Modifier.padding(start = 8.dp, bottom = 12.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
            content = content,
        )
    }
}

@Composable
fun ChannelTile(state: AppState, ch: Channel, list: List<Channel>) {
    Column(Modifier.width(200.dp)) {
        Focusable(
            onClick = { state.playChannel(list, ch) },
            modifier = Modifier
                .width(200.dp)
                .height(112.dp),
            shape = RoundedCornerShape(12.dp),
            scale = 1.07f,
            focusRequester = autoFocus(state, "ch_${ch.id}"),
            bg = Pal.Surface2,
            contentAlignment = Alignment.Center,
        ) {
            ChannelLogo(ch.logo, ch.name, 84.dp)
        }
        Spacer(Modifier.height(6.dp))
        Text(ch.name, color = Pal.Text, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
