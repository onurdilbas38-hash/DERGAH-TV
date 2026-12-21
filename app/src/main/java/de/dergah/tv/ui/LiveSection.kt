package de.dergah.tv.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import de.dergah.tv.player.PreviewPlayer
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
import androidx.compose.material.icons.filled.Add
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
const val CAT_LIST = "__list_"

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
        else -> {
            if (catId.startsWith(CAT_LIST)) {
                val l = state.store.lists(state.pid).firstOrNull { it.id == catId.removePrefix(CAT_LIST) }
                l?.ids?.mapNotNull { repo.channelMap[it] }?.filter { it.categoryId !in hidden } ?: emptyList()
            } else {
                repo.channels.filter { it.categoryId == catId }
            }
        }
    }
}

/** Alle Live-Kategorien inkl. Alle, Favoriten und eigener Listen. */
fun liveCategories(state: AppState): List<Category> {
    val lists = state.store.lists(state.pid).map { Category(CAT_LIST + it.id, "☆ " + it.name, Kind.LIVE) }
    return listOf(
        Category(CAT_ALL, L.t("all_channels"), Kind.LIVE),
        Category(CAT_FAV, L.t("favorites"), Kind.LIVE),
    ) + lists + state.visibleCats(Kind.LIVE)
}

private fun isVirtual(id: String) = id == CAT_ALL || id == CAT_FAV || id.startsWith(CAT_LIST)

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

    val cats: List<Category> = liveCategories(state)
    val channels = remember(selCat, v, state.unlockedSession.size, repo) { channelsFor(state, selCat) }
    val favs = store.favIds(state.pid, Kind.LIVE)
    var addToList by remember { mutableStateOf<Channel?>(null) }
    var moveMode by remember { mutableStateOf(false) }
    var movingId by remember { mutableStateOf<String?>(null) }
    var deleteAsk by remember { mutableStateOf(false) }
    val isList = selCat.startsWith(CAT_LIST)
    LaunchedEffect(selCat) {
        moveMode = false
        movingId = null
        deleteAsk = false
    }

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
                    val locked = !isVirtual(c.id) && state.isLocked(c)
                    CategoryItem(c.name, null, c.id == selCat, locked) {
                        if (isVirtual(c.id)) selCat = c.id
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
            if (isList) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(start = 6.dp, bottom = 8.dp)) {
                    TvButton(if (moveMode) L.t("done") else L.t("reorder"), {
                        moveMode = !moveMode
                        movingId = null
                    }, selected = moveMode)
                    if (deleteAsk) {
                        TvButton(L.t("confirm_delete"), {
                            store.deleteList(state.pid, selCat.removePrefix(CAT_LIST))
                            selCat = CAT_ALL
                        }, primary = true)
                    } else {
                        TvButton(L.t("delete_list"), { deleteAsk = true })
                    }
                }
                if (moveMode) Text(L.t("reorder_hint"), color = Pal.Gold, fontSize = 14.sp, modifier = Modifier.padding(start = 10.dp, bottom = 6.dp))
            }
            if (channels.isEmpty()) {
                Text(if (isList) L.t("list_empty") else L.t("no_channels"), color = Pal.Sub, modifier = Modifier.padding(10.dp))
            }
            LazyColumn(state = chState, verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(6.dp)) {
                items(channels, key = { it.id }) { ch ->
                    val moving = movingId == ch.id
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Focusable(
                            onClick = {
                                if (moveMode) movingId = if (moving) null else ch.id
                                else state.playChannel(channels, ch)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(62.dp)
                                .onPreviewKeyEvent { e ->
                                    if (!moving || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when (e.nativeKeyEvent.keyCode) {
                                        android.view.KeyEvent.KEYCODE_DPAD_UP -> {
                                            store.moveInList(state.pid, selCat.removePrefix(CAT_LIST), ch.id, -1); true
                                        }
                                        android.view.KeyEvent.KEYCODE_DPAD_DOWN -> {
                                            store.moveInList(state.pid, selCat.removePrefix(CAT_LIST), ch.id, 1); true
                                        }
                                        else -> false
                                    }
                                },
                            scale = 1.02f,
                            focusRequester = autoFocus(state, "ch_${ch.id}"),
                            onFocus = { focused = ch },
                            bg = if (moving) Pal.Gold.copy(alpha = 0.35f) else Pal.Surface,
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
                        Focusable(
                            onClick = { addToList = ch },
                            modifier = Modifier.size(62.dp),
                            scale = 1.06f,
                            bg = Color.Transparent,
                            contentAlignment = Alignment.Center,
                        ) { f ->
                            Icon(Icons.Filled.Add, null, tint = if (f) Pal.Text else Pal.Sub, modifier = Modifier.size(24.dp))
                        }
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
    val atl = addToList
    if (atl != null) AddToListDialog(state, atl) { addToList = null }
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
        if (state.store.previewEnabled) {
            var show by remember(ch.id) { mutableStateOf(false) }
            LaunchedEffect(ch.id) {
                delay(800)
                show = true
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(16f / 9f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                ChannelLogo(ch.logo, ch.name, 72.dp)
                if (show) PreviewPlayer(repo.liveUrl(ch), Modifier.fillMaxSize())
            }
            Spacer(Modifier.height(14.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelLogo(ch.logo, ch.name, if (state.store.previewEnabled) 56.dp else 96.dp)
            Spacer(Modifier.width(18.dp))
            Column {
                Text(ch.num.toString(), color = Pal.Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Text(ch.name, color = Pal.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                    Spacer(Modifier.height(8.dp))
                    Text(cur.desc, color = Pal.Sub, fontSize = 14.sp, maxLines = if (state.store.previewEnabled) 2 else 5, overflow = TextOverflow.Ellipsis)
                }
                e.filter { it.start >= cur.end }.take(if (state.store.previewEnabled) 1 else 2).forEach { n ->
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
