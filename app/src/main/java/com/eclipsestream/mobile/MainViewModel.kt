package com.eclipsestream.mobile

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eclipsestream.mobile.data.CentralClient
import com.eclipsestream.mobile.data.EclipseLogic
import com.eclipsestream.mobile.data.PersistedAppState
import com.eclipsestream.mobile.data.ServerHealthInfo
import com.eclipsestream.mobile.model.LeaderboardEntry
import com.eclipsestream.mobile.model.MediaCategory
import com.eclipsestream.mobile.model.MediaItem
import com.eclipsestream.mobile.model.UpdateInfo
import com.eclipsestream.mobile.model.UserStats
import com.eclipsestream.mobile.model.WatchStatus
import com.eclipsestream.mobile.model.WatchlistItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant

enum class MainTab(val label: String) {
    DISCOVER("Discover"),
    SEARCH("Search"),
    LIBRARY("Library"),
    SYNC("Sync"),
}

enum class SortOption(val label: String) {
    DEFAULT("Trending"),
    SCORE("Highest Rated"),
    YEAR("Release Year"),
}

data class PlayerLaunch(
    val media: MediaItem,
    val season: Int = 1,
    val episode: Int = 1,
    val chapterId: String? = null,
)

data class AppUiState(
    val currentTab: MainTab = MainTab.DISCOVER,
    val darkTheme: Boolean = true,
    val activeCategory: MediaCategory = MediaCategory.ALL,
    val selectedLanguage: String = "all",
    val catalogItems: List<MediaItem> = emptyList(),
    val page: Int = 1,
    val loadingCatalog: Boolean = true,
    val loadingMore: Boolean = false,
    val catalogError: String? = null,
    val filterLibraryOnly: Boolean = false,
    val sortOption: SortOption = SortOption.DEFAULT,

    val searchQuery: String = "",
    val searchCategory: MediaCategory = MediaCategory.ALL,
    val searchResults: List<MediaItem> = emptyList(),
    val searching: Boolean = false,

    val watchlist: List<WatchlistItem> = emptyList(),
    val streakDays: Int = 1,
    val downloadedChapters: Set<String> = emptySet(),
    val downloadingChapterId: String? = null,

    val syncCode: String = "",
    val memberId: String = "",
    val memberName: String = "Guest",
    val serverUrl: String = "",
    val centralUrl: String = "",
    val updateInfo: UpdateInfo? = null,
    val updateDialogOpen: Boolean = false,
    val checkingUpdate: Boolean = false,
    val syncBusy: Boolean = false,
    val syncMessage: String = "",
    val serverHealth: ServerHealthInfo? = null,
    val checkingServer: Boolean = false,
    val leaderboard: List<LeaderboardEntry> = emptyList(),

    val selectedDetailMedia: MediaItem? = null,
    val activePlayer: PlayerLaunch? = null,
    val toastMessage: String? = null,
) {
    val stats: UserStats
        get() = EclipseLogic.calculateUserStats(watchlist, streakDays)
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as EclipseApp
    private val store = app.libraryStore
    private val repo = app.repository
    private val syncClient = app.syncClient

    private val _ui = MutableStateFlow(AppUiState())
    val ui: StateFlow<AppUiState> = _ui.asStateFlow()

    private var catalogJob: Job? = null
    private var searchJob: Job? = null
    private var autoSyncJob: Job? = null
    private var toastJob: Job? = null
    private var streakLastDate: String = ""

    init {
        val loaded = store.loadState()
        streakLastDate = loaded.streakLastDate
        val offlineIds = store.getDownloadedChapterIds()
        _ui.update {
            it.copy(
                darkTheme = loaded.darkTheme,
                watchlist = loaded.watchlist,
                streakDays = loaded.streakCount,
                syncCode = loaded.syncCode,
                memberId = loaded.memberId,
                memberName = loaded.memberName,
                serverUrl = loaded.serverUrl,
                centralUrl = loaded.centralUrl,
                downloadedChapters = offlineIds,
            )
        }
        loadCatalog(reset = true)
        if (loaded.serverUrl.isNotBlank() && loaded.syncCode.isNotBlank()) {
            testAndPullSync(silent = true)
        }
        checkForUpdate(manual = false)
    }

    private fun persistNow(state: AppUiState = _ui.value) {
        store.saveState(
            PersistedAppState(
                watchlist = state.watchlist,
                darkTheme = state.darkTheme,
                syncCode = state.syncCode,
                memberId = state.memberId,
                memberName = state.memberName,
                serverUrl = state.serverUrl,
                centralUrl = state.centralUrl,
                streakCount = state.streakDays,
                streakLastDate = streakLastDate,
            ),
        )
    }

    fun showToast(msg: String) {
        toastJob?.cancel()
        _ui.update { it.copy(toastMessage = msg) }
        toastJob = viewModelScope.launch {
            delay(2800)
            _ui.update { it.copy(toastMessage = null) }
        }
    }

    fun selectTab(tab: MainTab) {
        _ui.update { it.copy(currentTab = tab) }
    }

    fun toggleTheme() {
        _ui.update { state ->
            val next = state.copy(darkTheme = !state.darkTheme)
            persistNow(next)
            next
        }
    }

    fun selectCategory(category: MediaCategory) {
        if (_ui.value.activeCategory == category && _ui.value.catalogItems.isNotEmpty()) {
            _ui.update { it.copy(currentTab = MainTab.DISCOVER) }
            return
        }
        _ui.update {
            it.copy(
                activeCategory = category,
                currentTab = MainTab.DISCOVER,
                page = 1,
                catalogError = null,
            )
        }
        loadCatalog(reset = true)
    }

    fun selectLanguage(code: String) {
        _ui.update { it.copy(selectedLanguage = code, page = 1) }
        loadCatalog(reset = true)
    }

    fun setFilterLibraryOnly(libraryOnly: Boolean) {
        _ui.update { it.copy(filterLibraryOnly = libraryOnly) }
    }

    fun setSortOption(option: SortOption) {
        _ui.update { it.copy(sortOption = option) }
    }

    fun loadCatalog(reset: Boolean) {
        catalogJob?.cancel()
        val state = _ui.value
        val targetPage = if (reset) 1 else state.page + 1

        if (reset) {
            _ui.update { it.copy(loadingCatalog = true, catalogError = null, page = 1) }
        } else {
            _ui.update { it.copy(loadingMore = true) }
        }

        catalogJob = viewModelScope.launch {
            val attempts = if (reset) 3 else 1
            var items = emptyList<MediaItem>()
            var lastError: String? = null
            for (attempt in 1..attempts) {
                try {
                    items = repo.fetchCatalog(state.activeCategory, targetPage, state.selectedLanguage)
                } catch (e: Exception) {
                    lastError = e.message
                    items = emptyList()
                }
                if (items.isNotEmpty()) break
                if (attempt < attempts) delay(900L * attempt)
            }
            if (items.isEmpty() && lastError == null) {
                lastError = "Media sources did not answer yet."
            }

            _ui.update { cur ->
                val merged = if (reset) {
                    items
                } else {
                    val seen = cur.catalogItems.mapTo(HashSet()) { it.id }
                    cur.catalogItems + items.filter { seen.add(it.id) }
                }
                cur.copy(
                    catalogItems = merged,
                    page = targetPage,
                    loadingCatalog = false,
                    loadingMore = false,
                    catalogError = if (reset && merged.isEmpty()) {
                        "Could not load titles: ${lastError ?: "network unreachable"}. Tap Retry."
                    } else {
                        null
                    },
                )
            }
        }
    }

    // Search
    fun updateSearchQuery(query: String) {
        _ui.update { it.copy(searchQuery = query) }
        triggerSearch()
    }

    fun updateSearchCategory(cat: MediaCategory) {
        _ui.update { it.copy(searchCategory = cat) }
        triggerSearch()
    }

    private fun triggerSearch() {
        searchJob?.cancel()
        val q = _ui.value.searchQuery.trim()
        val cat = _ui.value.searchCategory
        if (q.isBlank()) {
            _ui.update { it.copy(searchResults = emptyList(), searching = false) }
            return
        }
        _ui.update { it.copy(searching = true) }
        searchJob = viewModelScope.launch {
            delay(260)
            try {
                val items = repo.searchMedia(q, cat)
                _ui.update { it.copy(searchResults = items, searching = false) }
            } catch (_: Exception) {
                _ui.update { it.copy(searchResults = emptyList(), searching = false) }
            }
        }
    }

    // Details & Player
    fun openDetails(media: MediaItem) {
        _ui.update { it.copy(selectedDetailMedia = media) }
    }

    fun closeDetails() {
        _ui.update { it.copy(selectedDetailMedia = null) }
    }

    fun playMedia(media: MediaItem, season: Int = 1, episode: Int = 1, chapterId: String? = null) {
        _ui.update {
            it.copy(
                selectedDetailMedia = null,
                activePlayer = PlayerLaunch(media, season, episode, chapterId),
            )
        }
    }

    fun closePlayer() {
        _ui.update { it.copy(activePlayer = null) }
    }

    // Watchlist & Progress
    fun toggleWatchlist(media: MediaItem, forceStatus: WatchStatus? = null) {
        var toastText = ""
        _ui.update { cur ->
            val existing = cur.watchlist.firstOrNull { it.mediaId == media.id }
            val updated = if (existing != null && forceStatus == null) {
                toastText = "Removed: ${media.title}"
                cur.watchlist.filterNot { it.mediaId == media.id }
            } else {
                val total = EclipseLogic.getKnownTotal(media)
                val entry = WatchlistItem(
                    mediaId = media.id,
                    media = media,
                    status = forceStatus ?: WatchStatus.WATCHING,
                    progress = existing?.progress ?: 0,
                    season = existing?.season ?: 1,
                    total = total.takeIf { it > 0 } ?: maxOf(existing?.progress ?: 0, 1),
                    score = existing?.score,
                    notes = existing?.notes ?: "",
                    lastWatched = Instant.now().toString(),
                    completedAt = existing?.completedAt,
                )
                toastText = "Added to Library: ${media.title}"
                listOf(entry) + cur.watchlist.filterNot { it.mediaId == media.id }
            }
            val next = cur.copy(watchlist = updated)
            persistNow(next)
            next
        }
        if (toastText.isNotBlank()) showToast(toastText)
        scheduleAutoSync()
    }

    fun saveWatchlistItem(item: WatchlistItem) {
        val normalised = EclipseLogic.normaliseWatchItem(item)
        _ui.update { cur ->
            val updated = listOf(normalised) + cur.watchlist.filterNot { it.mediaId == normalised.mediaId }
            val next = cur.copy(watchlist = updated)
            persistNow(next)
            next
        }
        showToast("Saved: ${normalised.media.title}")
        scheduleAutoSync()
    }

    fun removeFromWatchlist(mediaId: String) {
        var removedTitle = ""
        _ui.update { cur ->
            removedTitle = cur.watchlist.firstOrNull { it.mediaId == mediaId }?.media?.title ?: ""
            val updated = cur.watchlist.filterNot { it.mediaId == mediaId }
            val next = cur.copy(watchlist = updated)
            persistNow(next)
            next
        }
        if (removedTitle.isNotBlank()) showToast("Removed: $removedTitle")
        scheduleAutoSync()
    }

    fun updateProgress(
        mediaId: String,
        delta: Int = 0,
        absoluteProgress: Int? = null,
        season: Int? = null,
        fallbackMedia: MediaItem? = null,
    ) {
        _ui.update { cur ->
            val existing = cur.watchlist.firstOrNull { it.mediaId == mediaId }
            val media = existing?.media ?: fallbackMedia ?: cur.catalogItems.firstOrNull { it.id == mediaId }
                ?: return@update cur
            val knownTotal = EclipseLogic.getKnownTotal(media)
            var nextProgress = if (absoluteProgress != null) {
                maxOf(0, absoluteProgress)
            } else {
                maxOf(0, (existing?.progress ?: 0) + delta)
            }
            if (knownTotal > 0) nextProgress = minOf(knownTotal, nextProgress)

            val isCompleted = knownTotal > 0 && nextProgress >= knownTotal
            val nextStatus = when {
                isCompleted -> WatchStatus.COMPLETED
                nextProgress > 0 -> WatchStatus.WATCHING
                else -> existing?.status ?: WatchStatus.WATCHING
            }

            val updatedItem = WatchlistItem(
                mediaId = mediaId,
                media = media,
                status = nextStatus,
                progress = nextProgress,
                season = season ?: existing?.season ?: 1,
                total = if (knownTotal > 0) knownTotal else maxOf(nextProgress, 1),
                score = existing?.score,
                notes = existing?.notes ?: "",
                lastWatched = Instant.now().toString(),
                completedAt = if (isCompleted) Instant.now().toString() else existing?.completedAt,
            )
            val updated = listOf(updatedItem) + cur.watchlist.filterNot { it.mediaId == mediaId }
            val next = cur.copy(watchlist = updated)
            persistNow(next)
            next
        }
        scheduleAutoSync()
    }

    // Offline Manga Chapters
    fun downloadChapterOffline(chapterId: String, mediaTitle: String, chapterNumber: String) {
        if (_ui.value.downloadingChapterId != null) return
        _ui.update { it.copy(downloadingChapterId = chapterId) }
        viewModelScope.launch {
            try {
                val pages = repo.fetchChapterPages(chapterId)
                val images = repo.downloadChapterImageBytes(pages)
                val saved = store.saveOfflineChapter(chapterId, mediaTitle, chapterNumber, images)
                if (saved) {
                    _ui.update { it.copy(downloadedChapters = store.getDownloadedChapterIds()) }
                    showToast("Saved Ch. $chapterNumber offline (${images.size} pages)")
                } else {
                    showToast("Could not download Ch. $chapterNumber")
                }
            } catch (_: Exception) {
                showToast("Offline download failed")
            } finally {
                _ui.update { it.copy(downloadingChapterId = null) }
            }
        }
    }

    fun deleteOfflineChapter(chapterId: String) {
        store.deleteOfflineChapter(chapterId)
        _ui.update { it.copy(downloadedChapters = store.getDownloadedChapterIds()) }
        showToast("Removed offline chapter")
    }

    // Central server, reviews and app updates
    fun saveCentralUrl(urlInput: String) {
        val clean = urlInput.trim().trimEnd('/')
        _ui.update {
            val next = it.copy(centralUrl = clean)
            persistNow(next)
            next
        }
        if (clean.isNotBlank()) showToast("Central server saved")
    }

    fun checkForUpdate(manual: Boolean = true) {
        if (_ui.value.checkingUpdate) return
        _ui.update { it.copy(checkingUpdate = true) }
        viewModelScope.launch {
            val client = app.centralClient
            // One option only: the version in update.json on GitHub.
            val info = runCatching {
                client.checkConfigUpdate(CentralClient.UPDATE_CONFIG_URL, BuildConfig.VERSION_CODE)
            }.getOrNull()
            _ui.update {
                it.copy(
                    checkingUpdate = false,
                    updateInfo = info,
                    updateDialogOpen = info != null,
                )
            }
            if (manual) {
                showToast(
                    when {
                        info != null -> "Update ${info.versionName} is ready"
                        else -> "You are on the latest version (${BuildConfig.VERSION_NAME})"
                    },
                )
            }
        }
    }

    fun dismissUpdate() {
        // Hide the dialog only. Keep updateInfo so the update bubble stays visible.
        _ui.update { it.copy(updateDialogOpen = false) }
    }

    // LAN Sync with host.ps1 desktop server
    fun saveSyncSettings(serverUrlInput: String, codeInput: String, memberNameInput: String) {
        val cleanUrl = syncClient.normalizeServerUrl(serverUrlInput)
        val cleanCode = codeInput.trim().lowercase()
        val cleanName = memberNameInput.trim().take(24).ifBlank { "Guest" }
        _ui.update { cur ->
            val next = cur.copy(
                serverUrl = cleanUrl,
                syncCode = if (EclipseLogic.isValidSyncCode(cleanCode)) cleanCode else "",
                memberName = cleanName,
            )
            persistNow(next)
            next
        }
        testAndPullSync(silent = false)
    }

    fun testServerConnection(serverUrlInput: String) {
        val cleanUrl = syncClient.normalizeServerUrl(serverUrlInput)
        if (cleanUrl.isBlank()) {
            _ui.update { it.copy(syncMessage = "Enter your PC's Eclipse Stream URL (e.g. http://192.168.1.10:3000)") }
            return
        }
        _ui.update { it.copy(checkingServer = true, serverUrl = cleanUrl) }
        persistNow(_ui.value.copy(serverUrl = cleanUrl))
        viewModelScope.launch {
            val health = syncClient.checkHealth(cleanUrl)
            _ui.update {
                it.copy(
                    checkingServer = false,
                    serverHealth = health,
                    syncMessage = if (health?.ok == true) {
                        "Connected to Eclipse Stream server (port ${health.port})"
                    } else {
                        "Could not reach server at $cleanUrl. Ensure host.ps1 is running on the same Wi-Fi."
                    },
                )
            }
        }
    }

    fun testAndPullSync(silent: Boolean = false) {
        val state = _ui.value
        if (state.serverUrl.isBlank() || state.syncCode.isBlank()) {
            if (!silent) {
                _ui.update { it.copy(syncMessage = "Set both PC Server URL and a 4–32 character Sync Code.") }
            }
            return
        }
        if (!silent) _ui.update { it.copy(syncBusy = true) }
        viewModelScope.launch {
            try {
                val health = syncClient.checkHealth(state.serverUrl)
                val remote = syncClient.pullSync(state.serverUrl, state.syncCode)
                val curWatchlist = _ui.value.watchlist
                val merged = EclipseLogic.mergeWatchlists(curWatchlist, remote)
                val (finalList, entries) = syncClient.pushSync(
                    serverUrl = state.serverUrl,
                    code = state.syncCode,
                    items = merged,
                    memberId = state.memberId,
                    memberName = state.memberName,
                    stats = EclipseLogic.calculateUserStats(merged, state.streakDays),
                )
                val finalMerged = EclipseLogic.mergeWatchlists(merged, finalList)
                _ui.update { cur ->
                    val next = cur.copy(
                        watchlist = finalMerged,
                        serverHealth = health,
                        leaderboard = entries,
                        syncBusy = false,
                        syncMessage = "Synced · ${finalMerged.size} title(s)",
                    )
                    persistNow(next)
                    next
                }
            } catch (e: Exception) {
                _ui.update {
                    it.copy(
                        syncBusy = false,
                        syncMessage = if (silent) it.syncMessage else "Sync error: ${e.message ?: "Unreachable"}",
                    )
                }
            }
        }
    }

    fun stopSync() {
        _ui.update { cur ->
            val next = cur.copy(
                syncCode = "",
                leaderboard = emptyList(),
                syncMessage = "Sync turned off. Your library stays saved on this phone.",
            )
            persistNow(next)
            next
        }
    }

    private fun scheduleAutoSync() {
        val state = _ui.value
        if (state.serverUrl.isBlank() || state.syncCode.isBlank()) return
        autoSyncJob?.cancel()
        autoSyncJob = viewModelScope.launch {
            delay(1500)
            val snap = _ui.value
            if (snap.serverUrl.isBlank() || snap.syncCode.isBlank()) return@launch
            try {
                val (remoteItems, entries) = syncClient.pushSync(
                    serverUrl = snap.serverUrl,
                    code = snap.syncCode,
                    items = snap.watchlist,
                    memberId = snap.memberId,
                    memberName = snap.memberName,
                    stats = snap.stats,
                )
                val merged = EclipseLogic.mergeWatchlists(snap.watchlist, remoteItems)
                _ui.update { cur ->
                    val next = cur.copy(
                        watchlist = merged,
                        leaderboard = entries,
                        syncMessage = "Synced · ${merged.size} title(s)",
                    )
                    persistNow(next)
                    next
                }
            } catch (_: Exception) {
            }
        }
    }
}
