package de.dergah.tv.player

import android.content.Context
import android.media.MediaFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import java.util.concurrent.atomic.AtomicLong
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import de.dergah.tv.data.Repository
import de.dergah.tv.i18n.L
import de.dergah.tv.ui.Focusable
import de.dergah.tv.ui.Pal
import de.dergah.tv.ui.RequestInitialFocus
import java.util.Locale

/** Zählt die empfangenen Bytes (für die Anzeige der Datenrate). */
class ByteCounter : TransferListener {
    val total = AtomicLong(0)
    private var lastBytes = 0L
    private var lastTime = 0L
    private var rate = 0.0

    override fun onTransferInitializing(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
    override fun onTransferStart(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}
    override fun onBytesTransferred(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean, bytesTransferred: Int) {
        total.addAndGet(bytesTransferred.toLong())
    }
    override fun onTransferEnd(source: DataSource, dataSpec: DataSpec, isNetwork: Boolean) {}

    /** Geglättete Datenrate in Bit/s, einmal pro Sekunde aufrufen. */
    fun sampleBitsPerSecond(): Double {
        val now = System.currentTimeMillis()
        val b = total.get()
        if (lastTime > 0 && now > lastTime) {
            val cur = (b - lastBytes) * 8_000.0 / (now - lastTime)
            rate = if (rate <= 0.0) cur else rate * 0.6 + cur * 0.4
        }
        lastTime = now
        lastBytes = b
        return rate
    }

    fun reset() {
        lastTime = 0L
        rate = 0.0
    }
}

fun bitrateLabel(bps: Double): String? = when {
    bps <= 1000.0 -> null
    bps >= 1_000_000.0 -> String.format(Locale.US, "%.1f Mbit/s", bps / 1_000_000.0)
    else -> String.format(Locale.US, "%.0f kbit/s", bps / 1000.0)
}

fun resizeModeFor(aspect: Int): Int = when (aspect) {
    1 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
    2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
    else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
}

fun aspectLabelKey(aspect: Int): String = when (aspect) {
    1 -> "aspect_fill"
    2 -> "aspect_zoom"
    else -> "aspect_fit"
}

object PlayerFactory {
    fun extractors(): DefaultExtractorsFactory = DefaultExtractorsFactory()
        .setTsExtractorFlags(
            DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS
        )
        .setConstantBitrateSeekingEnabled(true)

    fun create(ctx: Context, live: Boolean, counter: ByteCounter? = null): ExoPlayer {
        val http = OkHttpDataSource.Factory(Repository.http).setUserAgent(Repository.UA)
        if (counter != null) http.setTransferListener(counter)
        val ds = DefaultDataSource.Factory(ctx, http)
        val msf = DefaultMediaSourceFactory(ds, extractors())
        val renderers = DefaultRenderersFactory(ctx).setEnableDecoderFallback(true)
        val load = if (live) {
            DefaultLoadControl.Builder().setBufferDurationsMs(8_000, 30_000, 1_000, 2_000).build()
        } else {
            DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 60_000, 2_000, 4_000).build()
        }
        return ExoPlayer.Builder(ctx, renderers)
            .setMediaSourceFactory(msf)
            .setLoadControl(load)
            .build()
            .apply { playWhenReady = true }
    }

    fun play(p: ExoPlayer, url: String, forceHls: Boolean = false, startMs: Long = 0L) {
        val b = MediaItem.Builder().setUri(url)
        if (forceHls || url.contains(".m3u8", ignoreCase = true)) b.setMimeType(MimeTypes.APPLICATION_M3U8)
        p.setMediaItem(b.build(), startMs.coerceAtLeast(0L))
        p.prepare()
        p.playWhenReady = true
    }
}

@Composable
fun PlayerSurface(player: ExoPlayer, modifier: Modifier = Modifier, aspect: Int = 0) {
    AndroidView(
        factory = { c ->
            PlayerView(c).apply {
                useController = false
                this.player = player
                resizeMode = resizeModeFor(aspect)
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                setKeepContentOnPlayerReset(true)
                keepScreenOn = true
                isFocusable = false
                isFocusableInTouchMode = false
                descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
            }
        },
        update = { it.resizeMode = resizeModeFor(aspect) },
        modifier = modifier,
    )
}

/** Kleine, stumme Live-Vorschau eines Senders. */
@Composable
fun PreviewPlayer(url: String, modifier: Modifier = Modifier, volume: Float = 0f) {
    val ctx = LocalContext.current
    val player = remember(url) { PlayerFactory.create(ctx, live = true) }
    DisposableEffect(player) {
        player.volume = volume
        PlayerFactory.play(player, url)
        onDispose { player.release() }
    }
    LaunchedEffect(volume) { player.volume = volume }
    PlayerSurface(player, modifier)
}

/** Misst die echte Bildrate des laufenden Videos. */
class StreamStats : VideoFrameMetadataListener {
    private val times = LongArray(90)
    private var count = 0
    private var idx = 0

    @Volatile var formatFps: Float = -1f
        private set

    override fun onVideoFrameAboutToBeRendered(
        presentationTimeUs: Long,
        releaseTimeNs: Long,
        format: Format,
        mediaFormat: MediaFormat?,
    ) {
        synchronized(this) {
            times[idx] = presentationTimeUs
            idx = (idx + 1) % times.size
            if (count < times.size) count++
        }
        formatFps = format.frameRate
    }

    fun reset() {
        synchronized(this) {
            count = 0
            idx = 0
        }
        formatFps = -1f
    }

    fun measuredFps(): Float {
        synchronized(this) {
            if (count < 12) return 0f
            val n = times.size
            val newest = times[(idx - 1 + n) % n]
            val oldest = times[(idx - count + n) % n]
            val dt = (newest - oldest) / 1_000_000.0
            if (dt <= 0.0) return 0f
            return ((count - 1) / dt).toFloat()
        }
    }

    fun snapshot(p: ExoPlayer): StreamInfo {
        val v = p.videoFormat
        val a = p.audioFormat
        val ff = formatFps
        val fps = if (ff > 0f) ff else measuredFps()
        return StreamInfo(
            width = v?.width ?: 0,
            height = v?.height ?: 0,
            fps = fps,
            vCodec = codecName(v?.sampleMimeType),
            aCodec = codecName(a?.sampleMimeType),
            channels = a?.channelCount ?: 0,
        )
    }
}

data class StreamInfo(
    val width: Int,
    val height: Int,
    val fps: Float,
    val vCodec: String?,
    val aCodec: String?,
    val channels: Int,
) {
    val resLabel: String?
        get() = when {
            height <= 0 -> null
            height >= 2000 || width >= 3800 -> "4K UHD"
            height >= 1000 || width >= 1900 -> "FHD"
            height >= 700 || width >= 1270 -> "HD"
            else -> "SD"
        }
    val fpsLabel: String?
        get() = if (fps <= 1f) null else {
            val r = Math.round(fps * 100f) / 100f
            if (kotlin.math.abs(r - Math.round(r)) < 0.05f) "${Math.round(r)} FPS" else String.format(Locale.US, "%.2f FPS", r)
        }
}

fun codecName(m: String?): String? = when (m) {
    null -> null
    MimeTypes.VIDEO_H264 -> "H.264"
    MimeTypes.VIDEO_H265 -> "HEVC"
    MimeTypes.VIDEO_MPEG2 -> "MPEG-2"
    MimeTypes.VIDEO_AV1 -> "AV1"
    MimeTypes.VIDEO_VP9 -> "VP9"
    MimeTypes.AUDIO_AAC -> "AAC"
    MimeTypes.AUDIO_AC3 -> "AC3"
    MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "E-AC3"
    MimeTypes.AUDIO_MPEG, MimeTypes.AUDIO_MPEG_L2 -> "MPEG"
    MimeTypes.AUDIO_DTS -> "DTS"
    MimeTypes.AUDIO_OPUS -> "Opus"
    MimeTypes.AUDIO_AC4 -> "AC4"
    else -> m?.substringAfter('/')?.uppercase()
}

fun channelsLabel(n: Int): String = when (n) {
    1 -> "Mono"
    2 -> "Stereo"
    6 -> "5.1"
    8 -> "7.1"
    else -> "${n}ch"
}

// ---------------------------------------------------------------- Spurauswahl

class TrackOption(val label: String, val selected: Boolean, val group: Tracks.Group?, val index: Int)

private fun trackLabel(f: Format, n: Int): String {
    val lang = f.language?.takeIf { it.isNotBlank() && it != "und" }?.let {
        try {
            Locale(it).getDisplayLanguage(if (L.lang == "tr") Locale("tr") else Locale.GERMAN)
        } catch (e: Exception) {
            it
        }
    }
    val parts = ArrayList<String>()
    parts += f.label?.takeIf { it.isNotBlank() } ?: lang ?: "${L.t("track")} $n"
    if (f.label != null && lang != null && f.label != lang) parts += lang
    codecName(f.sampleMimeType)?.let { parts += it }
    if (f.channelCount > 0) parts += channelsLabel(f.channelCount)
    return parts.joinToString(" · ")
}

fun buildTrackOptions(player: ExoPlayer, type: Int): List<TrackOption> {
    val out = ArrayList<TrackOption>()
    var anySelected = false
    for (g in player.currentTracks.groups) {
        if (g.type != type) continue
        for (i in 0 until g.length) {
            if (!g.isTrackSupported(i)) continue
            val sel = g.isTrackSelected(i)
            if (sel) anySelected = true
            out += TrackOption(trackLabel(g.getTrackFormat(i), out.size + 1), sel, g, i)
        }
    }
    if (type == C.TRACK_TYPE_TEXT) out.add(0, TrackOption(L.t("off"), !anySelected, null, -1))
    return out
}

fun applyTrack(player: ExoPlayer, type: Int, o: TrackOption) {
    val g = o.group
    val b = player.trackSelectionParameters.buildUpon()
    if (g == null) {
        b.setTrackTypeDisabled(type, true)
    } else {
        b.setTrackTypeDisabled(type, false)
        b.setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, o.index))
    }
    player.trackSelectionParameters = b.build()
}

@Composable
fun TrackDialog(player: ExoPlayer, type: Int, onDismiss: () -> Unit) {
    val options = remember { buildTrackOptions(player, type) }
    val fr = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier
                .width(520.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(Pal.Surface)
                .padding(24.dp)
        ) {
            Text(
                if (type == C.TRACK_TYPE_AUDIO) L.t("audio_track") else L.t("subtitles"),
                color = Pal.Text, fontSize = 22.sp, fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(14.dp))
            if (options.isEmpty()) {
                Text(L.t("no_tracks"), color = Pal.Sub, fontSize = 16.sp)
                Spacer(Modifier.height(14.dp))
                Focusable(onClick = onDismiss, modifier = Modifier.fillMaxWidth().height(52.dp), focusRequester = fr) {
                    Text("OK", color = Pal.Text, fontSize = 17.sp, modifier = Modifier.padding(horizontal = 16.dp))
                }
            } else {
                LazyColumn(Modifier.heightIn(max = 440.dp)) {
                    itemsIndexed(options) { i, o ->
                        Focusable(
                            onClick = {
                                applyTrack(player, type, o)
                                onDismiss()
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .padding(vertical = 3.dp),
                            scale = 1.02f,
                            focusRequester = if (i == 0) fr else null,
                        ) {
                            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(o.label, color = Pal.Text, fontSize = 17.sp, modifier = Modifier.weight(1f), maxLines = 1)
                                if (o.selected) Icon(Icons.Filled.Check, null, tint = Pal.Gold, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
            RequestInitialFocus(fr)
        }
    }
}
