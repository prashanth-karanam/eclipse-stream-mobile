package com.eclipsestream.mobile.data

import android.content.Context
import com.eclipsestream.mobile.model.MediaItem
import com.eclipsestream.mobile.model.UserStats
import com.eclipsestream.mobile.model.WatchStatus
import com.eclipsestream.mobile.model.WatchlistItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure domain logic matching Eclipse Stream web storage.ts and sync.ts.
 * Kept Context-free so unit tests run directly on the JVM.
 */
object EclipseLogic {
    private val SYNC_CODE_REGEX = Regex("^[a-z0-9-]{4,32}$")
    private const val SYNC_ALPHABET = "abcdefghjkmnpqrstuvwxyz23456789"

    fun isValidSyncCode(code: String): Boolean = SYNC_CODE_REGEX.matches(code.trim().lowercase())

    /** Compares dotted versions such as "1.2.0" and "v1.10". Returns 1, 0 or -1. */
    fun compareVersions(a: String, b: String): Int {
        fun parts(value: String): List<Int> = value
            .trim()
            .replaceFirst(Regex("^v", RegexOption.IGNORE_CASE), "")
            .split(Regex("[.-+]"))
            .map { it.toIntOrNull() ?: 0 }
        val pa = parts(a)
        val pb = parts(b)
        for (i in 0 until maxOf(pa.size, pb.size, 3)) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return if (va > vb) 1 else -1
        }
        return 0
    }

    fun makeSyncCode(): String = buildString(8) {
        repeat(8) {
            append(SYNC_ALPHABET[(Math.random() * SYNC_ALPHABET.length).toInt().coerceIn(0, SYNC_ALPHABET.length - 1)])
        }
    }

    fun getKnownTotal(media: MediaItem?): Int {
        if (media == null) return 0
        val seasonSum = media.seasons.sumOf { max(0, it.episodeCount) }
        return maxOf(
            0,
            media.totalEpisodes ?: 0,
            media.totalChapters ?: 0,
            seasonSum,
            media.chapters.size,
        )
    }

    fun normaliseWatchItem(item: WatchlistItem): WatchlistItem {
        val known = getKnownTotal(item.media)
        if (known > 0) {
            val progress = min(item.progress, known)
            val completed = progress >= known
            val nextStatus = when {
                completed -> WatchStatus.COMPLETED
                item.status == WatchStatus.COMPLETED -> WatchStatus.WATCHING
                else -> item.status
            }
            if (item.total == known && item.progress == progress && item.status == nextStatus) {
                return item
            }
            return item.copy(total = known, progress = progress, status = nextStatus)
        }
        if (item.media.type == "movie" || item.total > 1 || item.progress > 1) return item
        return item.copy(
            total = max(item.progress, 1),
            status = if (item.status == WatchStatus.COMPLETED) WatchStatus.WATCHING else item.status,
            completedAt = null,
        )
    }

    fun parseEpochMillis(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L
        return try {
            Instant.parse(iso).toEpochMilli()
        } catch (_: Exception) {
            0L
        }
    }

    fun mergeWatchlists(local: List<WatchlistItem>, remote: List<WatchlistItem>): List<WatchlistItem> {
        val map = LinkedHashMap<String, WatchlistItem>()
        for (item in local + remote) {
            if (item.mediaId.isBlank()) continue
            val prev = map[item.mediaId]
            if (prev == null) {
                map[item.mediaId] = item
                continue
            }
            val prevTime = parseEpochMillis(prev.lastWatched)
            val nextTime = parseEpochMillis(item.lastWatched)
            if (nextTime >= prevTime) {
                map[item.mediaId] = item
            }
        }
        return map.values.sortedByDescending { parseEpochMillis(it.lastWatched) }
    }

    fun calculateUserStats(watchlist: List<WatchlistItem>, streakDays: Int): UserStats {
        var episodesWatched = 0
        var chaptersRead = 0
        var completedCount = 0
        var inProgressCount = 0
        val breakdown = linkedMapOf(
            "movies" to 0,
            "series" to 0,
            "anime" to 0,
            "manga" to 0,
            "manhwa" to 0,
            "kdrama" to 0,
        )

        for (item in watchlist) {
            val cat = item.media.category.ifBlank { "movies" }
            breakdown[cat] = (breakdown[cat] ?: 0) + 1

            when (item.status) {
                WatchStatus.COMPLETED -> completedCount++
                WatchStatus.WATCHING -> inProgressCount++
                else -> Unit
            }

            if (cat == "manhwa" || cat == "manga") {
                chaptersRead += item.progress
            } else if (cat == "movies") {
                if (item.progress > 0 || item.status == WatchStatus.COMPLETED) episodesWatched += 1
            } else {
                episodesWatched += item.progress
            }
        }

        val movieCount = watchlist.count {
            it.media.category == "movies" && (it.progress > 0 || it.status == WatchStatus.COMPLETED)
        }
        val standardEpisodes = max(0, episodesWatched - movieCount)
        val totalHoursWatched = (standardEpisodes * 0.42 + movieCount * 1.9 + chaptersRead * 0.1).roundToInt()
        val totalDaysWatched = ((totalHoursWatched / 24.0) * 10.0).roundToInt() / 10.0

        return UserStats(
            totalHoursWatched = totalHoursWatched,
            totalDaysWatched = totalDaysWatched,
            completedCount = completedCount,
            inProgressCount = inProgressCount,
            episodesWatched = episodesWatched,
            chaptersRead = chaptersRead,
            streakDays = streakDays,
            categoryBreakdown = breakdown,
        )
    }
}

data class PersistedAppState(
    val watchlist: List<WatchlistItem> = emptyList(),
    val darkTheme: Boolean = true,
    val syncCode: String = "",
    val memberId: String = "",
    val memberName: String = "Guest",
    val serverUrl: String = "",
    val centralUrl: String = "",
    val streakCount: Int = 1,
    val streakLastDate: String = "",
)

class LibraryStore(private val context: Context) {
    private val stateFile = File(context.filesDir, "eclipse_state_v1.json")
    private val offlineRoot = File(context.filesDir, "offline_chapters")

    @Synchronized
    fun loadState(): PersistedAppState {
        val today = LocalDate.now(ZoneOffset.UTC).toString()
        val yesterday = LocalDate.now(ZoneOffset.UTC).minusDays(1).toString()

        val initial = if (stateFile.exists()) {
            try {
                val obj = JSONObject(stateFile.readText(Charsets.UTF_8))
                val arr = obj.optJSONArray("watchlist") ?: JSONArray()
                val list = buildList {
                    for (i in 0 until arr.length()) {
                        arr.optJSONObject(i)?.let { itemJson ->
                            WatchlistItem.fromJson(itemJson)?.let {
                                add(EclipseLogic.normaliseWatchItem(it))
                            }
                        }
                    }
                }
                PersistedAppState(
                    watchlist = list,
                    darkTheme = obj.optBoolean("darkTheme", true),
                    syncCode = obj.optString("syncCode", "").takeIf { EclipseLogic.isValidSyncCode(it) } ?: "",
                    memberId = obj.optString("memberId", "").ifBlank { randomMemberId() },
                    memberName = obj.optString("memberName", "Guest").ifBlank { "Guest" }.take(24),
                    serverUrl = obj.optString("serverUrl", ""),
                    centralUrl = obj.optString("centralUrl", ""),
                    streakCount = obj.optInt("streakCount", 1).coerceAtLeast(1),
                    streakLastDate = obj.optString("streakLastDate", ""),
                )
            } catch (_: Exception) {
                PersistedAppState(memberId = randomMemberId())
            }
        } else {
            PersistedAppState(memberId = randomMemberId())
        }

        val updatedStreak = when (initial.streakLastDate) {
            today -> initial.streakCount
            yesterday -> initial.streakCount + 1
            else -> 1
        }
        val finalState = initial.copy(
            streakCount = updatedStreak,
            streakLastDate = today,
        )
        if (initial.streakLastDate != today || initial.memberId.isBlank() || !stateFile.exists()) {
            saveState(finalState)
        }
        return finalState
    }

    @Synchronized
    fun saveState(state: PersistedAppState) {
        try {
            val payload = JSONObject().apply {
                put("watchlist", JSONArray(state.watchlist.take(500).map { it.toJson(encodeMangaProxyForWeb = false) }))
                put("darkTheme", state.darkTheme)
                put("syncCode", state.syncCode)
                put("memberId", state.memberId.ifBlank { randomMemberId() })
                put("memberName", state.memberName.take(24).ifBlank { "Guest" })
                put("serverUrl", state.serverUrl)
                put("centralUrl", state.centralUrl)
                put("streakCount", state.streakCount)
                put("streakLastDate", state.streakLastDate)
                put("updatedAt", Instant.now().toString())
            }
            val tmp = File(context.filesDir, "eclipse_state_v1.tmp")
            tmp.writeText(payload.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(stateFile)) {
                stateFile.writeText(payload.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        } catch (_: Exception) {
        }
    }

    fun chapterDir(chapterId: String): File {
        val safe = chapterId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(offlineRoot, safe)
    }

    fun isChapterDownloaded(chapterId: String): Boolean {
        val dir = chapterDir(chapterId)
        val manifest = File(dir, "manifest.json")
        return manifest.exists()
    }

    fun getDownloadedChapterPages(chapterId: String): List<String>? {
        val dir = chapterDir(chapterId)
        val manifest = File(dir, "manifest.json")
        if (!manifest.exists()) return null
        return try {
            val arr = JSONArray(manifest.readText(Charsets.UTF_8))
            val files = buildList {
                for (i in 0 until arr.length()) {
                    val file = File(dir, arr.optString(i, ""))
                    if (file.exists() && file.length() > 0) {
                        add(file.toURI().toString())
                    }
                }
            }
            files.takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    fun getDownloadedChapterIds(): Set<String> {
        if (!offlineRoot.exists()) return emptySet()
        return offlineRoot.listFiles()
            ?.filter { it.isDirectory && File(it, "manifest.json").exists() }
            ?.mapNotNull { dir ->
                val meta = File(dir, "meta.json")
                if (meta.exists()) {
                    try {
                        JSONObject(meta.readText(Charsets.UTF_8)).optString("chapterId", "")
                            .takeIf { it.isNotBlank() }
                    } catch (_: Exception) {
                        null
                    }
                } else {
                    null
                }
            }
            ?.toSet()
            ?: emptySet()
    }

    fun saveOfflineChapter(
        chapterId: String,
        mediaTitle: String,
        chapterNumber: String,
        imageBytesList: List<Pair<String, ByteArray>>,
    ): Boolean {
        if (imageBytesList.isEmpty()) return false
        return try {
            val dir = chapterDir(chapterId)
            if (dir.exists()) dir.deleteRecursively()
            dir.mkdirs()

            val names = JSONArray()
            imageBytesList.forEachIndexed { idx, (ext, bytes) ->
                val fileName = "%03d.%s".format(idx + 1, ext)
                File(dir, fileName).writeBytes(bytes)
                names.put(fileName)
            }
            File(dir, "meta.json").writeText(
                JSONObject().apply {
                    put("chapterId", chapterId)
                    put("title", mediaTitle)
                    put("chapter", chapterNumber)
                    put("savedAt", Instant.now().toString())
                }.toString(),
                Charsets.UTF_8,
            )
            File(dir, "manifest.json").writeText(names.toString(), Charsets.UTF_8)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun deleteOfflineChapter(chapterId: String) {
        try {
            chapterDir(chapterId).deleteRecursively()
        } catch (_: Exception) {
        }
    }

    private fun randomMemberId(): String {
        val chars = "abcdefghijklmnopqrstuvwxyz0123456789"
        return buildString(8) {
            repeat(8) { append(chars[(Math.random() * chars.length).toInt()]) }
        }
    }
}
