package de.dergah.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import de.dergah.tv.data.Channel
import de.dergah.tv.data.EpgEntry
import de.dergah.tv.data.Episode
import de.dergah.tv.data.Kind
import de.dergah.tv.data.Movie
import de.dergah.tv.data.MovieInfo
import de.dergah.tv.data.PlayItem
import de.dergah.tv.data.Series
import de.dergah.tv.data.SeriesInfo
import de.dergah.tv.i18n.L
import kotlinx.coroutines.CancellationException

@Composable
private fun Backdrop(url: String) {
    Box(Modifier.fillMaxSize()) {
        if (url.isNotBlank()) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.horizontalGradient(listOf(Pal.Bg, Pal.Bg.copy(alpha = 0.92f), Pal.Bg.copy(alpha = 0.45f))))
        )
        Box(
            Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Pal.Bg)))
        )
    }
}

@Composable
private fun MetaLine(parts: List<String>, rating: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val r = rating.toDoubleOrNull()
        if (r != null && r > 0) InfoBadge("★ ${String.format(java.util.Locale.US, "%.1f", r)}", Pal.Gold, Color.Black)
        parts.filter { it.isNotBlank() }.forEach { InfoBadge(it) }
    }
}

// ---------------------------------------------------------------- Film

@Composable
fun MovieDetailScreen(state: AppState, movie: Movie) {
    val repo = state.repo ?: return
    val store = state.store
    @Suppress("UNUSED_VARIABLE") val v = store.version
    val info by produceState<MovieInfo?>(null, movie.id) {
        value = try {
            repo.vodInfo(movie)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
    val resume = store.resume(state.pid, "movie", movie.id)
    val isFav = store.isFav(state.pid, Kind.MOVIE, movie.id)
    val playFr = remember { FocusRequester() }

    fun play(start: Long) {
        state.push(
            Screen.VodPlayer(
                PlayItem(
                    url = repo.movieUrl(movie.id, movie.ext), title = movie.name, kind = "movie",
                    id = movie.id, poster = movie.poster, ext = movie.ext, startPos = start,
                )
            )
        )
    }

    Box(Modifier.fillMaxSize()) {
        Backdrop(info?.backdrop ?: "")
        Row(Modifier.fillMaxSize().padding(56.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .width(260.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Pal.Surface2)
            ) {
                val poster = movie.poster.ifBlank { info?.poster ?: "" }
                if (poster.isNotBlank()) AsyncImage(model = poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Spacer(Modifier.width(44.dp))
            Column(Modifier.weight(1f)) {
                Text(movie.name, color = Pal.Text, fontSize = 38.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                Spacer(Modifier.height(12.dp))
                val i = info
                MetaLine(listOf(i?.year ?: "", i?.duration ?: "", i?.genre ?: ""), i?.rating?.ifBlank { movie.rating } ?: movie.rating)
                Spacer(Modifier.height(18.dp))
                if (i != null && i.plot.isNotBlank()) {
                    Text(i.plot, color = Pal.Text.copy(alpha = 0.85f), fontSize = 17.sp, maxLines = 6, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(0.85f))
                    Spacer(Modifier.height(12.dp))
                }
                if (i != null && i.director.isNotBlank()) Text("${L.t("director")}: ${i.director}", color = Pal.Sub, fontSize = 14.sp, maxLines = 1)
                if (i != null && i.cast.isNotBlank()) Text("${L.t("cast")}: ${i.cast}", color = Pal.Sub, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(28.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    if (resume != null && resume.pos > 30_000) {
                        TvButton("${L.t("resume")} (${fmtDur(resume.pos)})", { play(resume.pos) }, icon = Icons.Filled.PlayArrow, primary = true, focusRequester = playFr)
                        TvButton(L.t("from_start"), { play(0) }, icon = Icons.Filled.Refresh)
                    } else {
                        TvButton(L.t("play"), { play(0) }, icon = Icons.Filled.PlayArrow, primary = true, focusRequester = playFr)
                    }
                    TvButton(
                        if (isFav) L.t("fav_remove") else L.t("fav_add"),
                        { store.toggleFav(state.pid, Kind.MOVIE, movie.id) },
                        icon = if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    )
                }
            }
        }
    }
    RequestInitialFocus(playFr)
}

// ---------------------------------------------------------------- Serie

@Composable
fun SeriesDetailScreen(state: AppState, series: Series) {
    val repo = state.repo ?: return
    val store = state.store
    @Suppress("UNUSED_VARIABLE") val v = store.version
    val info by produceState<SeriesInfo?>(null, series.id) {
        value = try {
            repo.seriesInfo(series)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
    var season by rememberSaveable { mutableIntStateOf(-1) }
    val isFav = store.isFav(state.pid, Kind.SERIES, series.id)
    val mainFr = remember { FocusRequester() }
    val resumes = store.resumeList(state.pid).filter { it.kind == "episode" && it.seriesId == series.id }
    val lastResume = resumes.firstOrNull()

    fun play(ep: Episode) {
        val r = store.resume(state.pid, "episode", ep.id)
        state.pendingFocusId = "ep_${ep.id}"
        state.push(
            Screen.VodPlayer(
                PlayItem(
                    url = repo.episodeUrl(ep.id, ep.ext),
                    title = ep.title.ifBlank { "${L.t("episode")} ${ep.num}" },
                    subtitle = "${series.name} · S${ep.season} E${ep.num}",
                    kind = "episode", id = ep.id, poster = series.poster, ext = ep.ext,
                    seriesId = series.id, startPos = if (r != null && r.fraction < 0.95f) r.pos else 0L,
                )
            )
        )
    }

    val i = info
    val seasons = i?.episodes?.keys?.toList() ?: emptyList()
    val curSeason = if (season != -1 || seasons.isEmpty()) season else {
        lastResume?.let { lr -> i?.episodes?.entries?.firstOrNull { e -> e.value.any { it.id == lr.id } }?.key } ?: seasons.first()
    }
    val episodes = i?.episodes?.get(curSeason) ?: emptyList()

    Box(Modifier.fillMaxSize()) {
        Backdrop(i?.backdrop?.ifBlank { series.poster } ?: series.poster)
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 56.dp, vertical = 44.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row {
                    Box(
                        Modifier
                            .width(190.dp)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Pal.Surface2)
                    ) {
                        if (series.poster.isNotBlank()) AsyncImage(model = series.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                    Spacer(Modifier.width(36.dp))
                    Column(Modifier.weight(1f)) {
                        Text(series.name, color = Pal.Text, fontSize = 36.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                        Spacer(Modifier.height(10.dp))
                        MetaLine(listOf(i?.year ?: "", i?.genre ?: "", if (seasons.isNotEmpty()) "${seasons.size} ${L.t("seasons")}" else ""), i?.rating?.ifBlank { series.rating } ?: series.rating)
                        Spacer(Modifier.height(14.dp))
                        val plot = i?.plot?.ifBlank { series.plot } ?: series.plot
                        if (plot.isNotBlank()) Text(plot, color = Pal.Text.copy(alpha = 0.85f), fontSize = 16.sp, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(0.85f))
                        Spacer(Modifier.height(20.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            val all = i?.episodes?.values?.flatten() ?: emptyList()
                            val resumeEp = lastResume?.let { lr -> all.firstOrNull { it.id == lr.id } }
                            val firstEp = all.firstOrNull()
                            if (resumeEp != null) {
                                TvButton("${L.t("continue")} S${resumeEp.season} E${resumeEp.num}", { play(resumeEp) }, icon = Icons.Filled.PlayArrow, primary = true, focusRequester = mainFr)
                            } else if (firstEp != null) {
                                TvButton("${L.t("play")} S${firstEp.season} E${firstEp.num}", { play(firstEp) }, icon = Icons.Filled.PlayArrow, primary = true, focusRequester = mainFr)
                            }
                            TvButton(
                                if (isFav) L.t("fav_remove") else L.t("fav_add"),
                                { store.toggleFav(state.pid, Kind.SERIES, series.id) },
                                icon = if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                focusRequester = if (all.isEmpty()) mainFr else null,
                            )
                        }
                    }
                }
            }
            if (i == null) {
                item { LoadingBox(Modifier.fillMaxWidth().height(120.dp)) }
            } else if (seasons.isEmpty()) {
                item { Text(L.t("no_episodes"), color = Pal.Sub, fontSize = 16.sp) }
            } else {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 12.dp)) {
                        items(seasons) { s ->
                            TvButton("${L.t("season")} $s", { season = s }, selected = s == curSeason)
                        }
                    }
                }
                items(episodes, key = { it.id }) { ep ->
                    val r = store.resume(state.pid, "episode", ep.id)
                    Focusable(
                        onClick = { play(ep) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(112.dp),
                        scale = 1.02f,
                        focusRequester = autoFocus(state, "ep_${ep.id}"),
                        bg = Pal.Surface.copy(alpha = 0.8f),
                    ) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                Modifier
                                    .width(160.dp)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Pal.Surface2),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("E${ep.num}", color = Pal.Sub, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                if (ep.image.isNotBlank()) AsyncImage(model = ep.image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                if (r != null) {
                                    ProgressBar(r.fraction, Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(6.dp))
                                }
                            }
                            Spacer(Modifier.width(18.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "${ep.num}. ${ep.title.ifBlank { "${L.t("episode")} ${ep.num}" }}",
                                    color = Pal.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                                if (ep.duration.isNotBlank()) Text(ep.duration, color = Pal.Gold, fontSize = 13.sp)
                                if (ep.plot.isNotBlank()) Text(ep.plot, color = Pal.Sub, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
    }
    if (state.pendingFocusId == null) RequestInitialFocus(mainFr)
}

// ---------------------------------------------------------------- Catch-up

@Composable
fun CatchupScreen(state: AppState, channel: Channel) {
    val repo = state.repo ?: return
    val list by produceState<List<EpgEntry>?>(null, channel.id) {
        value = try {
            repo.archive(channel)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(Pal.bgBrush)
            .padding(horizontal = 56.dp, vertical = 40.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(channel.logo, channel.name, 72.dp)
            Spacer(Modifier.width(18.dp))
            Column {
                Text(L.t("catchup"), color = Pal.Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(channel.name, color = Pal.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(24.dp))
        val l = list
        when {
            l == null -> LoadingBox(Modifier.fillMaxWidth().height(200.dp))
            l.isEmpty() -> Text(L.t("no_archive"), color = Pal.Sub, fontSize = 18.sp)
            else -> {
                val groups = remember(l) { l.groupBy { fmtDate(it.start) }.toList() }
                val firstFr = remember { FocusRequester() }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(vertical = 8.dp)) {
                    groups.forEachIndexed { gi, (day, entries) ->
                        item(key = "h_$day") {
                            Text(day, color = Pal.Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                        }
                        items(entries, key = { "e_${it.start}" }) { e ->
                            Focusable(
                                onClick = {
                                    state.push(
                                        Screen.VodPlayer(
                                            PlayItem(url = repo.catchupUrl(channel, e), title = e.title, subtitle = "${channel.name} · ${fmtDate(e.start)} ${fmtTime(e.start)}", kind = "catchup")
                                        )
                                    )
                                },
                                modifier = Modifier
                                    .fillMaxWidth(0.8f)
                                    .height(56.dp),
                                scale = 1.02f,
                                focusRequester = if (gi == 0 && e === entries.first()) firstFr else null,
                            ) {
                                Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text("${fmtTime(e.start)} – ${fmtTime(e.end)}", color = Pal.Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(150.dp))
                                    Text(e.title, color = Pal.Text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                RequestInitialFocus(firstFr)
            }
        }
    }
}
