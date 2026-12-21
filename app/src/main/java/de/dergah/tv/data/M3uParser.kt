package de.dergah.tv.data

object M3uParser {
    class Result(
        val liveCats: List<Category>,
        val movieCats: List<Category>,
        val channels: List<Channel>,
        val movies: List<Movie>,
        val epgUrl: String,
    )

    private val attrRe = Regex("([A-Za-z0-9_-]+)=\"([^\"]*)\"")

    fun parse(text: String): Result {
        var epg = ""
        var info: String? = null
        var grp: String? = null
        val chs = ArrayList<Channel>()
        val mvs = ArrayList<Movie>()
        val liveCatNames = LinkedHashSet<String>()
        val movieCatNames = LinkedHashSet<String>()
        var idx = 0
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.startsWith("#EXTM3U")) {
                val a = attrs(line)
                epg = (a["url-tvg"] ?: a["x-tvg-url"] ?: "").split(',').first().trim()
            } else if (line.startsWith("#EXTINF", ignoreCase = true)) {
                info = line
                grp = null
            } else if (line.startsWith("#EXTGRP:")) {
                grp = line.substringAfter(':').trim()
            } else if (line.isEmpty() || line.startsWith("#")) {
                // ignorieren
            } else {
                val inf = info
                if (inf != null) {
                    val a = attrs(inf)
                    val name = displayName(inf).ifBlank { a["tvg-name"] ?: "Kanal ${idx + 1}" }
                    val group = (a["group-title"] ?: grp ?: "").ifBlank { "Sonstige" }
                    val logo = a["tvg-logo"] ?: ""
                    val lower = line.lowercase()
                    if (lower.contains("/movie/") || lower.contains("/series/")) {
                        movieCatNames.add(group)
                        mvs.add(
                            Movie(
                                id = "m$idx", name = name, poster = logo, categoryId = group,
                                rating = "", ext = "", directUrl = line, added = idx.toLong()
                            )
                        )
                    } else {
                        liveCatNames.add(group)
                        chs.add(
                            Channel(
                                id = "c$idx",
                                num = a["tvg-chno"]?.toIntOrNull() ?: (chs.size + 1),
                                name = name, logo = logo, categoryId = group,
                                epgId = a["tvg-id"] ?: "", directUrl = line,
                            )
                        )
                    }
                    idx++
                }
                info = null
            }
        }
        return Result(
            liveCatNames.map { Category(it, it, Kind.LIVE) },
            movieCatNames.map { Category(it, it, Kind.MOVIE) },
            chs, mvs, epg,
        )
    }

    private fun attrs(line: String): Map<String, String> =
        attrRe.findAll(line).associate { it.groupValues[1].lowercase() to it.groupValues[2] }

    private fun displayName(line: String): String {
        var q = false
        for (i in line.indices) {
            val c = line[i]
            if (c == '"') q = !q
            else if (c == ',' && !q) return line.substring(i + 1).trim()
        }
        return ""
    }
}
