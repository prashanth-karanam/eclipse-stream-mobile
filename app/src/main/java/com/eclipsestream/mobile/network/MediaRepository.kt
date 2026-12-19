package com.eclipsestream.mobile.network

import com.eclipsestream.mobile.model.CastMember
import com.eclipsestream.mobile.model.ManhwaChapter
import com.eclipsestream.mobile.model.MediaCategory
import com.eclipsestream.mobile.model.MediaItem
import com.eclipsestream.mobile.model.SeasonInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class MediaRepository(private val http: OkHttpClient) {
    companion object {
        private const val TMDB_API_KEY = "15d2ea6d0dc1d476efbca3eba2b9bbfb"
        private const val TMDB_BASE = "https://api.themoviedb.org/3"
        private const val TMDB_ALT_BASE = "https://api.tmdb.org/3"
        private const val TMDB_IMG_W500 = "https://image.tmdb.org/t/p/w500"
        private const val TMDB_IMG_W185 = "https://image.tmdb.org/t/p/w185"
        private const val TMDB_IMG_ORIG = "https://image.tmdb.org/t/p/original"
        private const val ANILIST_URL = "https://graphql.anilist.co"
        private const val MANGADEX_BASE = "https://api.mangadex.org"
        private const val MANGAPILL = "https://mangapill.com"
        private const val ATSU_BASE = "https://atsu.moe"
        private const val ATSU_CDN = "https://cdn.atsu.moe"
        private const val PROBE_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"

        private val TMDB_GENRE_MAP = mapOf(
            28 to "Action", 12 to "Adventure", 16 to "Animation", 35 to "Comedy", 80 to "Crime",
            99 to "Documentary", 18 to "Drama", 10751 to "Family", 14 to "Fantasy", 36 to "History",
            27 to "Horror", 10402 to "Music", 9648 to "Mystery", 10749 to "Romance", 878 to "Sci-Fi",
            10770 to "TV Movie", 53 to "Thriller", 10752 to "War", 37 to "Western",
            10759 to "Action & Adventure", 10762 to "Kids", 10763 to "News", 10764 to "Reality",
            10765 to "Sci-Fi & Fantasy", 10766 to "Soap", 10767 to "Talk", 10768 to "War & Politics",
        )
    }

    @Volatile
    private var activeTmdbBase = TMDB_BASE

    private data class CacheEntry(val expiresAt: Long, val value: Any)
    private val cache = ConcurrentHashMap<String, CacheEntry>()

    private fun <T> getCached(key: String): T? {
        val entry = cache[key] ?: return null
        if (System.currentTimeMillis() > entry.expiresAt) {
            cache.remove(key)
            return null
        }
        @Suppress("UNCHECKED_CAST")
        return entry.value as? T
    }

    private fun setCached(key: String, value: Any, ttlMs: Long = 5 * 60 * 1000L) {
        if (cache.size > 300) cache.clear()
        cache[key] = CacheEntry(System.currentTimeMillis() + ttlMs, value)
    }

    private val apiClient = http.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(14, TimeUnit.SECONDS)
        .build()

    // =========================================================================
    // CATALOG & SEARCH
    // =========================================================================

    /**
     * Catalog load with a short automatic retry. On a cold start the radio and DNS are often
     * not ready for the first call, so an empty result is retried once before giving up.
     */
    suspend fun fetchCatalog(
        category: MediaCategory,
        page: Int = 1,
        language: String = "all",
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val first = runCatching { fetchCatalogOnce(category, page, language) }.getOrDefault(emptyList())
        if (first.isNotEmpty()) return@withContext first
        kotlinx.coroutines.delay(700)
        val second = runCatching { fetchCatalogOnce(category, page, language) }.getOrDefault(emptyList())
        if (second.isNotEmpty()) return@withContext second
        kotlinx.coroutines.delay(1500)
        runCatching { fetchCatalogOnce(category, page, language) }.getOrDefault(emptyList())
    }

    private fun cleanLanguage(language: String): String {
        val code = language.lowercase()
        return if (Regex("^[a-z]{2,3}$").matches(code)) code else "all"
    }

    private fun blendCatalog(vararg lists: List<MediaItem>, limit: Int = 48): List<MediaItem> {
        val out = mutableListOf<MediaItem>()
        val seen = HashSet<String>()
        val maxLen = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until maxLen) {
            for (list in lists) {
                val item = list.getOrNull(i) ?: continue
                if (seen.add(item.id) && out.size < limit) out.add(item)
                if (out.size >= limit) return out
            }
        }
        return out
    }

    private suspend fun fetchCatalogOnce(
        category: MediaCategory,
        page: Int,
        language: String,
    ): List<MediaItem> = withContext(Dispatchers.IO) {
        val lang = cleanLanguage(language)
        when (category) {
            MediaCategory.MOVIES -> fetchTmdbMovies(page, lang)
            MediaCategory.SERIES -> fetchTmdbSeries(page, lang)
            MediaCategory.KDRAMA -> fetchTmdbKDrama(page, lang)
            MediaCategory.INDIA -> fetchTmdbIndia(page, lang)
            MediaCategory.ANIME -> fetchAniListAnime(page, 20)
            MediaCategory.MANHWA -> fetchMangaDexReadable(page, 20, "manhwa")
            MediaCategory.MANGA -> fetchMangaDexReadable(page, 20, "manga")
            MediaCategory.ALL -> coroutineScope {
                // Each source is fail-soft: one dead source must not hide the rest.
                if (lang != "all") {
                    val moviesDef = async { runCatching { fetchTmdbMovies(page, lang) }.getOrDefault(emptyList()) }
                    val seriesDef = async { runCatching { fetchTmdbSeries(page, lang) }.getOrDefault(emptyList()) }
                    val kdramaDef = async { runCatching { fetchTmdbKDrama(page, lang) }.getOrDefault(emptyList()) }
                    val indiaDef = async { runCatching { fetchTmdbIndia(page, lang) }.getOrDefault(emptyList()) }
                    blendCatalog(moviesDef.await(), seriesDef.await(), kdramaDef.await(), indiaDef.await())
                } else {
                    val moviesDef = async { runCatching { fetchTmdbMovies(page, "all") }.getOrDefault(emptyList()) }
                    val seriesDef = async { runCatching { fetchTmdbSeries(page, "all") }.getOrDefault(emptyList()) }
                    val animeDef = async { runCatching { fetchAniListAnime(page, 12) }.getOrDefault(emptyList()) }
                    val manhwaDef = async { runCatching { fetchMangaDexReadable(page, 12, "manhwa") }.getOrDefault(emptyList()) }
                    val mangaDef = async { runCatching { fetchMangaDexReadable(page, 12, "manga") }.getOrDefault(emptyList()) }
                    val kdramaDef = async { runCatching { fetchTmdbKDrama(page, "all") }.getOrDefault(emptyList()) }
                    val indiaDef = async { runCatching { fetchTmdbIndia(page, "all") }.getOrDefault(emptyList()) }
                    blendCatalog(
                        moviesDef.await(),
                        animeDef.await(),
                        seriesDef.await(),
                        manhwaDef.await(),
                        mangaDef.await(),
                        kdramaDef.await(),
                        indiaDef.await(),
                    )
                }
            }
        }
    }

    suspend fun searchMedia(query: String, category: MediaCategory = MediaCategory.ALL): List<MediaItem> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isBlank()) return@withContext emptyList()
            val cacheKey = "search-${category.wire}-${clean.lowercase()}"
            getCached<List<MediaItem>>(cacheKey)?.let { return@withContext it }

            val tasks = coroutineScope {
                val jobs = mutableListOf<kotlinx.coroutines.Deferred<List<MediaItem>>>()

                if (category in listOf(MediaCategory.ALL, MediaCategory.MOVIES, MediaCategory.SERIES, MediaCategory.KDRAMA, MediaCategory.INDIA)) {
                    jobs += async {
                        val enc = URLEncoder.encode(clean, "UTF-8")
                        val json = fetchJson("$TMDB_BASE/search/multi?api_key=$TMDB_API_KEY&query=$enc&include_adult=false")
                        val results = json?.optJSONArray("results") ?: JSONArray()
                        buildList {
                            for (i in 0 until results.length()) {
                                val r = results.optJSONObject(i) ?: continue
                                val mediaType = r.optString("media_type", "")
                                if ((mediaType == "movie" || mediaType == "tv") && !r.optString("poster_path", "").isNullOrBlank() && r.optString("poster_path") != "null") {
                                    val item = normalizeTmdbItem(r)
                                    if (category == MediaCategory.ALL || category == MediaCategory.INDIA || item.category == category.wire) {
                                        add(item)
                                    }
                                    if (size >= 12) break
                                }
                            }
                        }
                    }
                }

                if (category == MediaCategory.ALL || category == MediaCategory.ANIME) {
                    jobs += async {
                        val aniQuery = """
                            query (${'$'}search: String) {
                              Page(page: 1, perPage: 10) {
                                media(type: ANIME, search: ${'$'}search, isAdult: false, sort: POPULARITY_DESC) {
                                  id idMal format status
                                  title { romaji english native }
                                  coverImage { extraLarge large }
                                  bannerImage
                                  description(asHtml: false)
                                  averageScore genres seasonYear startDate { year }
                                  episodes popularity
                                  studios(isMain: true) { nodes { name } }
                                  trailer { id site }
                                }
                              }
                            }
                        """.trimIndent()
                        val body = JSONObject().apply {
                            put("query", aniQuery)
                            put("variables", JSONObject().apply { put("search", clean) })
                        }
                        val json = postJson(ANILIST_URL, body)
                        val arr = json?.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media") ?: JSONArray()
                        buildList {
                            for (i in 0 until arr.length()) {
                                arr.optJSONObject(i)?.let { add(normalizeAniListAnime(it)) }
                            }
                        }
                    }
                }

                if (category == MediaCategory.ALL || category == MediaCategory.MANHWA || category == MediaCategory.MANGA) {
                    jobs += async {
                        val enc = URLEncoder.encode(clean, "UTF-8")
                        val url = "$MANGADEX_BASE/manga?title=$enc&limit=20&availableTranslatedLanguage[]=en&contentRating[]=safe&contentRating[]=suggestive&includes[]=cover_art&includes[]=author&includes[]=artist&order[relevance]=desc"
                        val json = fetchJson(url)
                        val arr = json?.optJSONArray("data") ?: JSONArray()
                        buildList {
                            for (i in 0 until arr.length()) {
                                val m = arr.optJSONObject(i) ?: continue
                                val origLang = m.optJSONObject("attributes")?.optString("originalLanguage", "") ?: ""
                                val kind = if (origLang == "ja") "manga" else "manhwa"
                                val item = normalizeMangaDexItem(m, kind)
                                if (item.poster.isNotBlank() && (category == MediaCategory.ALL || item.category == category.wire)) {
                                    add(item)
                                }
                            }
                        }
                    }
                }

                jobs.awaitAll()
            }

            val qKey = titleKey(clean)
            fun relevance(title: String): Int {
                val t = titleKey(title)
                if (t.isBlank()) return 4
                if (t == qKey) return 0
                if (t.startsWith(qKey)) return 1
                if (t.contains(qKey)) return 2
                return 3
            }

            val merged = tasks.flatten().sortedBy { relevance(it.title) }
            val seen = HashSet<String>()
            val unique = merged.filter { item ->
                val k = "${item.category}:${titleKey(item.title)}"
                seen.add(k)
            }
            setCached(cacheKey, unique, 3 * 60 * 1000L)
            unique
        }

    // =========================================================================
    // FULL DETAILS (Cast, Seasons, Chapters, Trailer, Recommendations)
    // =========================================================================

    suspend fun fetchMediaDetails(source: String, sourceId: String): MediaItem? =
        withContext(Dispatchers.IO) {
            val cacheKey = "details-$source-$sourceId"
            getCached<MediaItem>(cacheKey)?.let { return@withContext it }

            val result: MediaItem? = when (source) {
                "tmdb-movie", "tmdb-tv" -> fetchTmdbDetails(source, sourceId)
                "anilist-anime" -> fetchAniListDetails(sourceId)
                "mangadex-manhwa", "mangadex-manga" -> fetchMangaDetails(source, sourceId)
                else -> null
            }
            if (result != null) setCached(cacheKey, result, 15 * 60 * 1000L)
            result
        }

    // =========================================================================
    // REVIEWS FROM TMDB / ANILIST
    // =========================================================================

    suspend fun fetchExternalReviews(media: MediaItem): List<com.eclipsestream.mobile.model.ReviewItem> =
        withContext(Dispatchers.IO) {
            when (media.source) {
                "tmdb-movie", "tmdb-tv" -> fetchTmdbReviews(media)
                "anilist-anime" -> fetchAniListReviews(media)
                else -> emptyList()
            }
        }

    private fun fetchTmdbReviews(media: MediaItem): List<com.eclipsestream.mobile.model.ReviewItem> {
        val type = if (media.source == "tmdb-movie") "movie" else "tv"
        val json = fetchJson("$TMDB_BASE/$type/${URLEncoder.encode(media.sourceId, "UTF-8")}/reviews?api_key=$TMDB_API_KEY") ?: return emptyList()
        val arr = json.optJSONArray("results") ?: return emptyList()
        return buildList {
            for (i in 0 until minOf(arr.length(), 8)) {
                val r = arr.optJSONObject(i) ?: continue
                val content = stripHtml(r.optString("content", ""))
                if (content.isBlank()) continue
                val rawRating = r.optJSONObject("author_details")?.optDouble("rating", 0.0) ?: 0.0
                add(
                    com.eclipsestream.mobile.model.ReviewItem(
                        id = r.optString("id", "tmdb-$i"),
                        sourceLabel = "TMDB",
                        author = r.optString("author", "TMDB user").ifBlank { "TMDB user" },
                        rating = rawRating.toInt().coerceIn(0, 10),
                        body = content.take(1400),
                        updatedAt = r.optString("updated_at", ""),
                    ),
                )
            }
        }
    }

    private fun fetchAniListReviews(media: MediaItem): List<com.eclipsestream.mobile.model.ReviewItem> {
        val aniId = media.sourceId.toIntOrNull() ?: return emptyList()
        val query = """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) {
                reviews(perPage: 6, sort: RATING_DESC) {
                  nodes { id summary body(asHtml: false) rating score user { name } }
                }
              }
            }
        """.trimIndent()
        val payload = JSONObject().apply {
            put("query", query)
            put("variables", JSONObject().apply { put("id", aniId) })
        }
        val json = postJson(ANILIST_URL, payload) ?: return emptyList()
        val nodes = json.optJSONObject("data")?.optJSONObject("Media")?.optJSONObject("reviews")?.optJSONArray("nodes")
            ?: return emptyList()
        return buildList {
            for (i in 0 until nodes.length()) {
                val n = nodes.optJSONObject(i) ?: continue
                val text = n.optString("body", "").ifBlank { n.optString("summary", "") }
                if (text.isBlank()) continue
                add(
                    com.eclipsestream.mobile.model.ReviewItem(
                        id = n.optString("id", "anilist-$i"),
                        sourceLabel = "AniList",
                        author = n.optJSONObject("user")?.optString("name", "AniList user") ?: "AniList user",
                        rating = (n.optInt("score", 0) / 10).coerceIn(0, 10),
                        body = stripHtml(text).take(1400),
                    ),
                )
            }
        }
    }

    /** Internet profile links for a cast member (TMDB person id, IMDb, socials, search). */
    suspend fun fetchPersonLinks(personId: String, name: String): List<Pair<String, String>> =
        withContext(Dispatchers.IO) {
            val links = linkedMapOf<String, String>()
            if (personId.isNotBlank() && personId.all { it.isDigit() }) {
                links["TMDB profile"] = "https://www.themoviedb.org/person/$personId"
                val json = fetchJson("$TMDB_BASE/person/$personId/external_ids?api_key=$TMDB_API_KEY")
                val imdb = json?.optString("imdb_id", "").orEmpty()
                if (imdb.isNotBlank()) links["IMDb"] = "https://www.imdb.com/name/$imdb/"
                val instagram = json?.optString("instagram_id", "").orEmpty()
                if (instagram.isNotBlank()) links["Instagram"] = "https://www.instagram.com/$instagram/"
                val twitter = json?.optString("twitter_id", "").orEmpty()
                if (twitter.isNotBlank()) links["X (Twitter)"] = "https://x.com/$twitter"
                val facebook = json?.optString("facebook_id", "").orEmpty()
                if (facebook.isNotBlank()) links["Facebook"] = "https://www.facebook.com/$facebook/"
                val tiktok = json?.optString("tiktok_id", "").orEmpty()
                if (tiktok.isNotBlank()) links["TikTok"] = "https://www.tiktok.com/@$tiktok"
            }
            if (name.isNotBlank()) {
                val enc = URLEncoder.encode(name, "UTF-8")
                links["Wikipedia"] = "https://en.wikipedia.org/w/index.php?search=$enc"
                links["Google"] = "https://www.google.com/search?q=$enc"
            }
            links.map { it.key to it.value }
        }

    private suspend fun fetchTmdbDetails(source: String, id: String): MediaItem? {
        val tmdbType = if (source == "tmdb-movie") "movie" else "tv"
        val encId = URLEncoder.encode(id, "UTF-8")
        val data = fetchJson("$TMDB_BASE/$tmdbType/$encId?api_key=$TMDB_API_KEY&append_to_response=credits,videos,recommendations")
            ?: return null

        val base = normalizeTmdbItem(data, if (tmdbType == "movie") "movies" else null)
        val credits = data.optJSONObject("credits")
        val castArr = credits?.optJSONArray("cast") ?: JSONArray()
        val cast = buildList {
            for (i in 0 until minOf(castArr.length(), 14)) {
                val c = castArr.optJSONObject(i) ?: continue
                val profile = c.optString("profile_path", "").takeIf { it.isNotBlank() && it != "null" }
                add(
                    CastMember(
                        id = c.optString("id", ""),
                        name = c.optString("name", ""),
                        character = c.optString("character", ""),
                        image = profile?.let { "$TMDB_IMG_W185$it" } ?: "",
                        role = c.optString("known_for_department", "Acting"),
                    ),
                )
            }
        }

        val directors = mutableSetOf<String>()
        val crewArr = credits?.optJSONArray("crew") ?: JSONArray()
        for (i in 0 until crewArr.length()) {
            val c = crewArr.optJSONObject(i) ?: continue
            val job = c.optString("job", "")
            if (job == "Director" || job == "Creator") {
                c.optString("name", "").takeIf { it.isNotBlank() }?.let { directors.add(it) }
            }
        }
        val createdBy = data.optJSONArray("created_by") ?: JSONArray()
        for (i in 0 until createdBy.length()) {
            createdBy.optJSONObject(i)?.optString("name", "")?.takeIf { it.isNotBlank() }?.let { directors.add(it) }
        }

        val videos = data.optJSONObject("videos")?.optJSONArray("results") ?: JSONArray()
        var trailerKey: String? = null
        for (i in 0 until videos.length()) {
            val v = videos.optJSONObject(i) ?: continue
            val site = v.optString("site", "")
            val type = v.optString("type", "")
            if (site == "YouTube" && (type == "Trailer" || type == "Teaser")) {
                trailerKey = v.optString("key", "").takeIf { it.isNotBlank() }
                if (trailerKey != null) break
            }
        }

        val seasonsArr = data.optJSONArray("seasons") ?: JSONArray()
        val seasons = buildList {
            for (i in 0 until seasonsArr.length()) {
                val s = seasonsArr.optJSONObject(i) ?: continue
                val num = s.optInt("season_number", 0)
                if (num > 0) {
                    val p = s.optString("poster_path", "").takeIf { it.isNotBlank() && it != "null" }
                    add(
                        SeasonInfo(
                            seasonNumber = num,
                            name = s.optString("name", "Season $num").ifBlank { "Season $num" },
                            episodeCount = s.optInt("episode_count", 1).coerceAtLeast(1),
                            airDate = s.optString("air_date", ""),
                            poster = p?.let { "$TMDB_IMG_W500$it" } ?: "",
                        ),
                    )
                }
            }
        }

        val recArr = data.optJSONObject("recommendations")?.optJSONArray("results") ?: JSONArray()
        val recommendations = buildList {
            for (i in 0 until recArr.length()) {
                val r = recArr.optJSONObject(i) ?: continue
                val p = r.optString("poster_path", "")
                if (p.isNotBlank() && p != "null") {
                    add(normalizeTmdbItem(r))
                    if (size >= 8) break
                }
            }
        }

        val epRunTime = data.optJSONArray("episode_run_time")?.optInt(0, -1)?.takeIf { it > 0 }
        val runtime = data.optInt("runtime", -1).takeIf { it > 0 } ?: epRunTime

        return base.copy(
            tagline = data.optString("tagline", ""),
            status = data.optString("status", ""),
            runtime = runtime,
            voteCount = data.optInt("vote_count", 0),
            directorOrCreator = directors.take(3).joinToString(", "),
            cast = cast,
            seasons = seasons,
            trailerYoutubeId = trailerKey,
            recommendations = recommendations,
        )
    }

    private suspend fun fetchAniListDetails(id: String): MediaItem? {
        val aniId = id.toIntOrNull() ?: return null
        val aniQuery = """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) {
                id idMal format status duration
                title { romaji english native }
                coverImage { extraLarge large }
                bannerImage
                description(asHtml: false)
                averageScore meanScore popularity
                genres season seasonYear
                startDate { year }
                episodes
                nextAiringEpisode { episode }
                studios(isMain: true) { nodes { name } }
                trailer { id site }
                characters(sort: [ROLE, RELEVANCE], perPage: 12) {
                  edges {
                    role
                    node { id name { full } image { large medium } }
                    voiceActors(language: JAPANESE, sort: RELEVANCE) {
                      id name { full } image { large medium }
                    }
                  }
                }
                recommendations(perPage: 8, sort: RATING_DESC) {
                  nodes {
                    mediaRecommendation {
                      id idMal format status
                      title { romaji english native }
                      coverImage { extraLarge large }
                      bannerImage
                      description(asHtml: false)
                      averageScore genres seasonYear startDate { year }
                      episodes popularity
                      studios(isMain: true) { nodes { name } }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val body = JSONObject().apply {
            put("query", aniQuery)
            put("variables", JSONObject().apply { put("id", aniId) })
        }
        val json = postJson(ANILIST_URL, body)
        val m = json?.optJSONObject("data")?.optJSONObject("Media") ?: return null
        val base = normalizeAniListAnime(m)

        val titleObj = m.optJSONObject("title")
        val searchTitle = titleObj?.optString("english", "")?.takeIf { it.isNotBlank() && it != "null" }
            ?: titleObj?.optString("romaji", "")?.takeIf { it.isNotBlank() && it != "null" }
            ?: base.title
        val mediaType = if (m.optString("format") == "MOVIE") "movie" else "tv"
        val year = m.optInt("seasonYear", 0).takeIf { it > 0 }
            ?: m.optJSONObject("startDate")?.optInt("year", 0)?.takeIf { it > 0 }
        val resolved = resolveTMDBForTitle(
            title = searchTitle,
            mediaType = mediaType,
            year = year,
            requireAnimation = m.optString("format") != "MOVIE",
        )

        val edges = m.optJSONObject("characters")?.optJSONArray("edges") ?: JSONArray()
        val cast = buildList {
            for (i in 0 until edges.length()) {
                val edge = edges.optJSONObject(i) ?: continue
                val node = edge.optJSONObject("node")
                val va = edge.optJSONArray("voiceActors")?.optJSONObject(0)
                val nodeImg = node?.optJSONObject("image")
                val vaImg = va?.optJSONObject("image")
                add(
                    CastMember(
                        id = node?.optString("id", "") ?: "",
                        name = va?.optJSONObject("name")?.optString("full", "")?.takeIf { it.isNotBlank() }
                            ?: node?.optJSONObject("name")?.optString("full", "Unknown")
                            ?: "Unknown",
                        character = node?.optJSONObject("name")?.optString("full", "") ?: "",
                        image = nodeImg?.optString("large", "")?.takeIf { it.isNotBlank() && it != "null" }
                            ?: nodeImg?.optString("medium", "") ?: "",
                        vaImage = vaImg?.optString("large", "")?.takeIf { it.isNotBlank() && it != "null" }
                            ?: vaImg?.optString("medium", "") ?: "",
                        role = if (edge.optString("role") == "MAIN") "Main" else "Supporting",
                    ),
                )
            }
        }

        val recNodes = m.optJSONObject("recommendations")?.optJSONArray("nodes") ?: JSONArray()
        val recommendations = buildList {
            for (i in 0 until recNodes.length()) {
                val rec = recNodes.optJSONObject(i)?.optJSONObject("mediaRecommendation") ?: continue
                val cov = rec.optJSONObject("coverImage")
                if (!cov?.optString("extraLarge", "").isNullOrBlank() || !cov?.optString("large", "").isNullOrBlank()) {
                    add(normalizeAniListAnime(rec))
                }
            }
        }

        return base.copy(
            tmdbId = resolved?.first,
            backdrop = base.backdrop.ifBlank { resolved?.second.orEmpty() }.ifBlank { base.poster },
            runtime = m.optInt("duration", 24).takeIf { it > 0 } ?: 24,
            directorOrCreator = base.studio,
            cast = cast,
            seasons = listOf(
                SeasonInfo(
                    seasonNumber = 1,
                    name = "Season 1",
                    episodeCount = base.totalEpisodes ?: 12,
                    airDate = base.year,
                ),
            ),
            recommendations = recommendations,
        )
    }

    private suspend fun fetchMangaDetails(source: String, id: String): MediaItem? = coroutineScope {
        val kind = if (source == "mangadex-manga") "manga" else "manhwa"
        val encId = URLEncoder.encode(id, "UTF-8")
        val mangaDef = async { fetchJson("$MANGADEX_BASE/manga/$encId?includes[]=cover_art&includes[]=author&includes[]=artist") }
        val feedDef = async {
            fetchJson("$MANGADEX_BASE/manga/$encId/feed?limit=500&order[chapter]=asc&includes[]=scanlation_group&contentRating[]=safe&contentRating[]=suggestive")
        }
        val statsDef = async { fetchJson("$MANGADEX_BASE/statistics/manga/$encId") }

        val manga = mangaDef.await()?.optJSONObject("data") ?: return@coroutineScope null
        var base = normalizeMangaDexItem(manga, kind)

        val bayesian = statsDef.await()?.optJSONObject("statistics")?.optJSONObject(id)
            ?.optJSONObject("rating")?.optDouble("bayesian", 0.0) ?: 0.0
        if (bayesian > 0.0) {
            base = base.copy(score = String.format(java.util.Locale.US, "%.1f", bayesian))
        }

        val rawChapters = feedDef.await()?.optJSONArray("data") ?: JSONArray()
        fun langRank(lang: String): Int = when (lang.lowercase()) {
            "en" -> 0
            "es", "es-la", "pt", "pt-br" -> 1
            "fr", "de", "it", "id", "ru", "tr", "vi", "ar", "uk", "pl" -> 2
            "la", "eo", "tl" -> 4
            else -> 3
        }

        val chapterMap = LinkedHashMap<String, ManhwaChapter>()
        for (i in 0 until rawChapters.length()) {
            val ch = rawChapters.optJSONObject(i) ?: continue
            val attrs = ch.optJSONObject("attributes") ?: continue
            val chNum = attrs.optString("chapter", "0").takeIf { it.isNotBlank() && it != "null" } ?: "0"
            val pages = attrs.optInt("pages", 0)
            val extUrl = attrs.optString("externalUrl", "").takeIf { it.isNotBlank() && it != "null" }
            val language = attrs.optString("translatedLanguage", "")
            var groupName = "Community"
            val rels = ch.optJSONArray("relationships") ?: JSONArray()
            for (j in 0 until rels.length()) {
                val rel = rels.optJSONObject(j)
                if (rel?.optString("type") == "scanlation_group") {
                    groupName = rel.optJSONObject("attributes")?.optString("name", "Community")?.ifBlank { "Community" } ?: "Community"
                    break
                }
            }
            val entry = ManhwaChapter(
                id = ch.optString("id", ""),
                chapter = chNum,
                title = attrs.optString("title", "").takeIf { it.isNotBlank() && it != "null" } ?: "Chapter $chNum",
                pages = pages,
                externalUrl = extUrl,
                language = language.uppercase(),
                scanlationGroup = groupName,
                publishAt = attrs.optString("publishAt", ""),
            )
            fun rank(c: ManhwaChapter) = (if (c.pages > 0 && c.externalUrl == null) 0 else 10) + langRank(c.language)
            val existing = chapterMap[chNum]
            if (existing == null || rank(entry) < rank(existing)) {
                chapterMap[chNum] = entry
            }
        }

        var readableChapters = chapterMap.values
            .filter { it.pages > 0 && it.externalUrl == null }
            .sortedBy { it.chapter.toDoubleOrNull() ?: 0.0 }
        var pageSource = if (readableChapters.isNotEmpty()) "MangaDex" else ""

        // Compare Atsumaru & MangaPill so licensed series get complete chapter lists
        val altTitlesArr = manga.optJSONObject("attributes")?.optJSONArray("altTitles") ?: JSONArray()
        val candidates = linkedSetOf<String>()
        if (base.title.length > 2) candidates.add(base.title)
        if (base.originalTitle.length > 2) candidates.add(base.originalTitle)
        for (i in 0 until altTitlesArr.length()) {
            val obj = altTitlesArr.optJSONObject(i) ?: continue
            obj.keys().forEach { k ->
                val v = obj.optString(k, "").trim()
                if (v.length > 2) candidates.add(v)
            }
        }
        val primary = candidates.take(4)

        val atsuResults = primary.map { candidate ->
            async {
                val hit = atsuSearch(candidate) ?: return@async null
                atsuChapters(hit.first)
            }
        }.awaitAll()

        for (found in atsuResults) {
            if (found != null && found.size > readableChapters.size) {
                readableChapters = found
                pageSource = "Atsumaru"
            }
        }

        if (readableChapters.size < 5) {
            val pillResults = primary.map { candidate ->
                async {
                    val pill = searchPill(candidate) ?: return@async null
                    pillChapters(pill.first, pill.second)
                }
            }.awaitAll()
            for (found in pillResults) {
                if (found != null && found.size > readableChapters.size) {
                    readableChapters = found
                    pageSource = "MangaPill"
                }
            }
        }

        // Non-critical AniList character + banner enrichment
        var cast: List<CastMember> = emptyList()
        var backdrop = base.backdrop
        try {
            val aniMangaQuery = """
                query (${'$'}search: String) {
                  Media(search: ${'$'}search, type: MANGA) {
                    bannerImage
                    characters(sort: [ROLE, RELEVANCE], perPage: 10) {
                      edges {
                        role
                        node { id name { full } image { large medium } }
                      }
                    }
                  }
                }
            """.trimIndent()
            val aniBody = JSONObject().apply {
                put("query", aniMangaQuery)
                put("variables", JSONObject().apply { put("search", base.title) })
            }
            val aniRes = postJson(ANILIST_URL, aniBody, timeoutMs = 4500)
            val aniMedia = aniRes?.optJSONObject("data")?.optJSONObject("Media")
            val banner = aniMedia?.optString("bannerImage", "")?.takeIf { it.isNotBlank() && it != "null" }
            if (banner != null) backdrop = banner
            val charEdges = aniMedia?.optJSONObject("characters")?.optJSONArray("edges") ?: JSONArray()
            cast = buildList {
                for (i in 0 until charEdges.length()) {
                    val edge = charEdges.optJSONObject(i) ?: continue
                    val node = edge.optJSONObject("node") ?: continue
                    val role = edge.optString("role", "")
                    val img = node.optJSONObject("image")
                    add(
                        CastMember(
                            id = node.optString("id", ""),
                            name = node.optJSONObject("name")?.optString("full", "") ?: "",
                            character = if (role == "MAIN") "Main Character" else "Supporting Character",
                            image = img?.optString("large", "")?.takeIf { it.isNotBlank() && it != "null" }
                                ?: img?.optString("medium", "") ?: "",
                            role = if (role == "MAIN") "Main" else "Supporting",
                        ),
                    )
                }
            }
        } catch (_: Exception) {
        }

        base.copy(
            backdrop = backdrop,
            totalChapters = maxOf(base.totalChapters ?: 0, readableChapters.size).takeIf { it > 0 } ?: 1,
            directorOrCreator = listOf(base.author, base.artist).filter { it.isNotBlank() }.joinToString(" · "),
            cast = cast,
            chapters = readableChapters,
            hasInSitePages = readableChapters.isNotEmpty(),
            pageSource = pageSource,
        )
    }

    // =========================================================================
    // CHAPTER PAGES & OFFLINE DOWNLOAD
    // =========================================================================

    suspend fun fetchChapterPages(chapterId: String): List<String> = withContext(Dispatchers.IO) {
        val cacheKey = "pages-$chapterId"
        getCached<List<String>>(cacheKey)?.let { return@withContext it }

        val pages: List<String> = when {
            chapterId.startsWith("pill:") -> pillPages(chapterId.removePrefix("pill:"))
            chapterId.startsWith("atsu:") -> {
                val rest = chapterId.removePrefix("atsu:")
                val idx = rest.indexOf(':')
                if (idx > 0) atsuPages(rest.substring(0, idx), rest.substring(idx + 1)) else emptyList()
            }
            else -> {
                val enc = URLEncoder.encode(chapterId, "UTF-8")
                val data = fetchJson("$MANGADEX_BASE/at-home/server/$enc", timeoutMs = 12000)
                val baseUrl = data?.optString("baseUrl", "")?.takeIf { it.isNotBlank() && it != "null" }
                val chObj = data?.optJSONObject("chapter")
                val hash = chObj?.optString("hash", "")?.takeIf { it.isNotBlank() && it != "null" }
                if (baseUrl != null && hash != null) {
                    val dataSaver = chObj.optJSONArray("dataSaver")
                    val fullData = chObj.optJSONArray("data")
                    val useSaver = dataSaver != null && dataSaver.length() > 0
                    val files = if (useSaver) dataSaver else fullData
                    val folder = if (useSaver) "data-saver" else "data"
                    buildList {
                        if (files != null) {
                            for (i in 0 until files.length()) {
                                val f = files.optString(i, "")
                                if (f.isNotBlank()) add("$baseUrl/$folder/$hash/$f")
                            }
                        }
                    }
                } else {
                    emptyList()
                }
            }
        }
        if (pages.isNotEmpty()) setCached(cacheKey, pages, 10 * 60 * 1000L)
        pages
    }

    suspend fun downloadChapterImageBytes(pageUrls: List<String>): List<Pair<String, ByteArray>> =
        withContext(Dispatchers.IO) {
            if (pageUrls.isEmpty()) return@withContext emptyList()
            val results = arrayOfNulls<Pair<String, ByteArray>>(pageUrls.size)
            coroutineScope {
                pageUrls.chunked(4).forEachIndexed { chunkIdx, chunk ->
                    chunk.mapIndexed { offset, url ->
                        async {
                            val index = chunkIdx * 4 + offset
                            try {
                                val referer = try {
                                    val host = URL(url).host.lowercase()
                                    when {
                                        host.contains("readdetectiveconan") -> "https://mangapill.com/"
                                        host.contains("atsu.moe") -> "https://atsu.moe/"
                                        host.contains("mangadex") -> "https://mangadex.org/"
                                        else -> "${URL(url).protocol}://$host/"
                                    }
                                } catch (_: Exception) {
                                    "https://mangadex.org/"
                                }
                                val req = Request.Builder()
                                    .url(url)
                                    .header("User-Agent", PROBE_UA)
                                    .header("Referer", referer)
                                    .build()
                                apiClient.newCall(req).execute().use { res ->
                                    if (res.isSuccessful) {
                                        val bytes = res.body?.bytes()
                                        if (bytes != null && bytes.isNotEmpty()) {
                                            val extMatch = Regex("\\.(jpe?g|png|webp|gif)(?:\\?|$)", RegexOption.IGNORE_CASE)
                                                .find(url)
                                            val ext = extMatch?.groupValues?.getOrNull(1)?.lowercase() ?: "jpg"
                                            results[index] = ext to bytes
                                        }
                                    }
                                }
                            } catch (_: Exception) {
                            }
                        }
                    }.awaitAll()
                }
            }
            results.filterNotNull()
        }

    // =========================================================================
    // UPSTREAM FETCHERS (TMDB, AniList, MangaDex, Atsumaru, MangaPill)
    // =========================================================================

    private fun isReleasedTMDBItem(r: JSONObject, todayIso: String): Boolean {
        val poster = r.optString("poster_path", "")
        if (poster.isBlank() || poster == "null") return false
        val releaseDate = r.optString("release_date", "").takeIf { it.isNotBlank() && it != "null" }
            ?: r.optString("first_air_date", "").takeIf { it.isNotBlank() && it != "null" }
            ?: return false
        if (releaseDate > todayIso) return false
        return r.optInt("vote_count", 0) > 0
    }

    private suspend fun fetchTmdbMovies(page: Int, language: String = "all"): List<MediaItem> {
        val lang = cleanLanguage(language)
        val key = "tmdb-movies-$lang-$page"
        getCached<List<MediaItem>>(key)?.let { return it }
        val url = if (lang != "all") {
            "$TMDB_BASE/discover/movie?api_key=$TMDB_API_KEY&with_original_language=${URLEncoder.encode(lang, "UTF-8")}&sort_by=popularity.desc&vote_count.gte=10&include_adult=false&page=$page"
        } else if (page == 1) {
            "$TMDB_BASE/trending/movie/week?api_key=$TMDB_API_KEY&page=$page"
        } else {
            "$TMDB_BASE/movie/popular?api_key=$TMDB_API_KEY&page=$page"
        }
        val today = LocalDate.now(ZoneOffset.UTC).toString()
        val arr = fetchJson(url)?.optJSONArray("results") ?: JSONArray()
        val items = buildList {
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                if (isReleasedTMDBItem(r, today)) add(normalizeTmdbItem(r, "movies"))
            }
        }
        if (items.isNotEmpty()) setCached(key, items)
        return items
    }

    private suspend fun fetchTmdbSeries(page: Int, language: String = "all"): List<MediaItem> {
        val lang = cleanLanguage(language)
        val key = "tmdb-series-$lang-$page"
        getCached<List<MediaItem>>(key)?.let { return it }
        val filtered = lang != "all"
        val url = if (filtered) {
            "$TMDB_BASE/discover/tv?api_key=$TMDB_API_KEY&with_original_language=${URLEncoder.encode(lang, "UTF-8")}&without_genres=16&sort_by=popularity.desc&vote_count.gte=10&include_adult=false&page=$page"
        } else if (page == 1) {
            "$TMDB_BASE/trending/tv/week?api_key=$TMDB_API_KEY&page=$page"
        } else {
            "$TMDB_BASE/tv/popular?api_key=$TMDB_API_KEY&page=$page"
        }
        val today = LocalDate.now(ZoneOffset.UTC).toString()
        val arr = fetchJson(url)?.optJSONArray("results") ?: JSONArray()
        val items = buildList {
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                val genreIds = extractGenreIds(r)
                if (!isReleasedTMDBItem(r, today) || genreIds.contains(16)) continue
                if (!filtered && r.optString("original_language") == "ko") continue
                add(normalizeTmdbItem(r, "series"))
            }
        }
        if (items.isNotEmpty()) setCached(key, items)
        return items
    }

    private suspend fun fetchTmdbKDrama(page: Int, language: String = "all"): List<MediaItem> {
        val lang = cleanLanguage(language)
        val key = "tmdb-kdrama-$lang-$page"
        getCached<List<MediaItem>>(key)?.let { return it }
        val url = if (lang != "all") {
            "$TMDB_BASE/discover/tv?api_key=$TMDB_API_KEY&with_original_language=${URLEncoder.encode(lang, "UTF-8")}&with_genres=18&without_genres=16%2C10762%2C10763%2C10764%2C10767&vote_count.gte=10&sort_by=popularity.desc&page=$page"
        } else {
            "$TMDB_BASE/discover/tv?api_key=$TMDB_API_KEY&with_origin_country=KR|CN|TW|JP|TH&with_genres=18&without_genres=16%2C10762%2C10763%2C10764%2C10767&vote_count.gte=10&sort_by=popularity.desc&page=$page"
        }
        val today = LocalDate.now(ZoneOffset.UTC).toString()
        val arr = fetchJson(url)?.optJSONArray("results") ?: JSONArray()
        val items = buildList {
            for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                if (isReleasedTMDBItem(r, today)) add(normalizeTmdbItem(r, "kdrama"))
                if (size >= 20) break
            }
        }
        if (items.isNotEmpty()) setCached(key, items)
        return items
    }

    private suspend fun fetchTmdbIndia(page: Int, language: String): List<MediaItem> = coroutineScope {
        val lang = cleanLanguage(language)
        val key = "tmdb-india-v2-$lang-$page"
        getCached<List<MediaItem>>(key)?.let { return@coroutineScope it }
        val langFilter = if (lang != "all") {
            "&with_original_language=${URLEncoder.encode(lang, "UTF-8")}"
        } else ""
        val common = "api_key=$TMDB_API_KEY&with_origin_country=IN$langFilter&without_genres=16&sort_by=popularity.desc&page=$page"
        val tvDef = async { fetchJson("$TMDB_BASE/discover/tv?$common") }
        val movieDef = async { fetchJson("$TMDB_BASE/discover/movie?$common") }
        val today = LocalDate.now(ZoneOffset.UTC).toString()

        val tvArr = tvDef.await()?.optJSONArray("results") ?: JSONArray()
        val mvArr = movieDef.await()?.optJSONArray("results") ?: JSONArray()
        val tv = buildList {
            for (i in 0 until tvArr.length()) {
                val r = tvArr.optJSONObject(i) ?: continue
                if (isReleasedTMDBItem(r, today)) add(normalizeTmdbItem(r, "india"))
            }
        }
        val movies = buildList {
            for (i in 0 until mvArr.length()) {
                val r = mvArr.optJSONObject(i) ?: continue
                if (isReleasedTMDBItem(r, today)) add(normalizeTmdbItem(r, "india"))
            }
        }
        val items = mutableListOf<MediaItem>()
        val maxLen = maxOf(tv.size, movies.size)
        var i = 0
        while (i < maxLen && items.size < 40) {
            movies.getOrNull(i)?.let { items.add(it) }
            tv.getOrNull(i)?.let { items.add(it) }
            i++
        }
        if (items.isNotEmpty()) setCached(key, items)
        items
    }

    private suspend fun fetchAniListAnime(page: Int, perPage: Int): List<MediaItem> {
        val key = "anilist-$page-$perPage"
        getCached<List<MediaItem>>(key)?.let { return it }
        val query = """
            query (${'$'}page: Int, ${'$'}perPage: Int) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                media(type: ANIME, sort: [TRENDING_DESC, POPULARITY_DESC], isAdult: false) {
                  id idMal format status
                  title { romaji english native }
                  coverImage { extraLarge large }
                  bannerImage
                  description(asHtml: false)
                  averageScore genres seasonYear startDate { year }
                  episodes nextAiringEpisode { episode }
                  popularity
                  studios(isMain: true) { nodes { name } }
                  trailer { id site }
                }
              }
            }
        """.trimIndent()
        val body = JSONObject().apply {
            put("query", query)
            put("variables", JSONObject().apply {
                put("page", page)
                put("perPage", perPage)
            })
        }
        val arr = postJson(ANILIST_URL, body)?.optJSONObject("data")?.optJSONObject("Page")?.optJSONArray("media")
            ?: JSONArray()
        val items = buildList {
            for (i in 0 until arr.length()) {
                val m = arr.optJSONObject(i) ?: continue
                val cov = m.optJSONObject("coverImage")
                if (!cov?.optString("extraLarge", "").isNullOrBlank() || !cov?.optString("large", "").isNullOrBlank()) {
                    add(normalizeAniListAnime(m))
                }
            }
        }
        if (items.isNotEmpty()) setCached(key, items)
        return items
    }

    private suspend fun fetchMangaDexReadable(page: Int, limit: Int, kind: String): List<MediaItem> {
        val key = "mangadex-$kind-$page-$limit"
        getCached<List<MediaItem>>(key)?.let { return it }
        val offset = (page - 1) * limit
        val origin = if (kind == "manga") "ja" else "ko"
        val url = "$MANGADEX_BASE/manga?limit=$limit&offset=$offset&originalLanguage[]=$origin&hasAvailableChapters=true&order[followedCount]=desc&contentRating[]=safe&contentRating[]=suggestive&includes[]=cover_art&includes[]=author&includes[]=artist"
        val rawArr = fetchJson(url)?.optJSONArray("data") ?: JSONArray()
        val ids = buildList {
            for (i in 0 until rawArr.length()) {
                rawArr.optJSONObject(i)?.optString("id", "")?.takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
        val statsMap = if (ids.isNotEmpty()) {
            val statQuery = ids.joinToString("&") { "manga[]=${URLEncoder.encode(it, "UTF-8")}" }
            fetchJson("$MANGADEX_BASE/statistics/manga?$statQuery")?.optJSONObject("statistics")
        } else null

        val items = buildList {
            for (i in 0 until rawArr.length()) {
                val m = rawArr.optJSONObject(i) ?: continue
                var item = normalizeMangaDexItem(m, kind)
                val bayesian = statsMap?.optJSONObject(item.sourceId)?.optJSONObject("rating")?.optDouble("bayesian", 0.0) ?: 0.0
                if (bayesian > 0.0) {
                    item = item.copy(score = String.format(java.util.Locale.US, "%.1f", bayesian))
                }
                if (item.poster.isNotBlank()) add(item)
            }
        }
        if (items.isNotEmpty()) setCached(key, items)
        return items
    }

    private suspend fun resolveTMDBForTitle(
        title: String,
        mediaType: String,
        year: Int?,
        requireAnimation: Boolean,
    ): Pair<String, String>? {
        val clean = title.replace(Regex("\\([^)]*\\)"), "").replace(Regex("Season\\s*\\d+", RegexOption.IGNORE_CASE), "").trim()
        if (clean.isBlank()) return null
        val enc = URLEncoder.encode(clean, "UTF-8")
        val data = fetchJson("$TMDB_BASE/search/$mediaType?api_key=$TMDB_API_KEY&query=$enc&include_adult=false") ?: return null
        val arr = data.optJSONArray("results") ?: return null
        val wantedYear = year ?: 0

        var bestObj: JSONObject? = null
        var bestScore = Double.NEGATIVE_INFINITY
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val itemTitle = item.optString("title", "").ifBlank { item.optString("name", "") }
            val original = item.optString("original_title", "").ifBlank { item.optString("original_name", "") }
            if (!sameTitle(itemTitle, clean) && !sameTitle(original, clean)) continue
            val releaseYear = (item.optString("release_date", "").ifBlank { item.optString("first_air_date", "") })
                .take(4).toIntOrNull() ?: 0
            if (wantedYear > 0 && releaseYear > 0 && kotlin.math.abs(releaseYear - wantedYear) > 1) continue
            if (requireAnimation && !extractGenreIds(item).contains(16)) continue

            val score = (if (titleKey(itemTitle) == titleKey(clean)) 4.0 else 0.0) +
                (if (original.isNotBlank() && titleKey(original) == titleKey(clean)) 2.0 else 0.0) +
                (if (wantedYear > 0 && releaseYear == wantedYear) 3.0 else if (wantedYear > 0) 0.0 else 1.0) +
                item.optDouble("vote_count", 0.0) / 100000.0
            if (score > bestScore) {
                bestScore = score
                bestObj = item
            }
        }
        val best = bestObj ?: return null
        val id = best.optString("id", "").takeIf { it.isNotBlank() } ?: return null
        val backdropPath = best.optString("backdrop_path", "").takeIf { it.isNotBlank() && it != "null" }
        return id to (backdropPath?.let { "$TMDB_IMG_ORIG$it" } ?: "")
    }

    // Atsumaru
    private suspend fun atsuSearch(title: String): Pair<String, String>? {
        val q = title.trim()
        if (q.isBlank()) return null
        val url = "$ATSU_BASE/collections/manga/documents/search?q=${URLEncoder.encode(q, "UTF-8")}" +
            "&query_by=title,englishTitle,otherNames&query_by_weights=4,3,2&num_typos=2,2,1" +
            "&prefix=true,true,true&include_fields=id,title,englishTitle" +
            "&filter_by=${URLEncoder.encode("medium:=Comic && hidden:!=true", "UTF-8")}&per_page=20"
        val hits = fetchJson(url, timeoutMs = 12000)?.optJSONArray("hits") ?: return null
        val docs = buildList {
            for (i in 0 until hits.length()) {
                val doc = hits.optJSONObject(i)?.optJSONObject("document") ?: continue
                val id = doc.optString("id", "")
                val t = doc.optString("title", "")
                val eng = doc.optString("englishTitle", "")
                if (id.isNotBlank() && t.isNotBlank()) add(Triple(id, t, eng))
            }
        }
        val wanted = titleKey(q)
        val picked = docs.firstOrNull { titleKey(it.second) == wanted }
            ?: docs.firstOrNull { titleKey(it.third) == wanted }
            ?: docs.firstOrNull { sameTitle(it.second, q) || sameTitle(it.third, q) }
            ?: return null
        return picked.first to picked.second
    }

    private suspend fun atsuChapters(mangaId: String): List<ManhwaChapter> {
        val full = fetchJson("$ATSU_BASE/api/manga/allChapters?mangaId=${URLEncoder.encode(mangaId, "UTF-8")}", timeoutMs = 14000)
        var list = full?.optJSONArray("chapters")
        if (list == null || list.length() == 0) {
            list = fetchJson("$ATSU_BASE/api/manga/page?id=${URLEncoder.encode(mangaId, "UTF-8")}", timeoutMs = 14000)
                ?.optJSONObject("mangaPage")?.optJSONArray("chapters")
        }
        if (list == null) return emptyList()
        val seen = HashSet<String>()
        val out = mutableListOf<ManhwaChapter>()
        for (i in 0 until list.length()) {
            val ch = list.optJSONObject(i) ?: continue
            val num = ch.opt("number")?.takeIf { it != JSONObject.NULL }?.toString() ?: ""
            val chId = ch.optString("id", "")
            val key = num.ifBlank { chId }
            if (key.isBlank() || !seen.add(key)) continue
            out += ManhwaChapter(
                id = "atsu:$mangaId:$chId",
                chapter = num.ifBlank { "0" },
                title = ch.optString("title", "").takeIf { it.isNotBlank() && it != "null" } ?: "Chapter $num",
                pages = ch.optInt("pageCount", 1).coerceAtLeast(1),
                externalUrl = null,
                language = "EN",
                scanlationGroup = "Atsumaru",
            )
        }
        return out.sortedBy { it.chapter.toDoubleOrNull() ?: 0.0 }
    }

    private suspend fun atsuPages(mangaId: String, chapterId: String): List<String> {
        val url = "$ATSU_BASE/api/read/chapter?mangaId=${URLEncoder.encode(mangaId, "UTF-8")}&chapterId=${URLEncoder.encode(chapterId, "UTF-8")}"
        val pages = fetchJson(url, timeoutMs = 14000)?.optJSONObject("readChapter")?.optJSONArray("pages")
            ?: return emptyList()
        return buildList {
            for (i in 0 until pages.length()) {
                val img = pages.optJSONObject(i)?.optString("image", "")?.takeIf { it.isNotBlank() && it != "null" } ?: continue
                val abs = when {
                    img.startsWith("http://") || img.startsWith("https://") -> img
                    img.startsWith("/static/") -> "$ATSU_CDN$img"
                    else -> "$ATSU_CDN/static/${img.trimStart('/')}"
                }
                add(abs)
            }
        }
    }

    // MangaPill
    private suspend fun searchPill(title: String): Pair<String, String>? {
        val q = title.trim()
        if (q.isBlank()) return null
        val html = fetchHtml("$MANGAPILL/search?q=${URLEncoder.encode(q, "UTF-8")}") ?: return null
        val re = Regex("""<a href="/manga/(\d+)/([a-z0-9-]+)" class="mb-2"[^>]*>\s*<div class="mt-3 font-black[^>]*>([^<]*)</div>""", RegexOption.IGNORE_CASE)
        val out = mutableListOf<Triple<String, String, String>>()
        for (m in re.findAll(html)) {
            out += Triple(m.groupValues[1], m.groupValues[2], m.groupValues[3].trim())
            if (out.size >= 12) break
        }
        if (out.isEmpty()) {
            val loose = Regex("""<a href="/manga/(\d+)/([a-z0-9-]+)"""", RegexOption.IGNORE_CASE)
            for (m in loose.findAll(html)) {
                val id = m.groupValues[1]
                val slug = m.groupValues[2]
                if (out.none { it.first == id }) {
                    out += Triple(id, slug, slug.replace("-", " "))
                }
                if (out.size >= 12) break
            }
        }
        val wanted = titleKey(q)
        val picked = out.firstOrNull { titleKey(it.third) == wanted }
            ?: out.firstOrNull { sameTitle(it.third, q) }
            ?: return null
        return picked.first to picked.second
    }

    private suspend fun pillChapters(seriesId: String, slug: String): List<ManhwaChapter> {
        val html = fetchHtml("$MANGAPILL/manga/$seriesId/$slug") ?: return emptyList()
        val re = Regex("""href="/chapters/(\d+-\d+)/([a-z0-9-]+)"""", RegexOption.IGNORE_CASE)
        val seen = LinkedHashMap<String, ManhwaChapter>()
        for (m in re.findAll(html)) {
            val chId = m.groupValues[1]
            val chSlug = m.groupValues[2]
            val num = Regex("""chapter-([0-9.]+)""", RegexOption.IGNORE_CASE).find(chSlug)?.groupValues?.getOrNull(1) ?: "0"
            if (!seen.containsKey(num)) {
                seen[num] = ManhwaChapter(
                    id = "pill:$chId",
                    chapter = num,
                    title = "Chapter $num",
                    pages = 1,
                    externalUrl = null,
                    language = "EN",
                    scanlationGroup = "MangaPill",
                )
            }
        }
        return seen.values.sortedBy { it.chapter.toDoubleOrNull() ?: 0.0 }
    }

    private suspend fun pillPages(chapterId: String): List<String> {
        val html = fetchHtml("$MANGAPILL/chapters/$chapterId") ?: return emptyList()
        val re = Regex("""<img[^>]*class="js-page"[^>]*data-src="([^"]+)"""", RegexOption.IGNORE_CASE)
        val pages = re.findAll(html).map { it.groupValues[1] }.toMutableList()
        if (pages.isEmpty()) {
            val alt = Regex("""<img[^>]*class="js-page"[^>]*src="([^"]+)"""", RegexOption.IGNORE_CASE)
            alt.findAll(html).forEach { pages.add(it.groupValues[1]) }
        }
        return pages
    }

    // =========================================================================
    // NORMALIZERS & HTTP HELPERS
    // =========================================================================

    private fun extractGenreIds(r: JSONObject): List<Int> {
        val arr = r.optJSONArray("genre_ids")
        if (arr != null) {
            return buildList {
                for (i in 0 until arr.length()) add(arr.optInt(i))
            }
        }
        val genres = r.optJSONArray("genres") ?: return emptyList()
        return buildList {
            for (i in 0 until genres.length()) {
                genres.optJSONObject(i)?.optInt("id")?.let { add(it) }
            }
        }
    }

    private fun normalizeTmdbItem(item: JSONObject, forcedCategory: String? = null): MediaItem {
        val isMovie = forcedCategory == "movies" ||
            item.optString("media_type") == "movie" ||
            (!item.optString("title", "").isNullOrBlank() && item.optString("title") != "null" &&
                (item.optString("name", "").isBlank() || item.optString("name") == "null"))

        val originArr = item.optJSONArray("origin_country") ?: JSONArray()
        val originCountries = buildList {
            for (i in 0 until originArr.length()) add(originArr.optString(i, ""))
        }
        val genreIds = extractGenreIds(item)
        val origLang = item.optString("original_language", "")

        var category = when (forcedCategory) {
            "india" -> if (isMovie) "movies" else "series"
            null -> if (isMovie) "movies" else "series"
            else -> forcedCategory
        }
        if (forcedCategory == null && !isMovie) {
            if (genreIds.contains(16) && origLang == "ja") {
                category = "anime"
            } else if (!genreIds.contains(16) && (originCountries.any { it in listOf("KR", "CN", "TW", "TH") } || origLang in listOf("ko", "th", "zh"))) {
                category = "kdrama"
            }
        }

        val genresArr = item.optJSONArray("genres")
        val genres = if (genresArr != null) {
            buildList {
                for (i in 0 until genresArr.length()) {
                    genresArr.optJSONObject(i)?.optString("name", "")?.takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        } else {
            genreIds.mapNotNull { TMDB_GENRE_MAP[it] }
        }

        val releaseDate = item.optString("release_date", "").takeIf { it.isNotBlank() && it != "null" }
            ?: item.optString("first_air_date", "").takeIf { it.isNotBlank() && it != "null" }
            ?: ""
        val year = releaseDate.take(4).ifBlank { "—" }
        val voteAvg = item.optDouble("vote_average", 0.0)
        val score = if (voteAvg > 0.0) String.format(java.util.Locale.US, "%.1f", voteAvg) else "NR"

        val idStr = item.optString("id", "")
        val posterPath = item.optString("poster_path", "").takeIf { it.isNotBlank() && it != "null" }
        val backdropPath = item.optString("backdrop_path", "").takeIf { it.isNotBlank() && it != "null" }

        return MediaItem(
            id = "tmdb-${if (isMovie) "movie" else "tv"}-$idStr",
            source = if (isMovie) "tmdb-movie" else "tmdb-tv",
            sourceId = idStr,
            tmdbId = idStr,
            title = item.optString("title", "").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("name", "Untitled").takeIf { it.isNotBlank() && it != "null" }
                ?: "Untitled",
            originalTitle = item.optString("original_title", "").takeIf { it.isNotBlank() && it != "null" }
                ?: item.optString("original_name", "").takeIf { it.isNotBlank() && it != "null" }
                ?: "",
            originalLanguage = origLang,
            category = category,
            type = if (isMovie) "movie" else "tv",
            poster = posterPath?.let { "$TMDB_IMG_W500$it" } ?: "",
            backdrop = backdropPath?.let { "$TMDB_IMG_ORIG$it" } ?: "",
            description = item.optString("overview", "").takeIf { it != "null" } ?: "",
            score = score,
            genres = genres.take(4).ifEmpty { listOf(if (isMovie) "Feature Film" else "Series") },
            year = year,
            totalEpisodes = item.optInt("number_of_episodes", -1).takeIf { it > 0 },
            totalSeasons = item.optInt("number_of_seasons", -1).takeIf { it > 0 },
        )
    }

    private fun normalizeAniListAnime(item: JSONObject): MediaItem {
        val tObj = item.optJSONObject("title")
        val title = tObj?.optString("english", "")?.takeIf { it.isNotBlank() && it != "null" }
            ?: tObj?.optString("romaji", "")?.takeIf { it.isNotBlank() && it != "null" }
            ?: tObj?.optString("native", "")?.takeIf { it.isNotBlank() && it != "null" }
            ?: "Untitled Anime"
        val orig = tObj?.optString("native", "")?.takeIf { it.isNotBlank() && it != "null" }
            ?: tObj?.optString("romaji", "")?.takeIf { it.isNotBlank() && it != "null" }
            ?: ""
        val avgScore = item.optInt("averageScore", 0)
        val score = if (avgScore > 0) String.format(java.util.Locale.US, "%.1f", avgScore / 10.0) else "NR"
        val cov = item.optJSONObject("coverImage")
        val poster = cov?.optString("extraLarge", "")?.takeIf { it.isNotBlank() && it != "null" }
            ?: cov?.optString("large", "")?.takeIf { it.isNotBlank() && it != "null" } ?: ""
        val backdrop = item.optString("bannerImage", "").takeIf { it.isNotBlank() && it != "null" } ?: poster
        val genresArr = item.optJSONArray("genres") ?: JSONArray()
        val genres = buildList {
            for (i in 0 until minOf(genresArr.length(), 4)) {
                genresArr.optString(i, "").takeIf { it.isNotBlank() }?.let { add(it) }
            }
        }
        val year = item.optInt("seasonYear", -1).takeIf { it > 0 }?.toString()
            ?: item.optJSONObject("startDate")?.optInt("year", -1)?.takeIf { it > 0 }?.toString()
            ?: "—"
        val eps = item.optInt("episodes", -1).takeIf { it > 0 }
            ?: item.optJSONObject("nextAiringEpisode")?.optInt("episode", -1)?.let { if (it > 1) it - 1 else null }
            ?: 12
        val studio = item.optJSONObject("studios")?.optJSONArray("nodes")?.optJSONObject(0)?.optString("name", "") ?: ""
        val trailer = item.optJSONObject("trailer")
        val trailerId = if (trailer?.optString("site") == "youtube") {
            trailer.optString("id", "").takeIf { it.isNotBlank() && it != "null" }
        } else null
        val idStr = item.optString("id", "")
        val malId = item.optInt("idMal", -1).takeIf { it > 0 }?.toString()

        return MediaItem(
            id = "anilist-anime-$idStr",
            source = "anilist-anime",
            sourceId = idStr,
            malId = malId,
            title = title,
            originalTitle = orig,
            originalLanguage = "ja",
            category = "anime",
            type = if (item.optString("format") == "MOVIE") "movie" else "tv",
            poster = poster,
            backdrop = backdrop,
            description = stripHtml(item.optString("description", "")),
            score = score,
            genres = genres,
            year = year,
            totalEpisodes = eps,
            status = item.optString("status", ""),
            studio = studio,
            trailerYoutubeId = trailerId,
        )
    }

    private fun normalizeMangaDexItem(manga: JSONObject, kind: String): MediaItem {
        val attrs = manga.optJSONObject("attributes") ?: JSONObject()
        val titleObj = attrs.optJSONObject("title") ?: JSONObject()
        val altArr = attrs.optJSONArray("altTitles") ?: JSONArray()
        var englishAlt: String? = null
        var koAlt: String? = null
        for (i in 0 until altArr.length()) {
            val a = altArr.optJSONObject(i) ?: continue
            if (englishAlt == null) englishAlt = a.optString("en", "").takeIf { it.isNotBlank() }
            if (koAlt == null) koAlt = a.optString("ko", "").takeIf { it.isNotBlank() }
        }
        val firstTitle = titleObj.keys().asSequence().firstOrNull()?.let { titleObj.optString(it, "") }
        val title = titleObj.optString("en", "").takeIf { it.isNotBlank() }
            ?: englishAlt
            ?: titleObj.optString("ko-ro", "").takeIf { it.isNotBlank() }
            ?: firstTitle?.takeIf { it.isNotBlank() }
            ?: "Untitled Manhwa"

        val descObj = attrs.optJSONObject("description") ?: JSONObject()
        val firstDesc = descObj.keys().asSequence().firstOrNull()?.let { descObj.optString(it, "") } ?: ""
        val description = descObj.optString("en", "").takeIf { it.isNotBlank() } ?: firstDesc

        val mangaId = manga.optString("id", "")
        val rels = manga.optJSONArray("relationships") ?: JSONArray()
        var coverFile = ""
        var authorName = ""
        var artistName = ""
        for (i in 0 until rels.length()) {
            val r = rels.optJSONObject(i) ?: continue
            when (r.optString("type")) {
                "cover_art" -> coverFile = r.optJSONObject("attributes")?.optString("fileName", "") ?: ""
                "author" -> if (authorName.isBlank()) authorName = r.optJSONObject("attributes")?.optString("name", "") ?: ""
                "artist" -> if (artistName.isBlank()) artistName = r.optJSONObject("attributes")?.optString("name", "") ?: ""
            }
        }
        val poster = if (coverFile.isNotBlank()) "https://uploads.mangadex.org/covers/$mangaId/$coverFile.512.jpg" else ""

        val tagsArr = attrs.optJSONArray("tags") ?: JSONArray()
        val genres = buildList {
            for (i in 0 until tagsArr.length()) {
                val t = tagsArr.optJSONObject(i)?.optJSONObject("attributes") ?: continue
                val grp = t.optString("group", "")
                if (grp == "genre" || grp == "theme") {
                    t.optJSONObject("name")?.optString("en", "")?.takeIf { it.isNotBlank() }?.let { add(it) }
                }
                if (size >= 4) break
            }
        }.ifEmpty { listOf(if (kind == "manga") "Manga" else "Manhwa") }

        val lastChap = attrs.optString("lastChapter", "").toDoubleOrNull()?.toInt()?.takeIf { it > 0 }
        val year = attrs.optInt("year", -1).takeIf { it > 0 }?.toString() ?: "—"

        return MediaItem(
            id = "mangadex-$kind-$mangaId",
            source = if (kind == "manga") "mangadex-manga" else "mangadex-manhwa",
            sourceId = mangaId,
            mangadexId = mangaId,
            title = title,
            originalTitle = koAlt ?: titleObj.optString("ko-ro", ""),
            category = kind,
            type = "manga",
            poster = poster,
            backdrop = poster,
            description = description.replace(Regex("""\[([^\]]+)]\([^)]+\)"""), "$1"),
            score = "NR",
            genres = genres,
            year = year,
            totalChapters = lastChap,
            status = attrs.optString("status", ""),
            author = authorName,
            artist = artistName,
        )
    }

    private fun stripHtml(raw: String?): String {
        if (raw.isNullOrBlank() || raw == "null") return ""
        return raw
            .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), "")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&amp;", "&")
            .trim()
    }

    private fun titleKey(value: String): String = value.lowercase().replace(Regex("[^a-z0-9]"), "")

    private fun sameTitle(a: String, b: String): Boolean {
        val na = titleKey(a)
        val nb = titleKey(b)
        if (na.isBlank() || nb.isBlank()) return false
        if (na == nb) return true
        val (short, long) = if (na.length <= nb.length) na to nb else nb to na
        return short.length >= 8 && long.contains(short)
    }

    private fun fetchJson(url: String, timeoutMs: Int = 10000): JSONObject? {
        val isTmdb = url.startsWith(TMDB_BASE)
        val primaryUrl = if (isTmdb) url.replace(TMDB_BASE, activeTmdbBase) else url
        val primary = fetchJsonOnce(primaryUrl, timeoutMs)
        if (primary != null) return primary
        if (isTmdb) {
            val altBase = if (activeTmdbBase == TMDB_BASE) TMDB_ALT_BASE else TMDB_BASE
            val fallback = fetchJsonOnce(url.replace(TMDB_BASE, altBase), timeoutMs)
            if (fallback != null) {
                activeTmdbBase = altBase
                return fallback
            }
        }
        return null
    }

    private fun fetchJsonOnce(url: String, timeoutMs: Int): JSONObject? {
        return try {
            val client = if (timeoutMs == 10000) apiClient else apiClient.newBuilder().readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS).build()
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "EclipseStreamMobile/1.0")
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val body = res.body?.string() ?: return null
                JSONObject(body)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun postJson(url: String, payload: JSONObject, timeoutMs: Int = 10000): JSONObject? {
        return try {
            val client = if (timeoutMs == 10000) apiClient else apiClient.newBuilder().readTimeout(timeoutMs.toLong(), TimeUnit.MILLISECONDS).build()
            val req = Request.Builder()
                .url(url)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("User-Agent", "EclipseStreamMobile/1.0")
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                val body = res.body?.string() ?: return null
                JSONObject(body)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchHtml(url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", PROBE_UA)
                .header("Accept", "text/html,application/json")
                .build()
            apiClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                res.body?.string()
            }
        } catch (_: Exception) {
            null
        }
    }
}
