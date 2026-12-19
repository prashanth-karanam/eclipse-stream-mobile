package com.eclipsestream.mobile.model

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder

enum class MediaCategory(val wire: String, val label: String) {
    ALL("all", "Discover"),
    MOVIES("movies", "Movies"),
    SERIES("series", "Series"),
    ANIME("anime", "Anime"),
    MANGA("manga", "Manga"),
    MANHWA("manhwa", "Manhwa"),
    KDRAMA("kdrama", "Asian Drama"),
    INDIA("india", "India");

    companion object {
        fun fromWire(value: String?): MediaCategory =
            entries.firstOrNull { it.wire.equals(value, ignoreCase = true) } ?: ALL
    }
}

enum class WatchStatus(val wire: String, val label: String) {
    WATCHING("watching", "Watching"),
    PLAN_TO_WATCH("plan_to_watch", "Plan to Watch"),
    COMPLETED("completed", "Completed"),
    ON_HOLD("on_hold", "On Hold"),
    DROPPED("dropped", "Dropped");

    companion object {
        fun fromWire(value: String?): WatchStatus =
            entries.firstOrNull { it.wire.equals(value, ignoreCase = true) } ?: WATCHING
    }
}

data class LanguageOption(val code: String, val label: String)

val LANGUAGES = listOf(
    LanguageOption("all", "All languages"),
    LanguageOption("en", "English"),
    LanguageOption("hi", "Hindi"),
    LanguageOption("te", "Telugu"),
    LanguageOption("ta", "Tamil"),
    LanguageOption("ml", "Malayalam"),
    LanguageOption("kn", "Kannada"),
    LanguageOption("bn", "Bengali"),
    LanguageOption("mr", "Marathi"),
    LanguageOption("pa", "Punjabi"),
    LanguageOption("gu", "Gujarati"),
    LanguageOption("bho", "Bhojpuri"),
    LanguageOption("ur", "Urdu"),
    LanguageOption("ko", "Korean"),
    LanguageOption("ja", "Japanese"),
    LanguageOption("zh", "Chinese"),
    LanguageOption("th", "Thai"),
    LanguageOption("es", "Spanish"),
    LanguageOption("fr", "French"),
    LanguageOption("de", "German"),
    LanguageOption("tr", "Turkish"),
    LanguageOption("ar", "Arabic"),
    LanguageOption("id", "Indonesian"),
    LanguageOption("ru", "Russian"),
)

fun languageLabel(code: String?): String {
    if (code.isNullOrBlank()) return ""
    return LANGUAGES.firstOrNull { it.code == code.lowercase() }?.label ?: code.uppercase()
}

data class CastMember(
    val id: String = "",
    val name: String,
    val character: String = "",
    val image: String = "",
    val vaImage: String = "",
    val role: String = "",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("character", character)
        if (image.isNotBlank()) put("image", image)
        if (vaImage.isNotBlank()) put("vaImage", vaImage)
        if (role.isNotBlank()) put("role", role)
    }

    companion object {
        fun fromJson(obj: JSONObject): CastMember = CastMember(
            id = obj.optString("id", ""),
            name = obj.optString("name", ""),
            character = obj.optString("character", ""),
            image = obj.optString("image", ""),
            vaImage = obj.optString("vaImage", ""),
            role = obj.optString("role", ""),
        )
    }
}

data class SeasonInfo(
    val seasonNumber: Int,
    val name: String,
    val episodeCount: Int,
    val airDate: String = "",
    val poster: String = "",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("seasonNumber", seasonNumber)
        put("name", name)
        put("episodeCount", episodeCount)
        if (airDate.isNotBlank()) put("airDate", airDate)
        if (poster.isNotBlank()) put("poster", poster)
    }

    companion object {
        fun fromJson(obj: JSONObject): SeasonInfo = SeasonInfo(
            seasonNumber = obj.optInt("seasonNumber", 1),
            name = obj.optString("name", "Season 1"),
            episodeCount = obj.optInt("episodeCount", 1).coerceAtLeast(1),
            airDate = obj.optString("airDate", ""),
            poster = obj.optString("poster", ""),
        )
    }
}

data class ManhwaChapter(
    val id: String,
    val chapter: String,
    val title: String,
    val pages: Int,
    val externalUrl: String? = null,
    val language: String = "EN",
    val scanlationGroup: String = "Community",
    val publishAt: String = "",
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("chapter", chapter)
        put("title", title)
        put("pages", pages)
        put("externalUrl", externalUrl ?: JSONObject.NULL)
        put("language", language)
        put("scanlationGroup", scanlationGroup)
        put("publishAt", publishAt)
    }

    companion object {
        fun fromJson(obj: JSONObject): ManhwaChapter = ManhwaChapter(
            id = obj.optString("id", ""),
            chapter = obj.optString("chapter", "0"),
            title = obj.optString("title", "Chapter"),
            pages = obj.optInt("pages", 0),
            externalUrl = obj.optString("externalUrl", "").takeIf { it.isNotBlank() && it != "null" },
            language = obj.optString("language", "EN"),
            scanlationGroup = obj.optString("scanlationGroup", "Community"),
            publishAt = obj.optString("publishAt", ""),
        )
    }
}

data class MediaItem(
    val id: String,
    val source: String,
    val sourceId: String,
    val title: String,
    val originalTitle: String = "",
    val originalLanguage: String = "",
    val category: String,
    val poster: String,
    val backdrop: String = "",
    val description: String = "",
    val score: String = "NR",
    val genres: List<String> = emptyList(),
    val year: String = "—",
    val totalEpisodes: Int? = null,
    val totalSeasons: Int? = null,
    val totalChapters: Int? = null,
    val type: String, // "movie" | "tv" | "manga"
    val tmdbId: String? = null,
    val malId: String? = null,
    val mangadexId: String? = null,
    val status: String = "",
    val studio: String = "",
    val author: String = "",
    val artist: String = "",
    val directorOrCreator: String = "",
    val tagline: String = "",
    val runtime: Int? = null,
    val voteCount: Int? = null,
    val trailerYoutubeId: String? = null,
    val cast: List<CastMember> = emptyList(),
    val seasons: List<SeasonInfo> = emptyList(),
    val chapters: List<ManhwaChapter> = emptyList(),
    val hasInSitePages: Boolean = false,
    val pageSource: String = "",
    val recommendations: List<MediaItem> = emptyList(),
) {
    val isReading: Boolean
        get() = category == "manhwa" || category == "manga" || type == "manga"

    val isEpisodic: Boolean
        get() = !isReading && (type == "tv" || category == "series" || category == "anime" || category == "kdrama")

    val categoryDisplay: String
        get() = when (category) {
            "kdrama" -> "Asian Drama"
            else -> category.replaceFirstChar { it.uppercase() }
        }

    val languageDisplay: String
        get() = languageLabel(originalLanguage)

    val numericScore: Double
        get() = score.toDoubleOrNull() ?: 0.0

    val numericYear: Int
        get() = year.toIntOrNull() ?: 0

    fun toJson(includeHeavyLists: Boolean = false, encodeMangaProxyForWeb: Boolean = false): JSONObject =
        JSONObject().apply {
            val outPoster = if (encodeMangaProxyForWeb) ImageUrlHelper.toWebProxyIfNeeded(poster) else poster
            val outBackdrop = if (encodeMangaProxyForWeb) ImageUrlHelper.toWebProxyIfNeeded(backdrop) else backdrop
            put("id", id)
            put("source", source)
            put("sourceId", sourceId)
            put("title", title)
            if (originalTitle.isNotBlank()) put("originalTitle", originalTitle)
            if (originalLanguage.isNotBlank()) put("originalLanguage", originalLanguage)
            put("category", category)
            put("poster", outPoster)
            if (outBackdrop.isNotBlank()) put("backdrop", outBackdrop)
            put("description", description)
            put("score", score.toDoubleOrNull() ?: score)
            put("genres", JSONArray(genres))
            put("year", year.toIntOrNull() ?: year)
            if (totalEpisodes != null) put("totalEpisodes", totalEpisodes)
            if (totalSeasons != null) put("totalSeasons", totalSeasons)
            if (totalChapters != null) put("totalChapters", totalChapters)
            put("type", type)
            if (!tmdbId.isNullOrBlank()) put("tmdbId", tmdbId.toLongOrNull() ?: tmdbId)
            if (!malId.isNullOrBlank()) put("malId", malId.toLongOrNull() ?: malId)
            if (!mangadexId.isNullOrBlank()) put("mangadexId", mangadexId)
            if (status.isNotBlank()) put("status", status)
            if (studio.isNotBlank()) put("studio", studio)
            if (author.isNotBlank()) put("author", author)
            if (artist.isNotBlank()) put("artist", artist)
            if (directorOrCreator.isNotBlank()) put("directorOrCreator", directorOrCreator)
            if (tagline.isNotBlank()) put("tagline", tagline)
            if (runtime != null) put("runtime", runtime)
            if (voteCount != null) put("voteCount", voteCount)
            if (!trailerYoutubeId.isNullOrBlank()) put("trailerYoutubeId", trailerYoutubeId)
            if (seasons.isNotEmpty()) put("seasons", JSONArray(seasons.map { it.toJson() }))
            if (includeHeavyLists) {
                if (cast.isNotEmpty()) put("cast", JSONArray(cast.map { it.toJson() }))
                if (chapters.isNotEmpty()) put("chapters", JSONArray(chapters.map { it.toJson() }))
            }
            if (hasInSitePages) put("hasInSitePages", true)
            if (pageSource.isNotBlank()) put("pageSource", pageSource)
        }

    companion object {
        fun fromJson(obj: JSONObject): MediaItem {
            val rawScore = obj.opt("score")
            val scoreStr = when {
                rawScore == null || rawScore == JSONObject.NULL -> "NR"
                rawScore is Number -> {
                    val d = rawScore.toDouble()
                    if (d > 0.0) String.format(java.util.Locale.US, "%.1f", d).removeSuffix(".0") else "NR"
                }
                else -> rawScore.toString().ifBlank { "NR" }
            }

            val rawYear = obj.opt("year")
            val yearStr = when {
                rawYear == null || rawYear == JSONObject.NULL -> "—"
                else -> rawYear.toString().ifBlank { "—" }
            }

            val genresArr = obj.optJSONArray("genres")
            val genres = buildList {
                if (genresArr != null) {
                    for (i in 0 until genresArr.length()) {
                        val g = genresArr.optString(i, "")
                        if (g.isNotBlank()) add(g)
                    }
                }
            }

            val seasonsArr = obj.optJSONArray("seasons")
            val seasons = buildList {
                if (seasonsArr != null) {
                    for (i in 0 until seasonsArr.length()) {
                        seasonsArr.optJSONObject(i)?.let { add(SeasonInfo.fromJson(it)) }
                    }
                }
            }

            val chaptersArr = obj.optJSONArray("chapters")
            val chapters = buildList {
                if (chaptersArr != null) {
                    for (i in 0 until chaptersArr.length()) {
                        chaptersArr.optJSONObject(i)?.let { add(ManhwaChapter.fromJson(it)) }
                    }
                }
            }

            val castArr = obj.optJSONArray("cast")
            val cast = buildList {
                if (castArr != null) {
                    for (i in 0 until castArr.length()) {
                        castArr.optJSONObject(i)?.let { add(CastMember.fromJson(it)) }
                    }
                }
            }

            val poster = ImageUrlHelper.unwrapProxyUrl(obj.optString("poster", ""))
            val backdrop = ImageUrlHelper.unwrapProxyUrl(obj.optString("backdrop", ""))

            return MediaItem(
                id = obj.optString("id", ""),
                source = obj.optString("source", ""),
                sourceId = obj.optString("sourceId", ""),
                title = obj.optString("title", "Untitled"),
                originalTitle = obj.optString("originalTitle", ""),
                originalLanguage = obj.optString("originalLanguage", ""),
                category = obj.optString("category", "movies"),
                poster = poster,
                backdrop = backdrop,
                description = obj.optString("description", ""),
                score = scoreStr,
                genres = genres,
                year = yearStr,
                totalEpisodes = obj.optInt("totalEpisodes", -1).takeIf { it > 0 },
                totalSeasons = obj.optInt("totalSeasons", -1).takeIf { it > 0 },
                totalChapters = obj.optInt("totalChapters", -1).takeIf { it > 0 },
                type = obj.optString("type", "movie"),
                tmdbId = obj.opt("tmdbId")?.takeIf { it != JSONObject.NULL }?.toString()?.takeIf { it.isNotBlank() },
                malId = obj.opt("malId")?.takeIf { it != JSONObject.NULL }?.toString()?.takeIf { it.isNotBlank() },
                mangadexId = obj.optString("mangadexId", "").takeIf { it.isNotBlank() && it != "null" },
                status = obj.optString("status", ""),
                studio = obj.optString("studio", ""),
                author = obj.optString("author", ""),
                artist = obj.optString("artist", ""),
                directorOrCreator = obj.optString("directorOrCreator", ""),
                tagline = obj.optString("tagline", ""),
                runtime = obj.optInt("runtime", -1).takeIf { it > 0 },
                voteCount = obj.optInt("voteCount", -1).takeIf { it >= 0 },
                trailerYoutubeId = obj.optString("trailerYoutubeId", "").takeIf { it.isNotBlank() && it != "null" },
                cast = cast,
                seasons = seasons,
                chapters = chapters,
                hasInSitePages = obj.optBoolean("hasInSitePages", false),
                pageSource = obj.optString("pageSource", ""),
            )
        }
    }
}

data class WatchlistItem(
    val mediaId: String,
    val media: MediaItem,
    val status: WatchStatus,
    val progress: Int,
    val season: Int = 1,
    val total: Int,
    val score: Int? = null,
    val notes: String = "",
    val lastWatched: String,
    val completedAt: String? = null,
) {
    fun toJson(encodeMangaProxyForWeb: Boolean = false): JSONObject = JSONObject().apply {
        put("mediaId", mediaId)
        put("media", media.toJson(includeHeavyLists = false, encodeMangaProxyForWeb = encodeMangaProxyForWeb))
        put("status", status.wire)
        put("progress", progress)
        put("season", season)
        put("total", total)
        if (score != null && score > 0) put("score", score)
        if (notes.isNotBlank()) put("notes", notes)
        put("lastWatched", lastWatched)
        if (!completedAt.isNullOrBlank()) put("completedAt", completedAt)
    }

    companion object {
        fun fromJson(obj: JSONObject): WatchlistItem? {
            val mediaObj = obj.optJSONObject("media") ?: return null
            val mediaId = obj.optString("mediaId", "").ifBlank { mediaObj.optString("id", "") }
            if (mediaId.isBlank()) return null
            val media = MediaItem.fromJson(mediaObj)
            if (media.source.isBlank()) return null
            return WatchlistItem(
                mediaId = mediaId,
                media = media,
                status = WatchStatus.fromWire(obj.optString("status", "watching")),
                progress = obj.optInt("progress", 0).coerceAtLeast(0),
                season = obj.optInt("season", 1).coerceAtLeast(1),
                total = obj.optInt("total", 1).coerceAtLeast(1),
                score = obj.optInt("score", 0).takeIf { it > 0 },
                notes = obj.optString("notes", ""),
                lastWatched = obj.optString("lastWatched", ""),
                completedAt = obj.optString("completedAt", "").takeIf { it.isNotBlank() && it != "null" },
            )
        }
    }
}

data class UserStats(
    val totalHoursWatched: Int,
    val totalDaysWatched: Double,
    val completedCount: Int,
    val inProgressCount: Int,
    val episodesWatched: Int,
    val chaptersRead: Int,
    val streakDays: Int,
    val categoryBreakdown: Map<String, Int>,
)

data class LeaderboardEntry(
    val id: String,
    val name: String,
    val hours: Int,
    val episodes: Int,
    val chapters: Int,
    val completed: Int,
    val updatedAt: String,
) {
    companion object {
        fun fromJson(obj: JSONObject): LeaderboardEntry = LeaderboardEntry(
            id = obj.optString("id", ""),
            name = obj.optString("name", "Guest"),
            hours = obj.optInt("hours", 0),
            episodes = obj.optInt("episodes", 0),
            chapters = obj.optInt("chapters", 0),
            completed = obj.optInt("completed", 0),
            updatedAt = obj.optString("updatedAt", ""),
        )
    }
}

data class EmbedServer(
    val id: String,
    val name: String,
    val label: String,
    val category: String, // "universal" | "anime" | "trailer"
    val basePriority: Int,
    val strengths: List<String>,
    val needsAnimeId: Boolean = false,
    val buildUrl: (tmdbId: String?, malId: String?, anilistId: String?, season: Int, episode: Int, type: String, trailerYoutubeId: String?) -> String?,
)

object ImageUrlHelper {
    private const val PROXY_MARKER = "/api/img?url="

    fun unwrapProxyUrl(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val trimmed = url.trim()
        val idx = trimmed.indexOf(PROXY_MARKER)
        if (idx >= 0) {
            val encoded = trimmed.substring(idx + PROXY_MARKER.length)
            return try {
                URLDecoder.decode(encoded, "UTF-8")
            } catch (_: Exception) {
                trimmed
            }
        }
        return trimmed
    }

    fun toWebProxyIfNeeded(url: String): String {
        if (url.isBlank()) return ""
        if (url.startsWith(PROXY_MARKER)) return url
        val needsProxy = url.contains("uploads.mangadex.org") ||
            url.contains(".mangadex.network") ||
            url.contains("atsu.moe") ||
            url.contains("readdetectiveconan.com")
        return if (needsProxy) {
            PROXY_MARKER + URLEncoder.encode(url, "UTF-8")
        } else {
            url
        }
    }
}
