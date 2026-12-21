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
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.dergah.tv.data.Channel
import de.dergah.tv.data.EpgEntry
import de.dergah.tv.data.PlayItem
import de.dergah.tv.data.Reminder
import de.dergah.tv.i18n.L
import kotlinx.coroutines.CancellationException

private const val SLOT_MS = 30 * 60_000L
private const val WINDOW_MS = 150 * 60_000L
private const val DP_PER_MIN = 5.6f

private fun floorSlot(t: Long) = t - (t % SLOT_MS)

@Composable
fun GuideSection(state: AppState) {
    val repo = state.repo ?: return
    @Suppress("UNUSED_VARIABLE") val v = state.store.version
    var selCat by rememberSaveable { mutableStateOf(CAT_FAV) }
    var windowStart by rememberSaveable { mutableLongStateOf(floorSlot(System.currentTimeMillis())) }
    val cats = liveCategories(state)
    val channels = remember(selCat, v, repo) {
        val l = channelsFor(state, selCat)
        if (l.isEmpty() && selCat == CAT_FAV) channelsFor(state, CAT_ALL) else l
    }
    val now = rememberNow(30_000L)
    val windowEnd = windowStart + WINDOW_MS

    Column(
        Modifier
            .fillMaxSize()
            .padding(top = 24.dp, end = 20.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 8.dp)) {
            SectionTitle(L.t("nav_guide"))
            Spacer(Modifier.width(18.dp))
            Text(fmtDate(windowStart), color = Pal.Sub, fontSize = 16.sp)
            Spacer(Modifier.weight(1f))
            Text(L.t("guide_hint"), color = Pal.Sub, fontSize = 13.sp)
        }
        Spacer(Modifier.height(10.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)) {
            items(cats, key = { it.id }) { c ->
                TvButton(c.name.take(28), {
                    if (c.id == CAT_ALL || c.id == CAT_FAV || c.id.startsWith(CAT_LIST)) selCat = c.id
                    else state.withCategory(c) { selCat = c.id }
                }, selected = c.id == selCat)
            }
        }
        Spacer(Modifier.height(8.dp))
        // Zeitleiste
        Row(Modifier.padding(start = 6.dp)) {
            Spacer(Modifier.width(220.dp))
            var t = windowStart
            while (t < windowEnd) {
                Box(Modifier.width((30 * DP_PER_MIN).dp)) {
                    Text(fmtTime(t), color = if (now in t until t + SLOT_MS) Pal.Gold else Pal.Sub, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                t += SLOT_MS
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(5.dp), contentPadding = PaddingValues(start = 6.dp, bottom = 30.dp)) {
            items(channels, key = { it.id }) { ch ->
                GuideRow(
                    state = state,
                    ch = ch,
                    list = channels,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    now = now,
                    onShift = { delta ->
                        val minStart = floorSlot(System.currentTimeMillis()) - 7 * 86_400_000L
                        val maxStart = floorSlot(System.currentTimeMillis()) + 2 * 86_400_000L
                        windowStart = (windowStart + delta).coerceIn(minStart, maxStart)
                    },
                )
            }
        }
    }
}

@Composable
private fun GuideRow(
    state: AppState,
    ch: Channel,
    list: List<Channel>,
    windowStart: Long,
    windowEnd: Long,
    now: Long,
    onShift: (Long) -> Unit,
) {
    val repo = state.repo ?: return
    var epg by remember(ch.id) { mutableStateOf<List<EpgEntry>?>(null) }
    LaunchedEffect(ch.id, repo.xmltvVersion) {
        epg = try {
            repo.fullEpg(ch)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
    }
    Row(Modifier.height(58.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier
                .width(214.dp)
                .fillMaxHeight()
                .background(Pal.Surface.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(ch.num.toString(), color = Pal.Sub, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(38.dp))
            ChannelLogo(ch.logo, ch.name, 38.dp)
            Spacer(Modifier.width(8.dp))
            Text(ch.name, color = Pal.Text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(6.dp))
        val items = (epg ?: emptyList()).filter { it.end > windowStart && it.start < windowEnd }
        if (items.isEmpty()) {
            GuideCell(
                title = if (epg == null) L.t("loading") else L.t("no_epg"),
                time = "",
                widthMin = (WINDOW_MS / 60_000).toInt(),
                isNow = true,
                reminder = false,
                onClick = { state.playChannel(list, ch) },
                onKeyLeft = { onShift(-SLOT_MS); true },
                onKeyRight = { onShift(SLOT_MS); true },
            )
        } else {
            var cursor = windowStart
            items.forEachIndexed { i, e ->
                val s = maxOf(e.start, windowStart)
                val en = minOf(e.end, windowEnd)
                if (s > cursor) Spacer(Modifier.width(((s - cursor) / 60_000f * DP_PER_MIN).dp))
                val minutes = ((en - s) / 60_000).toInt().coerceAtLeast(1)
                val isNow = e.isNow(now)
                val isPast = e.end <= now
                val reminder = !isPast && !isNow && state.store.hasReminder(state.pid, ch.id, e.start)
                val first = i == 0
                val last = i == items.lastIndex
                GuideCell(
                    title = e.title,
                    time = "${fmtTime(e.start)} – ${fmtTime(e.end)}",
                    widthMin = minutes,
                    isNow = isNow,
                    isPast = isPast,
                    reminder = reminder,
                    onClick = {
                        when {
                            isNow -> state.playChannel(list, ch)
                            isPast -> {
                                if (ch.hasArchive && repo.isXtream) {
                                    state.push(
                                        Screen.VodPlayer(
                                            PlayItem(url = repo.catchupUrl(ch, e), title = e.title, subtitle = "${ch.name} · ${fmtDate(e.start)} ${fmtTime(e.start)}", kind = "catchup")
                                        )
                                    )
                                } else {
                                    state.showToast(L.t("no_archive"))
                                }
                            }
                            else -> {
                                val set = state.store.toggleReminder(Reminder(state.pid, ch.id, ch.name, e.title, e.start, e.end))
                                state.showToast(if (set) L.f("reminder_set", e.title, fmtTime(e.start)) else L.t("reminder_removed"))
                            }
                        }
                    },
                    onKeyLeft = {
                        if (first && e.start <= windowStart) {
                            onShift(-SLOT_MS); true
                        } else {
                            false
                        }
                    },
                    onKeyRight = {
                        if (last && e.end >= windowEnd) {
                            onShift(SLOT_MS); true
                        } else {
                            false
                        }
                    },
                )
                cursor = en
            }
        }
    }
}

@Composable
private fun GuideCell(
    title: String,
    time: String,
    widthMin: Int,
    isNow: Boolean,
    isPast: Boolean = false,
    reminder: Boolean,
    onClick: () -> Unit,
    onKeyLeft: () -> Boolean,
    onKeyRight: () -> Boolean,
) {
    val w = (widthMin * DP_PER_MIN).dp - 3.dp
    Box(Modifier.width((widthMin * DP_PER_MIN).dp).fillMaxHeight()) {
        Focusable(
            onClick = onClick,
            modifier = Modifier
                .width(if (w > 4.dp) w else 4.dp)
                .fillMaxHeight()
                .onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    when (e.nativeKeyEvent.keyCode) {
                        android.view.KeyEvent.KEYCODE_DPAD_LEFT -> onKeyLeft()
                        android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> onKeyRight()
                        else -> false
                    }
                },
            shape = RoundedCornerShape(8.dp),
            scale = 1.0f,
            bg = when {
                isNow -> Pal.Emerald.copy(alpha = 0.22f)
                isPast -> Pal.Surface.copy(alpha = 0.5f)
                else -> Pal.Surface2.copy(alpha = 0.85f)
            },
            focusedBg = Pal.Focus,
        ) { f ->
            Column(Modifier.padding(horizontal = 8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (reminder) {
                        Icon(Icons.Filled.Notifications, null, tint = Pal.Gold, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        title, color = if (isPast && !f) Pal.Sub else Pal.Text, fontSize = 14.sp,
                        fontWeight = if (isNow) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (time.isNotBlank() && widthMin >= 25) {
                    Text(time, color = if (isNow) Pal.Gold else Pal.Sub, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

@Suppress("unused")
private val unusedColor = Color.Transparent
