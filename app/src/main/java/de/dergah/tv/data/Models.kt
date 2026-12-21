package de.dergah.tv.data

enum class ProfileType { XTREAM, M3U }

data class Profile(
    val id: String,
    val name: String,
    val type: ProfileType,
    val server: String = "",
    val username: String = "",
    val password: String = "",
    val m3uUrl: String = "",
    val epgUrl: String = "",
)

enum class Kind { LIVE, MOVIE, SERIES }

data class Category(val id: String, val name: String, val kind: Kind)

data class Channel(
    val id: String,
    val num: Int,
    val name: String,
    val logo: String,
    val categoryId: String,
    val epgId: String,
    val directUrl: String = "",
    val hasArchive: Boolean = false,
    val archiveDays: Int = 0,
)

data class Movie(
    val id: String,
    val name: String,
    val poster: String,
    val categoryId: String,
    val rating: String,
    val ext: String,
    val directUrl: String = "",
    val added: Long = 0,
)

data class Series(
    val id: String,
    val name: String,
    val poster: String,
    val categoryId: String,
    val rating: String,
    val plot: String,
    val updated: Long = 0,
)

data class Episode(
    val id: String,
    val title: String,
    val season: Int,
    val num: Int,
    val ext: String,
    val plot: String,
    val image: String,
    val duration: String,
)

data class EpgEntry(
    val title: String,
    val desc: String,
    val start: Long,
    val end: Long,
    val startRaw: String = "",
    val hasArchive: Boolean = false,
) {
    fun isNow(now: Long = System.currentTimeMillis()) = now in start until end
    fun progress(now: Long = System.currentTimeMillis()): Float {
        if (end <= start) return 0f
        return ((now - start).toFloat() / (end - start).toFloat()).coerceIn(0f, 1f)
    }
}

data class MovieInfo(
    val plot: String,
    val genre: String,
    val cast: String,
    val director: String,
    val year: String,
    val duration: String,
    val rating: String,
    val backdrop: String,
    val poster: String,
)

data class SeriesInfo(
    val plot: String,
    val genre: String,
    val cast: String,
    val year: String,
    val rating: String,
    val backdrop: String,
    val episodes: Map<Int, List<Episode>>,
)

data class AccountInfo(
    val status: String,
    val expiry: Long?,
    val maxConnections: String,
    val activeConnections: String,
)

/** kind: "movie", "episode" or "catchup" */
data class PlayItem(
    val url: String,
    val title: String,
    val subtitle: String = "",
    val kind: String,
    val id: String = "",
    val poster: String = "",
    val ext: String = "",
    val seriesId: String = "",
    val startPos: Long = 0,
)

data class ResumeEntry(
    val kind: String,
    val id: String,
    val title: String,
    val subtitle: String,
    val poster: String,
    val ext: String,
    val seriesId: String,
    val pos: Long,
    val dur: Long,
    val updated: Long,
) {
    val fraction: Float get() = if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f
}

data class ChannelList(val id: String, val name: String, val ids: List<String>)

data class Reminder(
    val pid: String,
    val channelId: String,
    val channelName: String,
    val title: String,
    val start: Long,
    val end: Long,
)
