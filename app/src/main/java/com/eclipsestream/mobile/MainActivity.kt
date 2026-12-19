package com.eclipsestream.mobile

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bookmark
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.eclipsestream.mobile.ui.screens.DetailScreen
import com.eclipsestream.mobile.ui.screens.DiscoverScreen
import com.eclipsestream.mobile.ui.screens.LibraryScreen
import com.eclipsestream.mobile.ui.screens.ReaderScreen
import com.eclipsestream.mobile.ui.screens.SearchScreen
import com.eclipsestream.mobile.ui.screens.SyncScreen
import com.eclipsestream.mobile.ui.screens.VideoPlayerScreen
import com.eclipsestream.mobile.ui.theme.EclipseStreamTheme

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val ui by vm.ui.collectAsState()

            LaunchedEffect(ui.darkTheme) {
                val style = if (ui.darkTheme) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            EclipseStreamTheme(darkTheme = ui.darkTheme) {
                EclipseRoot(ui = ui, vm = vm)
            }
        }
    }
}

@Composable
private fun EclipseRoot(ui: AppUiState, vm: MainViewModel) {
    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            bottomBar = {
                if (ui.activePlayer == null && ui.selectedDetailMedia == null) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                    ) {
                        NavigationBarItem(
                            selected = ui.currentTab == MainTab.DISCOVER,
                            onClick = { vm.selectTab(MainTab.DISCOVER) },
                            icon = { Icon(Icons.Outlined.Explore, contentDescription = null) },
                            label = { Text(MainTab.DISCOVER.label) },
                        )
                        NavigationBarItem(
                            selected = ui.currentTab == MainTab.SEARCH,
                            onClick = { vm.selectTab(MainTab.SEARCH) },
                            icon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            label = { Text(MainTab.SEARCH.label) },
                        )
                        NavigationBarItem(
                            selected = ui.currentTab == MainTab.LIBRARY,
                            onClick = { vm.selectTab(MainTab.LIBRARY) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (ui.watchlist.isNotEmpty()) {
                                            Badge { Text("${ui.watchlist.size}") }
                                        }
                                    },
                                ) {
                                    Icon(Icons.Outlined.Bookmark, contentDescription = null)
                                }
                            },
                            label = { Text(MainTab.LIBRARY.label) },
                        )
                        NavigationBarItem(
                            selected = ui.currentTab == MainTab.SYNC,
                            onClick = { vm.selectTab(MainTab.SYNC) },
                            icon = { Icon(Icons.Outlined.Sync, contentDescription = null) },
                            label = { Text(MainTab.SYNC.label) },
                        )
                    }
                }
            },
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                when (ui.currentTab) {
                    MainTab.DISCOVER -> DiscoverScreen(
                        ui = ui,
                        onSelectCategory = vm::selectCategory,
                        onSelectLanguage = vm::selectLanguage,
                        onToggleTheme = vm::toggleTheme,
                        onNavigateTab = vm::selectTab,
                        onSetLibraryFilter = vm::setFilterLibraryOnly,
                        onSetSortOption = vm::setSortOption,
                        onOpenDetails = vm::openDetails,
                        onPlayMedia = { m, s, ep -> vm.playMedia(m, s, ep) },
                        onToggleWatchlist = { m -> vm.toggleWatchlist(m) },
                        onUpdateProgress = { id, delta -> vm.updateProgress(id, delta = delta) },
                        onLoadMore = { vm.loadCatalog(reset = false) },
                        onRetryCatalog = { vm.loadCatalog(reset = true) },
                    )

                    MainTab.SEARCH -> SearchScreen(
                        ui = ui,
                        onQueryChange = vm::updateSearchQuery,
                        onCategoryChange = vm::updateSearchCategory,
                        onOpenDetails = vm::openDetails,
                        onPlayMedia = { m -> vm.playMedia(m) },
                        onSelectDiscoverCategory = vm::selectCategory,
                    )

                    MainTab.LIBRARY -> LibraryScreen(
                        ui = ui,
                        onOpenDetails = vm::openDetails,
                        onPlayMedia = { m, s, ep -> vm.playMedia(m, s, ep) },
                        onUpdateProgress = { id, delta -> vm.updateProgress(id, delta = delta) },
                        onRemoveItem = vm::removeFromWatchlist,
                    )

                    MainTab.SYNC -> SyncScreen(
                        ui = ui,
                        onTestServer = vm::testServerConnection,
                        onSaveSync = vm::saveSyncSettings,
                        onSyncNow = { vm.testAndPullSync(silent = false) },
                        onStopSync = vm::stopSync,
                        onSaveCentral = vm::saveCentralUrl,
                        onCheckUpdate = { vm.checkForUpdate(manual = true) },
                    )
                }
            }
        }

        // Fullscreen Detail View
        ui.selectedDetailMedia?.let { media ->
            DetailScreen(
                media = media,
                watchlistItem = ui.watchlist.firstOrNull { it.mediaId == media.id },
                downloadedChapters = ui.downloadedChapters,
                downloadingChapterId = ui.downloadingChapterId,
                onClose = vm::closeDetails,
                onSelectMedia = vm::openDetails,
                onPlayMedia = vm::playMedia,
                onSaveWatchlist = vm::saveWatchlistItem,
                onRemoveFromWatchlist = vm::removeFromWatchlist,
                onDownloadChapter = vm::downloadChapterOffline,
                centralUrl = ui.centralUrl,
                memberId = ui.memberId,
                memberName = ui.memberName,
            )
        }

        // Fullscreen Video Player or Manga Reader
        ui.activePlayer?.let { launch ->
            if (launch.media.isReading) {
                ReaderScreen(
                    media = launch.media,
                    initialChapterId = launch.chapterId,
                    downloadedChapters = ui.downloadedChapters,
                    downloadingChapterId = ui.downloadingChapterId,
                    onClose = vm::closePlayer,
                    onUpdateProgress = { id, prog ->
                        vm.updateProgress(id, absoluteProgress = prog, fallbackMedia = launch.media)
                    },
                    onDownloadChapter = vm::downloadChapterOffline,
                )
            } else {
                VideoPlayerScreen(
                    media = launch.media,
                    initialSeason = launch.season,
                    initialEpisode = launch.episode,
                    onClose = vm::closePlayer,
                    onUpdateProgress = { id, prog, s ->
                        vm.updateProgress(id, absoluteProgress = prog, season = s, fallbackMedia = launch.media)
                    },
                )
            }
        }

        // App update dialog: shows on every launch while an update exists.
        val update = ui.updateInfo
        if (update != null && ui.updateDialogOpen) {
            val ctx = LocalContext.current
            AlertDialog(
                onDismissRequest = vm::dismissUpdate,
                title = { Text("Update ${update.versionName} is available") },
                text = {
                    Text(
                        text = buildString {
                            append("You have ${BuildConfig.VERSION_NAME}.\n")
                            append("New version: ${update.versionName} (${update.source}).\n\n")
                            if (update.releaseNotes.isNotBlank()) append(update.releaseNotes.take(600))
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.downloadUrl))) }
                        vm.dismissUpdate()
                    }) { Text("Download APK") }
                },
                dismissButton = {
                    TextButton(onClick = vm::dismissUpdate) { Text("Later") }
                },
            )
        }

        // Update bubble: stays on screen after the dialog is dismissed.
        if (update != null) {
            val ctx = LocalContext.current
            Surface(
                color = Color(0xFF2563EB),
                contentColor = Color.White,
                shape = RoundedCornerShape(999.dp),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 96.dp, end = 16.dp)
                    .clickable {
                        runCatching {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.downloadUrl)))
                        }
                    },
            ) {
                Row(modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
                    Text(
                        text = "Update available" + if (update.versionName.isNotBlank()) " · v${update.versionName}" else "",
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }

        // Toast Banner
        ui.toastMessage?.let { msg ->
            Surface(
                color = Color(0xFF18181B),
                contentColor = Color.White,
                shape = RoundedCornerShape(12.dp),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 86.dp, start = 20.dp, end = 20.dp),
            ) {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }
        }
    }
}
