package de.dergah.tv.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import de.dergah.tv.data.Repository
import okhttp3.Call
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.io.RandomAccessFile
import java.util.concurrent.atomic.AtomicLong

/**
 * Live-Pause: Beim Pausieren wird der Live-Stream (MPEG-TS) im Hintergrund auf den Speicher
 * geschrieben. Die Wiedergabe liest danach zeitversetzt aus dieser Datei.
 */
class TimeshiftRecorder(dir: File) {
    val file = File(dir, "timeshift.ts")

    @Volatile var writing = false
        private set

    @Volatile var failed = false
        private set

    val written = AtomicLong(0)

    @Volatile var startedAt = 0L
        private set

    private var call: Call? = null

    fun start(url: String) {
        stop()
        file.delete()
        written.set(0)
        failed = false
        writing = true
        startedAt = System.currentTimeMillis()
        val free = (file.parentFile?.usableSpace ?: 0L) - 400L * 1024 * 1024
        val maxBytes = minOf(3L * 1024 * 1024 * 1024, free).coerceAtLeast(50L * 1024 * 1024)
        val c = Repository.http.newCall(Request.Builder().url(url).header("User-Agent", Repository.UA).build())
        call = c
        Thread {
            try {
                c.execute().use { r ->
                    if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                    val input = r.body?.byteStream() ?: throw IOException("leer")
                    FileOutputStream(file).use { out ->
                        val buf = ByteArray(64 * 1024)
                        while (writing) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            out.flush()
                            if (written.addAndGet(n.toLong()) > maxBytes) break
                        }
                    }
                }
            } catch (e: Exception) {
                if (writing) failed = true
            } finally {
                writing = false
            }
        }.apply {
            isDaemon = true
            name = "dergah-timeshift"
            start()
        }
    }

    fun stop() {
        writing = false
        call?.cancel()
        call = null
    }

    fun clear() {
        stop()
        startedAt = 0L
        written.set(0)
        file.delete()
    }

    fun elapsedMs(): Long = if (startedAt > 0) System.currentTimeMillis() - startedAt else 0L

    /** Durchschnittliche Bytes pro Millisekunde. */
    fun bytesPerMs(): Double {
        val e = elapsedMs()
        return if (e > 500) written.get().toDouble() / e else 0.0
    }

    /** Spielt ab Millisekunde [startMs] (seit Beginn der Aufnahme). */
    fun play(player: ExoPlayer, startMs: Long) {
        var offset = (startMs * bytesPerMs()).toLong()
        offset = (offset / 188) * 188
        offset = offset.coerceIn(0L, (written.get() - 188 * 1000).coerceAtLeast(0L))
        val off = offset
        val factory = DataSource.Factory { GrowingFileDataSource(this, off) }
        val src = ProgressiveMediaSource.Factory(factory, PlayerFactory.extractors())
            .createMediaSource(MediaItem.fromUri(Uri.fromFile(file)))
        player.setMediaSource(src)
        player.prepare()
        player.play()
    }
}

/** Liest eine Datei, die gerade noch geschrieben wird, und wartet am Ende auf neue Daten. */
class GrowingFileDataSource(private val rec: TimeshiftRecorder, private val baseOffset: Long) : BaseDataSource(false) {
    private var raf: RandomAccessFile? = null
    private var uri: Uri? = null
    private var opened = false

    override fun open(dataSpec: DataSpec): Long {
        uri = dataSpec.uri
        transferInitializing(dataSpec)
        val f = RandomAccessFile(rec.file, "r")
        f.seek(baseOffset + dataSpec.position)
        raf = f
        opened = true
        transferStarted(dataSpec)
        return C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val f = raf ?: return C.RESULT_END_OF_INPUT
        var waited = 0
        while (true) {
            val n = f.read(buffer, offset, length)
            if (n > 0) {
                bytesTransferred(n)
                return n
            }
            if (!rec.writing) {
                val m = f.read(buffer, offset, length)
                if (m > 0) {
                    bytesTransferred(m)
                    return m
                }
                return C.RESULT_END_OF_INPUT
            }
            if (waited > 20_000) return C.RESULT_END_OF_INPUT
            try {
                Thread.sleep(40)
            } catch (e: InterruptedException) {
                throw InterruptedIOException()
            }
            waited += 40
        }
    }

    override fun getUri(): Uri? = uri

    override fun close() {
        try {
            raf?.close()
        } catch (e: IOException) {
            // ignorieren
        }
        raf = null
        uri = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }
}
