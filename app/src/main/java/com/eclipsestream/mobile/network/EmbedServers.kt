package com.eclipsestream.mobile.network

import com.eclipsestream.mobile.model.EmbedServer
import com.eclipsestream.mobile.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

object EmbedServers {
    private const val PROBE_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val EMPTY_SOURCE_MARKERS = listOf(
        "couldn't find this content",
        "could not find this content",
        "we couldn't find",
        "content not found",
        "no sources available",
        "video not found",
        "this title is not available",
        "not available right now",
        "media not found",
        "no server available",
    )

    private val AD_REDIRECT_HOST_KEYWORDS = listOf(
        "popads",
        "popcash",
        "adsterra",
        "fensishop",
        "fensi.shop",
        "propellerads",
        "exoclick",
        "juicyads",
        "hilltopads",
        "clickadu",
        "onclicka",
        "doubleclick.net",
        "googlesyndication",
        "trafficjunky",
        "highperformanceformat",
        "profitablecpmrate",
        "topcreativeformat",
        "acscdn",
        "bet365",
        "1xbet",
    )

    val ALL: List<EmbedServer> = listOf(
        EmbedServer(
            id = "vidlink",
            name = "VidLink",
            label = "HD mirror",
            category = "universal",
            basePriority = 1,
            strengths = listOf("movies", "series", "kdrama", "anime"),
            buildUrl = { tmdbId, _, _, season, episode, type, _ ->
                if (tmdbId.isNullOrBlank()) null
                else if (type == "movie") {
                    "https://vidlink.pro/movie/$tmdbId?primaryColor=ffffff&secondaryColor=a1a1aa&autoplay=true"
                } else {
                    "https://vidlink.pro/tv/$tmdbId/$season/$episode?primaryColor=ffffff&secondaryColor=a1a1aa&autoplay=true"
                }
            },
        ),
        EmbedServer(
            id = "vidfast",
            name = "VidFast",
            label = "Best for anime",
            category = "universal",
            basePriority = 2,
            strengths = listOf("anime", "series", "movies"),
            buildUrl = { tmdbId, _, _, season, episode, type, _ ->
                if (tmdbId.isNullOrBlank()) null
                else if (type == "movie") {
                    "https://vidfast.vc/movie/$tmdbId?autoPlay=true"
                } else {
                    "https://vidfast.vc/tv/$tmdbId/$season/$episode?autoPlay=true"
                }
            },
        ),
        EmbedServer(
            id = "vidrock",
            name = "VidRock",
            label = "Best all-round",
            category = "universal",
            basePriority = 3,
            strengths = listOf("movies", "series", "anime", "kdrama"),
            buildUrl = { tmdbId, _, _, season, episode, type, _ ->
                if (tmdbId.isNullOrBlank()) null
                else if (type == "movie") {
                    "https://vidrock.net/movie/$tmdbId"
                } else {
                    "https://vidrock.net/tv/$tmdbId/$season/$episode"
                }
            },
        ),
        EmbedServer(
            id = "catflix",
            name = "Catflix",
            label = "9 sources inside",
            category = "universal",
            basePriority = 6,
            strengths = listOf("movies", "series"),
            buildUrl = { tmdbId, _, _, season, episode, type, _ ->
                if (tmdbId.isNullOrBlank()) null
                else if (type == "movie") {
                    "https://catflix.mov/media/tmdb-movie-$tmdbId"
                } else {
                    "https://catflix.mov/media/tmdb-tv-$tmdbId/$season/$episode"
                }
            },
        ),
        EmbedServer(
            id = "viduki",
            name = "Viduki",
            label = "Mirror",
            category = "universal",
            basePriority = 7,
            strengths = listOf("movies", "series"),
            buildUrl = { tmdbId, _, _, season, episode, type, _ ->
                if (tmdbId.isNullOrBlank()) null
                else if (type == "movie") {
                    "https://www.viduki.net/1/movie/$tmdbId"
                } else {
                    "https://www.viduki.net/1/tv/$tmdbId/$season/$episode"
                }
            },
        ),
        EmbedServer(
            id = "viduki-2",
            name = "Viduki 2",
            label = "Multi-language",
            category = "universal",
            basePriority = 8,
            strengths = listOf("kdrama", "anime"),
            buildUrl = { tmdbId, _, _, season, episode, type, _ ->
                if (tmdbId.isNullOrBlank()) null
                else if (type == "movie") {
                    "https://www.viduki.net/2/movie/$tmdbId"
                } else {
                    "https://www.viduki.net/2/tv/$tmdbId/$season/$episode"
                }
            },
        ),
        EmbedServer(
            id = "vidsrc-me",
            name = "VidSrc ME",
            label = "Anime sub / dub",
            category = "anime",
            basePriority = 20,
            strengths = listOf("anime"),
            buildUrl = { _, malId, _, _, episode, _, _ ->
                if (malId.isNullOrBlank()) null
                else "https://vidsrc.me/embed/anime?mal=$malId&ep=$episode"
            },
        ),
        EmbedServer(
            id = "filmu",
            name = "Vidly",
            label = "Direct stream + subs",
            category = "universal",
            basePriority = 14,
            strengths = listOf("kdrama", "series", "movies"),
            buildUrl = { tmdbId, _, _, season, episode, type, _ ->
                if (tmdbId.isNullOrBlank()) null
                else if (type == "movie") {
                    "https://vidly.pro/movie/$tmdbId"
                } else {
                    "https://vidly.pro/tv/$tmdbId/$season/$episode"
                }
            },
        ),
        EmbedServer(
            id = "cinemaos",
            name = "Cinemaos",
            label = "BL / GL friendly",
            category = "universal",
            basePriority = 15,
            strengths = listOf("kdrama", "series", "movies"),
            buildUrl = { tmdbId, _, _, season, episode, type, _ ->
                if (tmdbId.isNullOrBlank()) null
                else if (type == "movie") {
                    "https://cinemaos.in/watch/movie/$tmdbId"
                } else {
                    "https://cinemaos.in/watch/tv/$tmdbId?season=$season&episode=$episode"
                }
            },
        ),
        EmbedServer(
            id = "mapple",
            name = "Mapple",
            label = "Drama mirror",
            category = "universal",
            basePriority = 16,
            strengths = listOf("kdrama", "series", "movies"),
            buildUrl = { tmdbId, _, _, season, episode, type, _ ->
                if (tmdbId.isNullOrBlank()) null
                else if (type == "movie") {
                    "https://mapple.fun/watch/movie/$tmdbId"
                } else {
                    "https://mapple.fun/watch/tv/$tmdbId-$season-$episode"
                }
            },
        ),
        EmbedServer(
            id = "trailer",
            name = "Official Trailer",
            label = "YouTube",
            category = "trailer",
            basePriority = 99,
            strengths = emptyList(),
            buildUrl = { _, _, _, _, _, _, trailerYoutubeId ->
                if (trailerYoutubeId.isNullOrBlank()) null
                else "https://www.youtube.com/embed/$trailerYoutubeId?autoplay=1&rel=0"
            },
        ),
    )

    private val ORDER_BY_CATEGORY: Map<String, List<String>> = mapOf(
        "anime" to listOf("vidlink", "vidrock", "vidfast", "vidsrc-me"),
        "kdrama" to listOf("vidlink", "filmu", "vidfast", "vidrock", "cinemaos", "mapple", "catflix", "viduki-2"),
        "movies" to listOf("vidlink", "vidfast", "filmu", "vidrock", "catflix", "cinemaos", "mapple", "viduki"),
        "series" to listOf("vidlink", "vidfast", "filmu", "vidrock", "catflix", "cinemaos", "mapple", "viduki"),
    )

    fun getAvailableServersForMedia(media: MediaItem): List<EmbedServer> {
        val isAnimated = media.category == "anime" ||
            media.genres.any { it.equals("animation", ignoreCase = true) || it.equals("anime", ignoreCase = true) }

        val animeServers = ALL.filter {
            it.category == "anime" && isAnimated && !media.malId.isNullOrBlank()
        }
        val universalServers = ALL.filter {
            it.category == "universal" && !media.tmdbId.isNullOrBlank()
        }
        val trailerServers = ALL.filter {
            it.category == "trailer" && !media.trailerYoutubeId.isNullOrBlank()
        }

        val order = ORDER_BY_CATEGORY[if (isAnimated) "anime" else media.category] ?: emptyList()
        val ranked = (animeServers + universalServers).sortedBy { server ->
            val idx = order.indexOf(server.id)
            if (idx != -1) {
                idx
            } else {
                val matches = server.strengths.contains(media.category) ||
                    (isAnimated && server.strengths.contains("anime"))
                100 + server.basePriority - (if (matches) 10 else 0)
            }
        }
        return ranked + trailerServers
    }

    fun buildEmbedUrl(media: MediaItem, serverId: String, season: Int = 1, episode: Int = 1): String? {
        val server = ALL.firstOrNull { it.id == serverId } ?: return null
        val type = if (media.type == "movie" || media.category == "movies") "movie" else "tv"
        return server.buildUrl(
            media.tmdbId,
            media.malId,
            if (media.source == "anilist-anime") media.sourceId else null,
            season,
            episode,
            type,
            media.trailerYoutubeId,
        )
    }

    fun isLikelyAdUrl(url: String): Boolean {
        val lower = url.lowercase()
        return AD_REDIRECT_HOST_KEYWORDS.any { lower.contains(it) }
    }

    private val healthCache = ConcurrentHashMap<String, Pair<Long, Map<String, Boolean>>>()
    private const val HEALTH_TTL_MS = 10 * 60 * 1000L

    suspend fun probeSourceHealth(
        http: OkHttpClient,
        media: MediaItem,
        season: Int = 1,
        episode: Int = 1,
    ): Map<String, Boolean> = withContext(Dispatchers.IO) {
        val tmdbId = media.tmdbId ?: return@withContext emptyMap()
        val type = if (media.type == "movie" || media.category == "movies") "movie" else "tv"
        val cacheKey = "$type-$tmdbId-$season-$episode-${media.malId.orEmpty()}"
        val now = System.currentTimeMillis()
        healthCache[cacheKey]?.let { (exp, data) ->
            if (now < exp) return@withContext data
        }

        val probeClient = http.newBuilder()
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(7, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()

        val servers = getAvailableServersForMedia(media).filter { it.category != "trailer" }
        val result = coroutineScope {
            servers.map { srv ->
                async {
                    val url = buildEmbedUrl(media, srv.id, season, episode)
                    val ok = if (url == null) false else isSourcePlayable(probeClient, url)
                    srv.id to ok
                }
            }.awaitAll().toMap()
        }
        healthCache[cacheKey] = (now + HEALTH_TTL_MS) to result
        result
    }

    private fun isSourcePlayable(client: OkHttpClient, url: String): Boolean {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", PROBE_UA)
                .header("Accept", "text/html")
                .build()
            client.newCall(req).execute().use { res ->
                if (res.code == 404 || res.code == 410 || res.code >= 500) return false
                if (!res.isSuccessful) return true
                val headBytes = res.body?.source()?.let { src ->
                    src.request(96_000L)
                    src.buffer.clone().readByteArray(minOf(src.buffer.size, 96_000L))
                } ?: return true
                val text = headBytes.toString(Charsets.UTF_8).lowercase()
                if (EMPTY_SOURCE_MARKERS.any { text.contains(it) }) return false
                true
            }
        } catch (_: Exception) {
            false
        }
    }
}
