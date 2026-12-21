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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.dergah.tv.data.Category
import de.dergah.tv.data.Channel
import de.dergah.tv.data.EpgEntry
import de.dergah.tv.data.Kind
import de.dergah.tv.i18n.L
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

const val CAT_ALL = "__all"
const val CAT_FAV = "__fav"

/** Liefert die Kanäle einer (virtuellen) Kategorie, ohne gesperrte Kategorien. */
fun channelsFor(state: AppState, catId: String): List<Channel> {
    val repo = state.repo ?: return emptyList()
    val hidden = state.hiddenCats(Kind.LIVE)
    return when (catId) {
        CAT_ALL -> repo.channels.filter { it.categoryId !in hidden }.sortedBy { it.num }
        CAT_FAV -> {
            val f = state.store.favIds(state.pid, Kind.LIVE)
            repo.channels.filter { it.id in f && it.categoryId !in hidden }.sortedBy { it.num }
        }
        else -> repo.channels.filter { it.categoryId == catId }
    }
}

@Composable
fun CategoryItem(
    name: String,
    count: Int?,
    selected: Boolean,
    locked: Boolean,
    onClick: () -> Unit,
) {
    Focusable(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(50.dp),
        shape = RoundedCornerShape(10.dp),
        scale = 1.02f,
        bg = if (selected) Pal.Gold.copy(alpha = 0.15f) else Color.Transparent,
    ) { f ->
        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (locked) {
                Icon(Icons.Filled.Lock, null, tint = Pal.Red, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                name,
                color = if (selected || f) Pal.Gold else Pal.Text,
                fontSize = 16.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (count != null) Text(count.toString(), color = Pal.Sub, fontSize = 13.sp)
        }
    }
}

@Composable
fun LiveSection(state: AppState) {
    val repo = state.repo ?: return
    val store = state.store
    @Suppress("UNUSED_VARIABLE") val v = store.version
    var selCat by rememberSaveable { mutableStateOf(CAT_ALL) }
    var focused by remember { mutableStateOf<Channel?>(null) }
    val catState = rememberLazyListState()
    val chState = rememberLazyListState()

    val cats: List<Category> = listOf(
        Category(CAT_ALL, L.t("all_channels"), Kind.LIVE),
        Category(CAT_FAV, L.t("favorites"), Kind.LIVE),
    ) + repo.liveCats
    val channels = remember(selCat, v, state.unlockedSession.size) { channelsFor(state, selCat) }
    val favs = store.favIds(state.pid, Kind.LIVE)

    // Nach Rückkehr aus dem Player zum zuletzt gesehenen Kanal scrollen
    LaunchedEffect(Unit) {
        val pf = state.pendingFocusId
        if (pf != null && pf.startsWith("ch_")) {
            val idx = channels.indexOfFirst { "ch_${it.id}" == pf }
            if (idx >= 0) runCatching { chState.scrollToItem((idx - 3).coerceAtLeast(0)) }
        }
    }

    Row(
        Modifier
            .fillMaxSize()
            .padding(top = 28.dp, end = 28.dp, bottom = 20.dp)
    ) {
        // Kategorien
        Column(Modifier.width(270.dp)) {
            SectionTitle(L.t("categories"), Modifier.padding(start = 10.dp, bottom = 12.dp))
            LazyColumn(state = catState, verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(6.dp)) {
                items(cats, key = { it.id }) { c ->
                    val locked = c.id != CAT_ALL && c.id != CAT_FAV && state.isLocked(c)
                    CategoryItem(c.name, null, c.id == selCat, locked) {
                        if (c.id == CAT_ALL || c.id == CAT_FAV) selCat = c.id
                        else state.withCategory(c) { selCat = c.id }
                    }
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        // Kanäle
        Column(Modifier.weight(0.5f)) {
            SectionTitle(
                cats.firstOrNull { it.id == selCat }?.name ?: "",
                Modifier.padding(start = 10.dp, bottom = 12.dp),
            )
            if (channels.isEmpty()) {
                Text(L.t("no_channels"), color = Pal.Sub, modifier = Modifier.padding(10.dp))
            }
            LazyColumn(state = chState, verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(6.dp)) {
                items(channels, key = { it.id }) { ch ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Focusable(
                            onClick = { state.playChannel(channels, ch) },
                            modifier = Modifier
                                .weight(1f)
                                .height(62.dp),
                            scale = 1.02f,
                            focusRequester = autoFocus(state, "ch_${ch.id}"),
                            onFocus = { focused = ch },
                        ) { f ->
                            Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    ch.num.toString(), color = if (f) Pal.Gold else Pal.Sub, fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold, modifier = Modifier.width(52.dp),
                                )
                                ChannelLogo(ch.logo, ch.name, 44.dp)
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    ch.name, color = Pal.Text, fontSize = 16.sp, maxLines = 1,
                                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                                )
                                if (ch.hasArchive) {
                                    Icon(DIcons.Archive, null, tint = Pal.Sub, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        val isFav = ch.id in favs
                        Focusable(
                            onClick = { store.toggleFav(state.pid, Kind.LIVE, ch.id) },
                            modifier = Modifier.size(62.dp),
                            scale = 1.06f,
                            bg = Color.Transparent,
                            contentAlignment = Alignment.Center,
                        ) { f ->
                            Icon(
                                if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, null,
                                tint = if (isFav) Pal.Gold else if (f) Pal.Text else Pal.Sub,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(18.dp))
        // Info
        Box(Modifier.weight(0.5f).fillMaxHeight()) {
            val ch = focused
            if (ch != null) ChannelInfoPanel(state, ch, channels)
        }
    }
}

@Composable
fun ChannelInfoPanel(state: AppState, ch: Channel, list: List<Channel>) {
    val repo = state.repo ?: return
    var epg by remember(ch.id) { mutableStateOf<List<EpgEntry>?>(null) }
    val now = rememberNow(30_000L)
    LaunchedEffect(ch.id) {
        delay(250)
        epg = try {
            repo.shortEpg(ch)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(Pal.Surface.copy(alpha = 0.7f), RoundedCornerShape(18.dp))
            .padding(26.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(ch.logo, ch.name, 96.dp)
            Spacer(Modifier.width(18.dp))
            Column {
                Text(ch.num.toString(), color = Pal.Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(ch.name, color = Pal.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                repo.cat(Kind.LIVE, ch.categoryId)?.let { Text(it.name, color = Pal.Sub, fontSize = 14.sp, maxLines = 1) }
            }
        }
        Spacer(Modifier.height(22.dp))
        val e = epg
        when {
            e == null -> LoadingBox(Modifier.fillMaxWidth().height(80.dp))
            e.isEmpty() -> Text(L.t("no_epg"), color = Pal.Sub, fontSize = 16.sp)
            else -> {
                val cur = e.firstOrNull { it.isNow(now) } ?: e.first()
                Text(L.t("now"), color = Pal.Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(
                    "${fmtTime(cur.start)} – ${fmtTime(cur.end)}  ${cur.title}",
                    color = Pal.Text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                )
                Spacer(Modifier.height(8.dp))
                ProgressBar(cur.progress(now), Modifier.fillMaxWidth())
                if (cur.desc.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Text(cur.desc, color = Pal.Sub, fontSize = 14.sp, maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
                e.filter { it.start >= cur.end }.take(2).forEach { n ->
                    Spacer(Modifier.height(14.dp))
                    Text(L.t("next"), color = Pal.Sub, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${fmtTime(n.start)} – ${fmtTime(n.end)}  ${n.title}",
                        color = Pal.Text, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            TvButton(L.t("watch"), { state.playChannel(list, ch) }, icon = Icons.Filled.PlayArrow, primary = true)
            if (ch.hasArchive && repo.isXtream) {
                TvButton(L.t("catchup"), {
                    state.pendingFocusId = "ch_${ch.id}"
                    state.push(Screen.Catchup(ch))
                }, icon = DIcons.Archive)
            }
        }
    }
}
