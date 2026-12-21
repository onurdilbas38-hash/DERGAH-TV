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
import de.dergah.tv.ui.fmtDur
import de.dergah.tv.ui.fmtTime
import de.dergah.tv.ui.rememberNow
import kotlinx.coroutines.delay

@Composable
fun VodPlayerScreen(state: AppState, item: PlayItem) {
    val ctx = LocalContext.current
    val store = state.store
    val player = remember { PlayerFactory.create(ctx, live = false) }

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
                    state.pop()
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
        PlayerFactory.play(player, item.url, startMs = item.startPos)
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
            delay(500)
            tick++
            if (tick % 30 == 0) save()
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

    LaunchedEffect(trackType) {
        if (trackType == null) {
            delay(40)
            runCatching { rootFr.requestFocus() }
        }
    }

    BackHandler(enabled = !rootFocused && trackType == null) {
        runCatching { rootFr.requestFocus() }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || trackType != null) return@onPreviewKeyEvent false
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
                        togglePlay(); true
                    }
                    AKeyEvent.KEYCODE_DPAD_LEFT -> {
                        seekBy(-step); true
                    }
                    AKeyEvent.KEYCODE_DPAD_RIGHT -> {
                        seekBy(step); true
                    }
                    AKeyEvent.KEYCODE_DPAD_UP, AKeyEvent.KEYCODE_DPAD_DOWN, AKeyEvent.KEYCODE_MENU -> {
                        showControls()
                        runCatching { playFr.requestFocus() }
                        true
                    }
                    else -> false
                }
            }
            .focusable()
    ) {
        PlayerSurface(player, Modifier.fillMaxSize())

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
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        TvButton(
                            if (playing) L.t("pause") else L.t("play"),
                            { togglePlay() },
                            icon = if (playing) DIcons.Pause else Icons.Filled.PlayArrow,
                            focusRequester = playFr,
                        )
                        TvButton("-30s", { seekBy(-30_000) })
                        TvButton("+30s", { seekBy(30_000) })
                        TvButton(L.t("audio"), { trackType = C.TRACK_TYPE_AUDIO }, icon = DIcons.Audio)
                        TvButton(L.t("subs_short"), { trackType = C.TRACK_TYPE_TEXT }, icon = DIcons.Subtitles)
                    }
                }
            }
        }

        val tt = trackType
        if (tt != null) TrackDialog(player, tt) { trackType = null }
    }
}
