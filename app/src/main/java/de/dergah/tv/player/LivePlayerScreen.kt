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
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import de.dergah.tv.ui.Screen
import de.dergah.tv.ui.SleepTimerDialog
import de.dergah.tv.ui.TvButton
import de.dergah.tv.ui.fmtDate
import de.dergah.tv.ui.fmtDur
import de.dergah.tv.ui.fmtTime
import de.dergah.tv.ui.rememberNow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun LivePlayerScreen(state: AppState, channels: List<Channel>, startIndex: Int) {
    val ctx = LocalContext.current
    val repo = state.repo ?: return
    if (channels.isEmpty()) return
    val store = state.store
    @Suppress("UNUSED_VARIABLE") val v = store.version
    val scope = rememberCoroutineScope()

    var index by rememberSaveable { mutableIntStateOf(startIndex.coerceIn(0, channels.size - 1)) }
    var prevIndex by remember { mutableIntStateOf(-1) }
    val ch = channels[index.coerceIn(0, channels.size - 1)]

    val counter = remember { ByteCounter() }
    val player = remember { PlayerFactory.create(ctx, live = true, counter = counter) }
    val stats = remember { StreamStats() }
    val recorder = remember { TimeshiftRecorder(ctx.cacheDir) }
    var alt by remember { mutableStateOf(false) }
    var playToken by remember { mutableIntStateOf(0) }
    var retries by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var buffering by remember { mutableStateOf(true) }
    var info by remember { mutableStateOf<StreamInfo?>(null) }
    var bitrate by remember { mutableDoubleStateOf(0.0) }
    var bufferMs by remember { mutableLongStateOf(0L) }
    var epg by remember { mutableStateOf<List<EpgEntry>>(emptyList()) }
    var currentUrl by remember { mutableStateOf("") }
    var bannerVisible by remember { mutableStateOf(true) }
    var bannerToken by remember { mutableIntStateOf(0) }
    var listVisible by remember { mutableStateOf(false) }
    var numBuf by remember { mutableStateOf("") }
    var trackType by remember { mutableStateOf<Int?>(null) }
    var sleepPicker by remember { mutableStateOf(false) }
    var backJob by remember { mutableStateOf<Job?>(null) }

    // Live-Pause
    var tsMode by remember { mutableStateOf(false) }      // TS-Aufnahme aktiv
    var paused by remember { mutableStateOf(false) }      // Wiedergabe pausiert
    var tsBaseMs by remember { mutableLongStateOf(0L) }   // Start der aktuellen Wiedergabe in der Aufnahme
    var tsStarted by remember { mutableStateOf(false) }   // Wiedergabe aus der Aufnahme läuft
    var delayMs by remember { mutableLongStateOf(0L) }

    val rootFr = remember { FocusRequester() }
    val now = rememberNow(15_000L)
    val isHls = currentUrl.contains(".m3u8", true) || (alt && !repo.isXtream)

    fun showBanner() {
        bannerVisible = true
        bannerToken++
    }

    fun exitTimeshift() {
        if (tsMode || paused) {
            recorder.clear()
            tsMode = false
            tsStarted = false
            paused = false
            tsBaseMs = 0L
        }
    }

    fun switchTo(i: Int) {
        val n = ((i % channels.size) + channels.size) % channels.size
        if (n != index || tsMode || paused) {
            if (n != index) prevIndex = index
            val wasTs = tsMode || paused
            exitTimeshift()
            if (n == index && wasTs) playToken++
            index = n
            alt = false
            retries = 0
        }
        showBanner()
    }

    fun backToLive() {
        exitTimeshift()
        playToken++
        showBanner()
    }

    fun togglePause() {
        if (!paused) {
            paused = true
            if (isHls) {
                player.pause()
            } else if (!tsMode) {
                // TS: Stream auf den Speicher umleiten
                player.stop()
                tsMode = true
                tsStarted = false
                tsBaseMs = 0L
                recorder.start(currentUrl)
            } else {
                player.pause()
            }
        } else {
            paused = false
            if (tsMode && !tsStarted) {
                tsStarted = true
                recorder.play(player, tsBaseMs)
            } else {
                player.play()
            }
        }
        showBanner()
    }

    fun tsPosition(): Long = tsBaseMs + if (tsStarted) player.currentPosition else 0L

    fun tsSeek(deltaMs: Long) {
        if (!tsMode) return
        val maxMs = (recorder.elapsedMs() - 4_000L).coerceAtLeast(0L)
        val target = (tsPosition() + deltaMs).coerceIn(0L, maxMs)
        if (deltaMs > 0 && target >= maxMs) {
            backToLive(); return
        }
        tsBaseMs = target
        tsStarted = true
        paused = false
        recorder.play(player, target)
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

    DisposableEffect(player) {
        player.setVideoFrameMetadataListener(stats)
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) error = null
                if (playbackState == Player.STATE_ENDED && tsMode) backToLive()
            }

            override fun onPlayerError(e: PlaybackException) {
                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    player.seekToDefaultPosition()
                    player.prepare()
                    return
                }
                if (tsMode) {
                    backToLive(); return
                }
                if (!alt) alt = true else error = e.errorCodeName
            }
        }
        player.addListener(l)
        onDispose {
            player.removeListener(l)
            player.clearVideoFrameMetadataListener(stats)
            player.release()
            recorder.clear()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        var stopped = false
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_STOP) {
                stopped = true
                exitTimeshift()
                player.stop()
            } else if (ev == Lifecycle.Event.ON_START && stopped) {
                stopped = false
                playToken++
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    // Abspielen bei Senderwechsel / Fallback / Neuversuch
    LaunchedEffect(index, alt, playToken) {
        error = null
        stats.reset()
        counter.reset()
        info = null
        val c = channels[index.coerceIn(0, channels.size - 1)]
        state.lastLiveChannelId = c.id
        state.pendingFocusId = "ch_${c.id}"
        store.setLastChannel(state.pid, c.id)
        val url = urlFor(c, alt)
        currentUrl = url
        PlayerFactory.play(player, url, forceHls = alt && !repo.isXtream)
        if (!alt && retries == 0) store.addRecentChannel(state.pid, c.id)
    }

    LaunchedEffect(error) {
        if (error != null && retries < 3) {
            delay(4000)
            retries++
            alt = false
            playToken++
        }
    }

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

    // Auflösung / FPS / Datenrate / Puffer / Zeitversatz
    LaunchedEffect(Unit) {
        while (true) {
            info = stats.snapshot(player)
            bitrate = counter.sampleBitsPerSecond()
            bufferMs = player.totalBufferedDuration
            delayMs = if (tsMode) (recorder.elapsedMs() - tsPosition()).coerceAtLeast(0L) else 0L
            if (tsMode && recorder.failed && !tsStarted) {
                state.showToast(L.t("timeshift_failed"))
                backToLive()
            }
            delay(1000)
        }
    }

    LaunchedEffect(bannerToken) {
        if (bannerVisible && !paused) {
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

    LaunchedEffect(listVisible, trackType, sleepPicker) {
        if (!listVisible && trackType == null && !sleepPicker) {
            delay(40)
            runCatching { rootFr.requestFocus() }
        }
    }

    BackHandler(enabled = listVisible) { listVisible = false }
    BackHandler(enabled = !listVisible && (tsMode || paused)) { backToLive() }
    // Zweimal kurz Zurück = vorheriger Sender, einmal = beenden
    BackHandler(enabled = !listVisible && !tsMode && !paused) {
        val j = backJob
        if (j != null && j.isActive) {
            j.cancel()
            backJob = null
            if (prevIndex >= 0) switchTo(prevIndex)
        } else {
            backJob = scope.launch {
                delay(450)
                state.pop()
            }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFr)
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || listVisible || trackType != null || sleepPicker) return@onKeyEvent false
                val code = e.nativeKeyEvent.keyCode
                // Medientasten
                when (code) {
                    AKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        togglePause(); return@onKeyEvent true
                    }
                    AKeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        if (!paused) togglePause(); return@onKeyEvent true
                    }
                    AKeyEvent.KEYCODE_MEDIA_PLAY -> {
                        if (paused) togglePause(); return@onKeyEvent true
                    }
                    AKeyEvent.KEYCODE_MEDIA_REWIND -> {
                        if (tsMode) tsSeek(-30_000); return@onKeyEvent true
                    }
                    AKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        if (tsMode) tsSeek(30_000); return@onKeyEvent true
                    }
                }
                // Im zeitversetzten Modus: OK = Pause, Links/Rechts = spulen
                if (tsMode || paused) {
                    when (code) {
                        AKeyEvent.KEYCODE_DPAD_CENTER, AKeyEvent.KEYCODE_ENTER, AKeyEvent.KEYCODE_NUMPAD_ENTER -> {
                            togglePause(); return@onKeyEvent true
                        }
                        AKeyEvent.KEYCODE_DPAD_LEFT -> {
                            if (tsMode) tsSeek(-30_000); return@onKeyEvent true
                        }
                        AKeyEvent.KEYCODE_DPAD_RIGHT -> {
                            if (tsMode) tsSeek(30_000); return@onKeyEvent true
                        }
                    }
                }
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
        PlayerSurface(player, Modifier.fillMaxSize(), aspect = store.aspect)

        if (buffering && error == null && !(paused && !tsStarted)) {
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

        // Pause / Zeitversatz
        if (paused || tsMode) {
            Row(
                Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 30.dp)
                    .clip(RoundedCornerShape(30.dp))
                    .background(Color.Black.copy(alpha = 0.75f))
                    .padding(horizontal = 24.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(if (paused) DIcons.Pause else Icons.Filled.PlayArrow, null, tint = Pal.Gold, modifier = Modifier.size(26.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    if (paused) L.t("live_paused") else L.t("timeshifted"),
                    color = Pal.Text, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                )
                if (tsMode) {
                    Spacer(Modifier.width(12.dp))
                    Text("−" + fmtDur(delayMs), color = Pal.Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(16.dp))
                Text(
                    if (tsMode) L.t("ts_keys") else L.t("pause_keys"),
                    color = Pal.Sub, fontSize = 14.sp,
                )
            }
        }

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
            InfoBanner(state, ch, epg, info, currentUrl, now, bitrate, bufferMs)
        }

        AnimatedVisibility(
            visible = listVisible,
            enter = fadeIn() + slideInHorizontally { -it / 3 },
            exit = fadeOut() + slideOutHorizontally { -it / 3 },
            modifier = Modifier.fillMaxSize(),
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
                onPause = {
                    listVisible = false
                    togglePause()
                },
                onAspect = { store.aspect = (store.aspect + 1) % 3 },
                onSleep = { sleepPicker = true },
                onExternal = {
                    listVisible = false
                    exitTimeshift()
                    player.stop()
                    state.openExternal(currentUrl, ch.name)
                },
                onMultiview = {
                    listVisible = false
                    exitTimeshift()
                    player.stop()
                    state.push(Screen.Multiview(channels, ch))
                },
            )
        }

        val tt = trackType
        if (tt != null) TrackDialog(player, tt) { trackType = null }
        if (sleepPicker) SleepTimerDialog(state) { sleepPicker = false }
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
    bitrate: Double,
    bufferMs: Long,
) {
    val repo = state.repo
    val isFav = state.store.isFav(state.pid, Kind.LIVE, ch.id)
    val cur = epg.firstOrNull { it.isNow(now) }
    val next = if (cur != null) epg.firstOrNull { it.start >= cur.end } else epg.firstOrNull { it.start > now }
    Box(
        Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f), Color.Black.copy(alpha = 0.95f))))
            .padding(start = 48.dp, end = 48.dp, top = 50.dp, bottom = 30.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(110.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center,
            ) {
                ChannelLogo(ch.logo, ch.name, 104.dp)
            }
            Spacer(Modifier.width(26.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Pal.Gold)
                            .padding(horizontal = 12.dp, vertical = 2.dp)
                    ) {
                        Text(ch.num.toString(), color = Color.Black, fontSize = 20.sp, fontWeight = FontWeight.Black)
                    }
                    Spacer(Modifier.width(14.dp))
                    Text(ch.name, color = Pal.Text, fontSize = 28.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (isFav) {
                        Spacer(Modifier.width(12.dp))
                        Icon(Icons.Filled.Favorite, null, tint = Pal.Gold, modifier = Modifier.size(22.dp))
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
                    bitrateLabel(bitrate)?.let { InfoBadge(it) }
                    if (bufferMs > 0) InfoBadge("${L.t("buffer")} ${bufferMs / 1000} s")
                    if (ch.hasArchive) InfoBadge("Catch-up", Pal.Blue, Color.White)
                }
                Spacer(Modifier.height(12.dp))
                if (cur != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${fmtTime(cur.start)} – ${fmtTime(cur.end)}", color = Pal.Gold, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(14.dp))
                        Text(cur.title, color = Pal.Text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        val left = ((cur.end - now) / 60000).coerceAtLeast(0)
                        Text(L.f("min_left", left), color = Pal.Sub, fontSize = 15.sp)
                    }
                    Spacer(Modifier.height(8.dp))
                    ProgressBar(cur.progress(now), Modifier.fillMaxWidth(), height = 5.dp)
                } else {
                    Text(L.t("no_epg"), color = Pal.Sub, fontSize = 17.sp)
                }
                if (next != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${L.t("next")}: ${fmtTime(next.start)}  ${next.title}",
                        color = Pal.Sub, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.width(30.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(fmtTime(now), color = Pal.Text, fontSize = 42.sp, fontWeight = FontWeight.Light)
                Text(fmtDate(now), color = Pal.Sub, fontSize = 15.sp)
                repo?.cat(Kind.LIVE, ch.categoryId)?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it.name, color = Pal.Sub, fontSize = 14.sp, maxLines = 1)
                }
                val sleep = state.sleepAt
                if (sleep != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(L.f("sleep_active", ((sleep - now) / 60_000).coerceAtLeast(0)), color = Pal.Gold, fontSize = 14.sp)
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
    onPause: () -> Unit,
    onAspect: () -> Unit,
    onSleep: () -> Unit,
    onExternal: () -> Unit,
    onMultiview: () -> Unit,
) {
    val listState = rememberLazyListState()
    val curFr = remember { FocusRequester() }
    val favs = state.store.favIds(state.pid, Kind.LIVE)
    val isFav = currentChannel.id in favs
    var focusedCh by remember { mutableStateOf<Channel?>(null) }
    val repo = state.repo
    val maxConn = repo?.account?.maxConnections?.toIntOrNull() ?: 1
    val previewAllowed = state.store.previewEnabled && repo != null && repo.isXtream && maxConn >= 2

    LaunchedEffect(Unit) {
        runCatching { listState.scrollToItem((current - 4).coerceAtLeast(0)) }
        delay(60)
        runCatching { curFr.requestFocus() }
    }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .width(500.dp)
                .fillMaxHeight()
                .background(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 0.95f), Color.Black.copy(alpha = 0.85f), Color.Transparent)))
                .padding(start = 28.dp, top = 24.dp, end = 40.dp, bottom = 12.dp)
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 2.dp)) {
                item {
                    TvButton(
                        "", { state.store.toggleFav(state.pid, Kind.LIVE, currentChannel.id) },
                        icon = if (isFav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                    )
                }
                item { TvButton(L.t("live_pause"), onPause, icon = DIcons.Pause) }
                item { TvButton(L.t("audio"), onAudio, icon = DIcons.Audio) }
                item { TvButton(L.t("subs_short"), onSubtitles, icon = DIcons.Subtitles) }
                item { TvButton(L.t(aspectLabelKey(state.store.aspect)), onAspect) }
                item { TvButton(L.t("multiview"), onMultiview) }
                item { TvButton(L.t("sleep_timer"), onSleep) }
                item { TvButton(L.t("external_player"), onExternal) }
            }
            Spacer(Modifier.height(10.dp))
            LazyColumn(state = listState, verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 4.dp)) {
                itemsIndexed(channels, key = { _, c -> c.id }) { i, c ->
                    val playing = i == current
                    Focusable(
                        onClick = { onSelect(i) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        scale = 1.02f,
                        focusRequester = if (playing) curFr else null,
                        onFocus = { focusedCh = c },
                        bg = if (playing) Pal.Gold.copy(alpha = 0.18f) else Color.Transparent,
                    ) { f ->
                        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                c.num.toString(), color = if (playing || f) Pal.Gold else Pal.Sub, fontSize = 15.sp,
                                fontWeight = FontWeight.Bold, modifier = Modifier.width(50.dp),
                            )
                            ChannelLogo(c.logo, c.name, 38.dp)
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
        // Mini-Vorschau des markierten Senders (nur wenn der Zugang mehrere Verbindungen erlaubt)
        val fc = focusedCh
        if (previewAllowed && fc != null && fc.id != currentChannel.id && repo != null) {
            var show by remember(fc.id) { mutableStateOf(false) }
            LaunchedEffect(fc.id) {
                delay(900)
                show = true
            }
            Column(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(36.dp)
                    .width(420.dp)
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(236.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black)
                        .border(2.dp, Pal.Gold, RoundedCornerShape(14.dp))
                ) {
                    if (show) PreviewPlayer(repo.liveUrl(fc), Modifier.fillMaxSize())
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "${fc.num}  ${fc.name}", color = Pal.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.6f)).padding(6.dp),
                )
            }
        }
    }
}
