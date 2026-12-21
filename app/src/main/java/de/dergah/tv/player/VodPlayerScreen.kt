package de.dergah.tv.player

import android.view.KeyEvent as AKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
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
import de.dergah.tv.data.PlayItem
import de.dergah.tv.data.ResumeEntry
import de.dergah.tv.i18n.L
import de.dergah.tv.ui.AppState
import de.dergah.tv.ui.DIcons
import de.dergah.tv.ui.Pal
import de.dergah.tv.ui.ProgressBar
import de.dergah.tv.ui.TvButton
import de.dergah.tv.ui.SleepTimerDialog
import de.dergah.tv.ui.fmtDur
import de.dergah.tv.ui.fmtTime
import de.dergah.tv.ui.rememberNow
import kotlinx.coroutines.delay

@Composable
fun VodPlayerScreen(state: AppState, startItem: PlayItem) {
    val ctx = LocalContext.current
    val store = state.store
    @Suppress("UNUSED_VARIABLE") val v = store.version
    val player = remember { PlayerFactory.create(ctx, live = false) }
    var item by remember { mutableStateOf(startItem) }
    var nextItem by remember { mutableStateOf<PlayItem?>(null) }
    var nextCancelled by remember { mutableStateOf(false) }
    var nextCountdown by remember { mutableIntStateOf(-1) }
    var introSkipped by remember { mutableStateOf(false) }
    var sleepPicker by remember { mutableStateOf(false) }
    val nextFr = remember { FocusRequester() }

    var pos by remember { mutableLongStateOf(item.startPos) }
    var dur by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var controls by remember { mutableStateOf(true) }
    var controlsToken by remember { mutableIntStateOf(0) }
    var trackType by remember { mutableStateOf<Int?>(null) }
    var rootFocused by remember { mutableStateOf(false) }
    var seekTarget by remember { mutableStateOf<Long?>(null) }
    var hlsTried by remember { mutableStateOf(false) }
    val rootFr = remember { FocusRequester() }
    val playFr = remember { FocusRequester() }
    var focusControls by remember { mutableIntStateOf(0) }
    LaunchedEffect(focusControls) {
        if (focusControls > 0) {
            delay(120)
            runCatching { playFr.requestFocus() }
        }
    }
    val now = rememberNow(30_000L)

    fun showControls() {
        controls = true
        controlsToken++
    }

    fun save() {
        if (item.kind == "catchup" || item.id.isBlank()) return
        val d = player.duration
        val p = player.currentPosition
        if (d <= 0 || p < 5_000) return
        if (p > d * 0.95) {
            store.removeResume(state.pid, item.kind, item.id)
        } else {
            store.saveResume(
                state.pid,
                ResumeEntry(
                    kind = item.kind, id = item.id, title = item.title, subtitle = item.subtitle,
                    poster = item.poster, ext = item.ext, seriesId = item.seriesId,
                    pos = p, dur = d, updated = System.currentTimeMillis(),
                )
            )
        }
    }

    fun togglePlay() {
        if (player.isPlaying) player.pause() else player.play()
        showControls()
    }

    fun playNext() {
        val n = nextItem ?: return
        save()
        if (item.id.isNotBlank()) store.removeResume(state.pid, item.kind, item.id)
        item = n
        nextItem = null
        nextCountdown = -1
        nextCancelled = false
        introSkipped = false
        hlsTried = false
        error = null
        PlayerFactory.play(player, n.url, startMs = n.startPos)
        showControls()
    }

    fun seekBy(deltaMs: Long) {
        val base = seekTarget ?: player.currentPosition
        val max = if (player.duration > 0) player.duration - 1000 else Long.MAX_VALUE
        seekTarget = (base + deltaMs).coerceIn(0L, max)
        showControls()
    }

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                buffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) error = null
                if (playbackState == Player.STATE_ENDED) {
                    if (item.kind != "catchup" && item.id.isNotBlank()) store.removeResume(state.pid, item.kind, item.id)
                    if (nextItem != null && !nextCancelled) playNext() else state.pop()
                }
            }

            override fun onPlayerError(e: PlaybackException) {
                if (!hlsTried && !item.url.contains(".m3u8", true)) {
                    hlsTried = true
                    val p = player.currentPosition
                    PlayerFactory.play(player, item.url, forceHls = true, startMs = p)
                } else {
                    error = e.errorCodeName
                }
            }
        }
        player.addListener(l)
        PlayerFactory.play(player, startItem.url, startMs = startItem.startPos)
        onDispose {
            save()
            player.removeListener(l)
            player.release()
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_STOP) {
                save()
                player.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            pos = player.currentPosition
            dur = player.duration.coerceAtLeast(0L)
            if (nextItem != null && !nextCancelled && nextCountdown < 0 && dur > 60_000 && dur - pos in 1..15_000) {
                nextCountdown = 10
            }
            delay(500)
            tick++
            if (tick % 30 == 0) save()
        }
    }

    // Nächste Folge ermitteln
    LaunchedEffect(item.id) {
        nextItem = null
        if (item.kind == "episode") nextItem = findNextEpisode(state, item)
    }

    LaunchedEffect(nextCountdown) {
        if (nextCountdown > 0) {
            if (nextCountdown == 10) runCatching { nextFr.requestFocus() }
            delay(1000)
            nextCountdown--
        } else if (nextCountdown == 0) {
            playNext()
        }
    }

    LaunchedEffect(seekTarget) {
        val t = seekTarget
        if (t != null) {
            delay(650)
            player.seekTo(t)
            seekTarget = null
        }
    }

    LaunchedEffect(controlsToken, playing) {
        if (controls && playing) {
            delay(5000)
            controls = false
            runCatching { rootFr.requestFocus() }
        }
    }

    LaunchedEffect(trackType, sleepPicker) {
        if (trackType == null && !sleepPicker) {
            delay(40)
            runCatching { rootFr.requestFocus() }
        }
    }

    val skipVisible = item.kind == "episode" && !introSkipped && pos in 5_000L..240_000L

    BackHandler(enabled = !rootFocused && trackType == null && !sleepPicker) {
        if (nextCountdown > 0) {
            nextCountdown = -1
            nextCancelled = true
        }
        runCatching { rootFr.requestFocus() }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || trackType != null || sleepPicker) return@onPreviewKeyEvent false
                when (e.nativeKeyEvent.keyCode) {
                    AKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                        togglePlay(); true
                    }
                    AKeyEvent.KEYCODE_MEDIA_PLAY -> {
                        player.play(); showControls(); true
                    }
                    AKeyEvent.KEYCODE_MEDIA_PAUSE -> {
                        player.pause(); showControls(); true
                    }
                    AKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                        seekBy(30_000); true
                    }
                    AKeyEvent.KEYCODE_MEDIA_REWIND -> {
                        seekBy(-30_000); true
                    }
                    else -> false
                }
            }
            .focusRequester(rootFr)
            .onFocusChanged { rootFocused = it.isFocused }
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || !rootFocused) return@onKeyEvent false
                val rep = e.nativeKeyEvent.repeatCount
                val step = when {
                    rep < 3 -> 10_000L
                    rep < 12 -> 30_000L
                    else -> 60_000L
                }
                when (e.nativeKeyEvent.keyCode) {
                    AKeyEvent.KEYCODE_DPAD_CENTER, AKeyEvent.KEYCODE_ENTER, AKeyEvent.KEYCODE_NUMPAD_ENTER, AKeyEvent.KEYCODE_SPACE -> {
                        if (skipVisible) {
                            introSkipped = true
                            seekTarget = player.currentPosition + 85_000L
                        } else {
                            togglePlay()
                        }
                        true
                    }
                    AKeyEvent.KEYCODE_DPAD_LEFT -> {
                        seekBy(-step); true
                    }
                    AKeyEvent.KEYCODE_DPAD_RIGHT -> {
                        seekBy(step); true
                    }
                    AKeyEvent.KEYCODE_DPAD_UP, AKeyEvent.KEYCODE_DPAD_DOWN, AKeyEvent.KEYCODE_MENU -> {
                        showControls()
                        focusControls++
                        true
                    }
                    else -> false
                }
            }
            .focusable()
    ) {
        PlayerSurface(player, Modifier.fillMaxSize(), aspect = store.aspect)

        if (buffering && error == null) {
            CircularProgressIndicator(color = Pal.Gold, modifier = Modifier.align(Alignment.Center).size(56.dp))
        } else if (!playing && error == null && seekTarget == null) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(96.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.55f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(DIcons.Pause, null, tint = Color.White, modifier = Modifier.size(52.dp))
            }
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
                Text(L.t("play_error"), color = Pal.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Text(err, color = Pal.Sub, fontSize = 14.sp)
            }
        }

        AnimatedVisibility(
            visible = controls || seekTarget != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(Modifier.fillMaxSize()) {
                // oben
                Row(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent)))
                        .padding(horizontal = 48.dp, vertical = 30.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Column(Modifier.weight(1f)) {
                        if (item.subtitle.isNotBlank()) Text(item.subtitle, color = Pal.Gold, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                        Text(item.title, color = Pal.Text, fontSize = 30.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(fmtTime(now), color = Pal.Text, fontSize = 30.sp, fontWeight = FontWeight.Light)
                }
                // unten
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f))))
                        .padding(start = 48.dp, end = 48.dp, top = 60.dp, bottom = 30.dp)
                ) {
                    val shown = seekTarget ?: pos
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(fmtDur(shown), color = if (seekTarget != null) Pal.Gold else Pal.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.width(16.dp))
                        ProgressBar(
                            if (dur > 0) shown.toFloat() / dur else 0f,
                            Modifier.weight(1f),
                            height = 6.dp,
                        )
                        Spacer(Modifier.width(16.dp))
                        Text(if (dur > 0) fmtDur(dur) else "--:--", color = Pal.Sub, fontSize = 17.sp)
                    }
                    if (dur > 0) {
                        Text(
                            L.t("ends_at") + " " + fmtTime(System.currentTimeMillis() + (dur - shown).coerceAtLeast(0)),
                            color = Pal.Sub, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 6.dp, horizontal = 2.dp)) {
                        item {
                            TvButton(
                                if (playing) L.t("pause") else L.t("play"),
                                { togglePlay() },
                                icon = if (playing) DIcons.Pause else Icons.Filled.PlayArrow,
                                focusRequester = playFr,
                            )
                        }
                        item { TvButton("-30s", { seekBy(-30_000) }) }
                        item { TvButton("+30s", { seekBy(30_000) }) }
                        if (nextItem != null) item { TvButton(L.t("next_episode"), { playNext() }) }
                        item { TvButton(L.t("audio"), { trackType = C.TRACK_TYPE_AUDIO }, icon = DIcons.Audio) }
                        item { TvButton(L.t("subs_short"), { trackType = C.TRACK_TYPE_TEXT }, icon = DIcons.Subtitles) }
                        item { TvButton(L.t(aspectLabelKey(store.aspect)), { store.aspect = (store.aspect + 1) % 3 }) }
                        item { TvButton(L.t("sleep_timer"), { sleepPicker = true }) }
                        item {
                            TvButton(L.t("external_player"), {
                                save()
                                player.pause()
                                state.openExternal(item.url, item.title)
                            })
                        }
                    }
                }
            }
        }

        // Intro überspringen
        if (skipVisible && nextCountdown < 0) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 48.dp, bottom = if (controls) 190.dp else 60.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color.White)
                    .padding(horizontal = 22.dp, vertical = 12.dp)
            ) {
                Text(L.t("skip_intro"), color = Color.Black, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }

        // Nächste Folge
        val ni = nextItem
        if (ni != null && nextCountdown > 0) {
            Column(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 48.dp, bottom = 60.dp)
                    .width(420.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(Pal.Surface.copy(alpha = 0.96f))
                    .padding(22.dp)
            ) {
                Text(L.f("next_in", nextCountdown), color = Pal.Gold, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Text(ni.subtitle, color = Pal.Sub, fontSize = 14.sp, maxLines = 1)
                Text(ni.title, color = Pal.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvButton(L.t("play_now"), { playNext() }, icon = Icons.Filled.PlayArrow, primary = true, focusRequester = nextFr)
                    TvButton(L.t("cancel"), {
                        nextCountdown = -1
                        nextCancelled = true
                        runCatching { rootFr.requestFocus() }
                    })
                }
            }
        }

        val tt = trackType
        if (tt != null) TrackDialog(player, tt) { trackType = null }
        if (sleepPicker) SleepTimerDialog(state) { sleepPicker = false }
    }
}

/** Sucht die nächste Folge einer Serie. */
suspend fun findNextEpisode(state: AppState, item: PlayItem): PlayItem? {
    val repo = state.repo ?: return null
    val s = repo.seriesMap[item.seriesId] ?: return null
    val info = try {
        repo.seriesInfo(s)
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    } ?: return null
    val all = info.episodes.values.flatten()
    val i = all.indexOfFirst { it.id == item.id }
    if (i < 0 || i + 1 >= all.size) return null
    val ep = all[i + 1]
    return PlayItem(
        url = repo.episodeUrl(ep.id, ep.ext),
        title = ep.title.ifBlank { "${L.t("episode")} ${ep.num}" },
        subtitle = "${s.name} · S${ep.season} E${ep.num}",
        kind = "episode", id = ep.id, poster = s.poster, ext = ep.ext, seriesId = s.id, startPos = 0L,
    )
}
