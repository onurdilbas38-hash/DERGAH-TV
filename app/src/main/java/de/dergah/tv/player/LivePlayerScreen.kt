package de.dergah.tv.player

import android.view.KeyEvent as AKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import de.dergah.tv.data.Channel
import de.dergah.tv.data.EpgEntry
import de.dergah.tv.data.Kind
import de.dergah.tv.i18n.L
import de.dergah.tv.ui.AppState
import de.dergah.tv.ui.ChannelLogo
import de.dergah.tv.ui.DIcons
import de.dergah.tv.ui.Focusable
import de.dergah.tv.ui.InfoBadge
import de.dergah.tv.ui.Pal
import de.dergah.tv.ui.ProgressBar
import de.dergah.tv.ui.TvButton
import de.dergah.tv.ui.fmtDate
import de.dergah.tv.ui.fmtTime
import de.dergah.tv.ui.rememberNow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
fun LivePlayerScreen(state: AppState, channels: List<Channel>, startIndex: Int) {
    val ctx = LocalContext.current
    val repo = state.repo ?: return
    if (channels.isEmpty()) return
    val store = state.store
    @Suppress("UNUSED_VARIABLE") val v = store.version

    var index by rememberSaveable { mutableIntStateOf(startIndex.coerceIn(0, channels.size - 1)) }
    var prevIndex by remember { mutableIntStateOf(-1) }
    val ch = channels[index.coerceIn(0, channels.size - 1)]

    val player = remember { PlayerFactory.create(ctx, live = true) }
    val stats = remember { StreamStats() }
    var alt by remember { mutableStateOf(false) }
    var playToken by remember { mutableIntStateOf(0) }
    var retries by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var buffering by remember { mutableStateOf(true) }
    var info by remember { mutableStateOf<StreamInfo?>(null) }
    var epg by remember { mutableStateOf<List<EpgEntry>>(emptyList()) }
    var currentUrl by remember { mutableStateOf("") }
    var bannerVisible by remember { mutableStateOf(true) }
    var bannerToken by remember { mutableIntStateOf(0) }
    var listVisible by remember { mutableStateOf(false) }
    var numBuf by remember { mutableStateOf("") }
    var trackType by remember { mutableStateOf<Int?>(null) }
    val rootFr = remember { FocusRequester() }
    val now = rememberNow(15_000L)

    fun showBanner() {
        bannerVisible = true
        bannerToken++
    }

    fun switchTo(i: Int) {
        val n = ((i % channels.size) + channels.size) % channels.size
        if (n != index) {
            prevIndex = index
            index = n
            alt = false
            retries = 0
        }
        showBanner()
    }

    fun urlFor(c: Channel, useAlt: Boolean): String {
        val u = repo.liveUrl(c)
        if (!useAlt || !repo.isXtream) return u
        return when {
            u.endsWith(".ts") -> u.removeSuffix(".ts") + ".m3u8"
            u.endsWith(".m3u8") -> u.removeSuffix(".m3u8") + ".ts"
            else -> u
        }
    }

    // Player-Lebenszyklus
    DisposableEffect(player) {
        player.setVideoFrameMetadataListener(stats)
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) error = null
            }

            override fun onPlayerError(e: PlaybackException) {
                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    player.seekToDefaultPosition()
                    player.prepare()
                    return
                }
                if (!alt) {
                    alt = true
                } else {
                    error = e.errorCodeName
                }
            }
        }
        player.addListener(l)
        onDispose {
            player.removeListener(l)
            player.clearVideoFrameMetadataListener(stats)
            player.release()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var stopped = false
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_STOP) {
                stopped = true
                player.stop()
            } else if (ev == Lifecycle.Event.ON_START && stopped) {
                stopped = false
                player.prepare()
                player.seekToDefaultPosition()
                player.play()
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    // Abspielen bei Senderwechsel / Fallback / Neuversuch
    LaunchedEffect(index, alt, playToken) {
        error = null
        stats.reset()
        info = null
        val c = channels[index.coerceIn(0, channels.size - 1)]
        state.lastLiveChannelId = c.id
        state.pendingFocusId = "ch_${c.id}"
        val url = urlFor(c, alt)
        currentUrl = url
        PlayerFactory.play(player, url, forceHls = alt && !repo.isXtream)
        if (!alt && playToken == 0) store.addRecentChannel(state.pid, c.id)
    }

    // Automatischer Neuversuch
    LaunchedEffect(error) {
        if (error != null && retries < 3) {
            delay(4000)
            retries++
            alt = false
            playToken++
        }
    }

    // EPG
    LaunchedEffect(ch.id) {
        epg = emptyList()
        while (true) {
            epg = try {
                repo.shortEpg(ch)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            delay(60_000)
        }
    }

    // Auflösung / FPS
    LaunchedEffect(Unit) {
        while (true) {
            info = stats.snapshot(player)
            delay(1000)
        }
    }

    LaunchedEffect(bannerToken) {
        if (bannerVisible) {
            delay(6000)
            bannerVisible = false
        }
    }

    LaunchedEffect(numBuf) {
        if (numBuf.isNotEmpty()) {
            delay(1600)
            val n = numBuf.toIntOrNull()
            val target = if (n != null) channels.indexOfFirst { it.num == n } else -1
            if (target >= 0) switchTo(target)
            numBuf = ""
        }
    }

    LaunchedEffect(listVisible, trackType) {
        if (!listVisible && trackType == null) {
            delay(40)
            runCatching { rootFr.requestFocus() }
        }
    }

    BackHandler(enabled = listVisible) { listVisible = false }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFr)
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || listVisible || trackType != null) return@onKeyEvent false
                val code = e.nativeKeyEvent.keyCode
                when (code) {
                    AKeyEvent.KEYCODE_DPAD_UP, AKeyEvent.KEYCODE_CHANNEL_UP, AKeyEvent.KEYCODE_PAGE_UP -> {
                        switchTo(index + 1); true
                    }
                    AKeyEvent.KEYCODE_DPAD_DOWN, AKeyEvent.KEYCODE_CHANNEL_DOWN, AKeyEvent.KEYCODE_PAGE_DOWN -> {
                        switchTo(index - 1); true
                    }
                    AKeyEvent.KEYCODE_DPAD_CENTER, AKeyEvent.KEYCODE_ENTER, AKeyEvent.KEYCODE_NUMPAD_ENTER,
                    AKeyEvent.KEYCODE_DPAD_LEFT, AKeyEvent.KEYCODE_MENU -> {
                        listVisible = true; true
                    }
                    AKeyEvent.KEYCODE_DPAD_RIGHT, AKeyEvent.KEYCODE_INFO, AKeyEvent.KEYCODE_GUIDE -> {
                        if (bannerVisible) bannerVisible = false else showBanner()
                        true
                    }
                    AKeyEvent.KEYCODE_LAST_CHANNEL -> {
                        if (prevIndex >= 0) switchTo(prevIndex)
                        true
                    }
                    else -> {
                        if (code >= AKeyEvent.KEYCODE_0 && code <= AKeyEvent.KEYCODE_9) {
                            if (numBuf.length < 4) numBuf += ('0' + (code - AKeyEvent.KEYCODE_0))
                            true
                        } else {
                            false
                        }
                    }
                }
            }
            .focusable()
    ) {
        PlayerSurface(player, Modifier.fillMaxSize())

        if (buffering && error == null) {
            CircularProgressIndicator(color = Pal.Gold, modifier = Modifier.align(Alignment.Center).size(56.dp))
        }

        val err = error
        if (err != null) {
            Column(
                Modifier
                    .align(Alignment.Center)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.8f))
                    .padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(L.t("channel_unavailable"), color = Pal.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(err, color = Pal.Sub, fontSize = 14.sp)
                Text(if (retries < 3) L.t("retrying") else L.t("switch_hint"), color = Pal.Sub, fontSize = 14.sp)
            }
        }

        // Nummerneingabe
        if (numBuf.isNotEmpty()) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.75f))
                    .padding(horizontal = 28.dp, vertical = 14.dp)
            ) {
                Text(numBuf, color = Pal.Gold, fontSize = 54.sp, fontWeight = FontWeight.Bold)
            }
        }

        AnimatedVisibility(
            visible = bannerVisible && !listVisible,
            enter = fadeIn() + slideInVertically { it / 3 },
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            InfoBanner(state, ch, epg, info, currentUrl, now)
        }

        AnimatedVisibility(
            visible = listVisible,
            enter = fadeIn() + slideInHorizontally { -it / 3 },
            exit = fadeOut() + slideOutHorizontally { -it / 3 },
            modifier = Modifier.align(Alignment.CenterStart),
        ) {
            ChannelListOverlay(
                state = state,
                channels = channels,
                current = index,
                currentChannel = ch,
                onSelect = { i ->
                    listVisible = false
                    switchTo(i)
                },
                onAudio = { trackType = C.TRACK_TYPE_AUDIO },
                onSubtitles = { trackType = C.TRACK_TYPE_TEXT },
            )
        }

        val tt = trackType
        if (tt != null) TrackDialog(player, tt) { trackType = null }
    }
}

@Composable
private fun InfoBanner(
    state: AppState,
    ch: Channel,
    epg: List<EpgEntry>,
    info: StreamInfo?,
    url: String,
    now: Long,
) {
    val repo = state.repo
    val isFav = state.store.isFav(state.pid, Kind.LIVE, ch.id)
    val cur = epg.firstOrNull { it.isNow(now) }
    val next = if (cur != null) epg.firstOrNull { it.start >= cur.end } else epg.firstOrNull { it.start > now }
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f), Color.Black.copy(alpha = 0.95f))))
            .padding(start = 48.dp, end = 48.dp, top = 70.dp, bottom = 34.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(128.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center,
            ) {
                ChannelLogo(ch.logo, ch.name, 120.dp)
            }
            Spacer(Modifier.width(28.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Pal.Gold)
                            .padding(horizontal = 12.dp, vertical = 2.dp)
                    ) {
                        Text(ch.num.toString(), color = Color.Black, fontSize = 22.sp, fontWeight = FontWeight.Black)
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(ch.name, color = Pal.Text, fontSize = 32.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (isFav) {
                        Spacer(Modifier.width(12.dp))
                        Icon(Icons.Filled.Favorite, null, tint = Pal.Gold, modifier = Modifier.size(24.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val i = info
                    val res = i?.resLabel
                    if (i == null || res == null) {
                        InfoBadge(L.t("detecting"))
                    } else {
                        InfoBadge(res, Pal.Gold, Color.Black)
                        InfoBadge("${i.width}×${i.height}")
                        val fps = i.fpsLabel
                        if (fps != null) InfoBadge(fps, Pal.Emerald, Color.Black)
                        val vc = i.vCodec
                        if (vc != null) InfoBadge(vc)
                        val ac = i.aCodec
                        if (ac != null) InfoBadge(if (i.channels > 0) "$ac ${channelsLabel(i.channels)}" else ac)
                    }
                    InfoBadge(if (url.contains(".m3u8", true)) "HLS" else "TS")
                    if (ch.hasArchive) InfoBadge("Catch-up", Pal.Blue, Color.White)
                }
                Spacer(Modifier.height(14.dp))
                if (cur != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${fmtTime(cur.start)} – ${fmtTime(cur.end)}", color = Pal.Gold, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(14.dp))
                        Text(cur.title, color = Pal.Text, fontSize = 21.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        val left = ((cur.end - now) / 60000).coerceAtLeast(0)
                        Text(L.f("min_left", left), color = Pal.Sub, fontSize = 15.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    ProgressBar(cur.progress(now), Modifier.fillMaxWidth(), height = 5.dp)
                } else {
                    Text(L.t("no_epg"), color = Pal.Sub, fontSize = 17.sp)
                }
                if (next != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "${L.t("next")}: ${fmtTime(next.start)}  ${next.title}",
                        color = Pal.Sub, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(32.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(fmtTime(now), color = Pal.Text, fontSize = 46.sp, fontWeight = FontWeight.Light)
                Text(fmtDate(now), color = Pal.Sub, fontSize = 15.sp)
                repo?.cat(Kind.LIVE, ch.categoryId)?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it.name, color = Pal.Sub, fontSize = 14.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun ChannelListOverlay(
    state: AppState,
    channels: List<Channel>,
    current: Int,
    currentChannel: Channel,
    onSelect: (Int) -> Unit,
    onAudio: () -> Unit,
    onSubtitles: () -> Unit,
) {
    val listState = rememberLazyListState()
    val curFr = remember { FocusRequester() }
    val favs = state.store.favIds(state.pid, Kind.LIVE)
    val isFav = currentChannel.id in favs
    LaunchedEffect(Unit) {
        runCatching { listState.scrollToItem((current - 4).coerceAtLeast(0)) }
        delay(60)
        runCatching { curFr.requestFocus() }
    }
    Column(
        Modifier
            .width(480.dp)
            .fillMaxHeight()
            .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.95f), Color.Black.copy(alpha = 0.8f), Color.Transparent)))
            .padding(start = 28.dp, top = 28.dp, end = 40.dp, bottom = 12.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvButton(
                "",
                { state.store.toggleFav(state.pid, Kind.LIVE, currentChannel.id) },
                icon = if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
            )
            TvButton(L.t("audio"), onAudio, icon = DIcons.Audio)
            TvButton(L.t("subs_short"), onSubtitles, icon = DIcons.Subtitles)
        }
        Spacer(Modifier.height(14.dp))
        LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)) {
            itemsIndexed(channels, key = { _, c -> c.id }) { i, c ->
                val playing = i == current
                Focusable(
                    onClick = { onSelect(i) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(58.dp),
                    scale = 1.02f,
                    focusRequester = if (playing) curFr else null,
                    bg = if (playing) Pal.Gold.copy(alpha = 0.18f) else Color.Transparent,
                ) { f ->
                    Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            c.num.toString(), color = if (playing || f) Pal.Gold else Pal.Sub, fontSize = 15.sp,
                            fontWeight = FontWeight.Bold, modifier = Modifier.width(50.dp),
                        )
                        ChannelLogo(c.logo, c.name, 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            c.name, color = if (playing) Pal.Gold else Pal.Text, fontSize = 16.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                        )
                        if (c.id in favs) Icon(Icons.Filled.Favorite, null, tint = Pal.Gold, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
}
