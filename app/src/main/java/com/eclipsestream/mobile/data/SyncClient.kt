package com.eclipsestream.mobile.data

import com.eclipsestream.mobile.model.LeaderboardEntry
import com.eclipsestream.mobile.model.UserStats
import com.eclipsestream.mobile.model.WatchlistItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class ServerHealthInfo(
    val ok: Boolean,
    val port: Int = 3000,
    val lanUrls: List<String> = emptyList(),
)

class SyncClient(private val http: OkHttpClient) {
    private val lanClient = http.newBuilder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    fun normalizeServerUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        if (trimmed.isBlank()) return ""
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "http://$trimmed"
        }
    }

    suspend fun checkHealth(serverUrl: String): ServerHealthInfo? = withContext(Dispatchers.IO) {
        val base = normalizeServerUrl(serverUrl)
        if (base.isBlank()) return@withContext null
        try {
            val req = Request.Builder().url("$base/api/health").get().build()
            lanClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@withContext null
                val body = res.body?.string() ?: return@withContext null
                val json = JSONObject(body)
                if (!json.optBoolean("ok", false) || json.optString("app") != "eclipse-stream") {
                    return@withContext null
                }
                val port = json.optInt("port", 3000)
                val lanUrls = fetchNetworkUrls(base)
                ServerHealthInfo(ok = true, port = port, lanUrls = lanUrls)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun fetchNetworkUrls(base: String): List<String> {
        return try {
            val req = Request.Builder().url("$base/api/network-info").get().build()
            lanClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return emptyList()
                val json = JSONObject(res.body?.string() ?: return emptyList())
                val arr = json.optJSONArray("lanUrls") ?: return emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val u = arr.optString(i, "")
                        if (u.isNotBlank()) add(u)
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun pullSync(serverUrl: String, code: String): List<WatchlistItem> = withContext(Dispatchers.IO) {
        val base = normalizeServerUrl(serverUrl)
        require(base.isNotBlank()) { "Missing server URL" }
        val encoded = URLEncoder.encode(code.trim().lowercase(), "UTF-8")
        val req = Request.Builder().url("$base/api/sync/$encoded").get().build()
        lanClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) error("Sync server returned ${res.code}")
            val json = JSONObject(res.body?.string() ?: "{}")
            parseWatchlistArray(json.optJSONArray("items"))
        }
    }

    suspend fun pushSync(
        serverUrl: String,
        code: String,
        items: List<WatchlistItem>,
        memberId: String,
        memberName: String,
        stats: UserStats,
    ): Pair<List<WatchlistItem>, List<LeaderboardEntry>> = withContext(Dispatchers.IO) {
        val base = normalizeServerUrl(serverUrl)
        require(base.isNotBlank()) { "Missing server URL" }
        val encoded = URLEncoder.encode(code.trim().lowercase(), "UTF-8")
        val payload = JSONObject().apply {
            put("items", JSONArray(items.map { it.toJson(encodeMangaProxyForWeb = true) }))
            put(
                "member",
                JSONObject().apply {
                    put("id", memberId)
                    put("name", memberName)
                    put("hours", stats.totalHoursWatched)
                    put("episodes", stats.episodesWatched)
                    put("chapters", stats.chaptersRead)
                    put("completed", stats.completedCount)
                },
            )
        }
        val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val req = Request.Builder().url("$base/api/sync/$encoded").post(body).build()
        lanClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) error("Sync server returned ${res.code}")
            val json = JSONObject(res.body?.string() ?: "{}")
            val merged = parseWatchlistArray(json.optJSONArray("items"))
            val entries = parseLeaderboardArray(json.optJSONArray("entries"))
            merged to entries
        }
    }

    suspend fun fetchLeaderboard(serverUrl: String, code: String): List<LeaderboardEntry> = withContext(Dispatchers.IO) {
        val base = normalizeServerUrl(serverUrl)
        if (base.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(code.trim().lowercase(), "UTF-8")
        val req = Request.Builder().url("$base/api/sync/$encoded/leaderboard").get().build()
        lanClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) error("Leaderboard returned ${res.code}")
            val json = JSONObject(res.body?.string() ?: "{}")
            parseLeaderboardArray(json.optJSONArray("entries"))
        }
    }

    private fun parseWatchlistArray(arr: JSONArray?): List<WatchlistItem> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { itemJson ->
                    WatchlistItem.fromJson(itemJson)?.let {
                        add(EclipseLogic.normaliseWatchItem(it))
                    }
                }
            }
        }
    }

    private fun parseLeaderboardArray(arr: JSONArray?): List<LeaderboardEntry> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { add(LeaderboardEntry.fromJson(it)) }
            }
        }
    }
}
