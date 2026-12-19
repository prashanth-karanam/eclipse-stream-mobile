package com.eclipsestream.mobile.data

import com.eclipsestream.mobile.model.ReviewItem
import com.eclipsestream.mobile.model.UpdateInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Talks to the optional central server (eclipse-stream-central) and to GitHub releases.
 * Both are optional: the app works without them.
 */
class CentralClient(private val http: OkHttpClient) {
    companion object {
        const val GITHUB_REPO = "prashanth-karanam/eclipse-stream"
        private const val GITHUB_LATEST = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
        // Single file you can edit on GitHub to publish an update for every user.
        const val UPDATE_CONFIG_URL =
            "https://raw.githubusercontent.com/prashanth-karanam/eclipse-stream-mobile/main/update.json"

        fun normalize(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isBlank()) return ""
            return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "https://$trimmed"
        }
    }

    private val client = http.newBuilder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(9, TimeUnit.SECONDS)
        .build()

    // ---------- Reviews ----------

    suspend fun fetchReviews(baseUrl: String, mediaId: String): List<ReviewItem> =
        withContext(Dispatchers.IO) {
            val base = normalize(baseUrl)
            if (base.isBlank() || mediaId.isBlank()) return@withContext emptyList()
            val url = "$base/api/reviews/${URLEncoder.encode(mediaId, "UTF-8")}"
            val json = getJson(url) ?: return@withContext emptyList()
            parseReviews(json, "")
        }

    suspend fun submitReview(
        baseUrl: String,
        mediaId: String,
        mediaTitle: String,
        mediaCategory: String,
        authorId: String,
        authorName: String,
        rating: Int,
        title: String,
        body: String,
    ): Result<List<ReviewItem>> = withContext(Dispatchers.IO) {
        val base = normalize(baseUrl)
        if (base.isBlank()) return@withContext Result.failure(IllegalStateException("Set the central server URL first"))
        if (body.isBlank()) return@withContext Result.failure(IllegalArgumentException("Write a short review first"))
        val payload = JSONObject().apply {
            put("authorId", authorId)
            put("authorName", authorName)
            put("rating", rating.coerceIn(1, 10))
            put("title", title)
            put("body", body)
            put("mediaTitle", mediaTitle)
            put("mediaCategory", mediaCategory)
        }
        try {
            val req = Request.Builder()
                .url("$base/api/reviews/${URLEncoder.encode(mediaId, "UTF-8")}")
                .put(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("Accept", "application/json")
                .build()
            client.newCall(req).execute().use { res ->
                val text = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    val msg = runCatching { JSONObject(text).optString("error") }.getOrDefault("")
                    return@withContext Result.failure(IllegalStateException(msg.ifBlank { "Server error ${res.code}" }))
                }
                val json = runCatching { JSONObject(text) }.getOrNull()
                Result.success(parseReviews(json ?: JSONObject(), authorId))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseReviews(json: JSONObject, myId: String): List<ReviewItem> {
        val arr = json.optJSONArray("reviews") ?: return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val authorId = o.optString("authorId", "")
                add(
                    ReviewItem(
                        id = o.optString("id", ""),
                        sourceLabel = "Community",
                        author = o.optString("authorName", "Guest").ifBlank { "Guest" },
                        rating = o.optInt("rating", 0),
                        title = o.optString("title", ""),
                        body = o.optString("body", ""),
                        updatedAt = o.optString("updatedAt", ""),
                        mine = myId.isNotBlank() && authorId == myId,
                    ),
                )
            }
        }
    }

    // ---------- Updates ----------

    /** Asks the central server. Returns info only when the server says an update exists. */
    suspend fun checkCentralUpdate(baseUrl: String, currentVersion: String, currentCode: Int): UpdateInfo? =
        withContext(Dispatchers.IO) {
            val base = normalize(baseUrl)
            if (base.isBlank()) return@withContext null
            val url = "$base/api/mobile/update?currentVersion=${URLEncoder.encode(currentVersion, "UTF-8")}&currentCode=$currentCode"
            val json = getJson(url) ?: return@withContext null
            if (!json.optBoolean("hasUpdate", false)) return@withContext null
            val downloadUrl = json.optString("downloadUrl", "")
            if (downloadUrl.isBlank()) return@withContext null
            UpdateInfo(
                versionName = json.optString("latestVersionName", ""),
                versionCode = json.optInt("latestVersionCode", 0),
                downloadUrl = downloadUrl,
                releaseNotes = json.optString("releaseNotes", ""),
                source = "Central server",
            )
        }

    /** Reads update.json from GitHub. Returns info only when its versionCode is newer. */
    suspend fun checkConfigUpdate(url: String, currentCode: Int): UpdateInfo? = withContext(Dispatchers.IO) {
        val json = getJson(url) ?: return@withContext null
        val code = json.optInt("versionCode", 0)
        if (code <= currentCode) return@withContext null
        val apk = json.optString("apkUrl", "")
        if (apk.isBlank()) return@withContext null
        UpdateInfo(
            versionName = json.optString("versionName", ""),
            versionCode = code,
            downloadUrl = apk,
            releaseNotes = json.optString("message", ""),
            source = "GitHub",
        )
    }

    /** Reads the latest GitHub release. Returns info only when the tag is newer than this build. */
    suspend fun checkGithubUpdate(currentVersion: String): UpdateInfo? = withContext(Dispatchers.IO) {
        val json = getJson(GITHUB_LATEST) ?: return@withContext null
        val tag = json.optString("tag_name", "").replaceFirst(Regex("^v", RegexOption.IGNORE_CASE), "")
        if (tag.isBlank()) return@withContext null
        if (EclipseLogic.compareVersions(tag, currentVersion) <= 0) return@withContext null
        val assets = json.optJSONArray("assets")
        var apkUrl = ""
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val a = assets.optJSONObject(i) ?: continue
                if (a.optString("name", "").endsWith(".apk", ignoreCase = true)) {
                    apkUrl = a.optString("browser_download_url", "")
                    if (apkUrl.isNotBlank()) break
                }
            }
        }
        val url = apkUrl.ifBlank { json.optString("html_url", "") }
        if (url.isBlank()) return@withContext null
        UpdateInfo(
            versionName = tag,
            versionCode = 0,
            downloadUrl = url,
            releaseNotes = json.optString("body", "").take(1200),
            source = "GitHub release",
        )
    }

    private fun getJson(url: String): JSONObject? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "EclipseStreamMobile")
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return null
                JSONObject(res.body?.string() ?: return null)
            }
        } catch (_: Exception) {
            null
        }
    }
}
