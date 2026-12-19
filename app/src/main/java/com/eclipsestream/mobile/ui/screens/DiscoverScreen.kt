package com.eclipsestream.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eclipsestream.mobile.AppUiState
import com.eclipsestream.mobile.MainTab
import com.eclipsestream.mobile.R
import com.eclipsestream.mobile.SortOption
import com.eclipsestream.mobile.data.EclipseLogic
import com.eclipsestream.mobile.model.LANGUAGES
import com.eclipsestream.mobile.model.MediaCategory
import com.eclipsestream.mobile.model.MediaItem
import com.eclipsestream.mobile.model.WatchStatus
import com.eclipsestream.mobile.model.WatchlistItem
import com.eclipsestream.mobile.ui.components.MediaPoster
import com.eclipsestream.mobile.ui.theme.Emerald500

private val CATEGORY_TITLES = mapOf(
    MediaCategory.ALL to "Trending Across All Media",
    MediaCategory.MOVIES to "Popular Movies",
    MediaCategory.SERIES to "Trending TV Series",
    MediaCategory.ANIME to "Top Airing & Popular Anime",
    MediaCategory.MANGA to "Popular Manga",
    MediaCategory.MANHWA to "Popular Korean Manhwa",
    MediaCategory.KDRAMA to "Trending Asian Dramas",
    MediaCategory.INDIA to "Trending Indian Movies & Series",
)

@Composable
fun DiscoverScreen(
    ui: AppUiState,
    onSelectCategory: (MediaCategory) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onToggleTheme: () -> Unit,
    onNavigateTab: (MainTab) -> Unit,
    onSetLibraryFilter: (Boolean) -> Unit,
    onSetSortOption: (SortOption) -> Unit,
    onOpenDetails: (MediaItem) -> Unit,
    onPlayMedia: (MediaItem, Int, Int) -> Unit,
    onToggleWatchlist: (MediaItem) -> Unit,
    onUpdateProgress: (String, Int) -> Unit,
    onLoadMore: () -> Unit,
    onRetryCatalog: () -> Unit,
) {
    val watchlistMap = remember(ui.watchlist) { ui.watchlist.associateBy { it.mediaId } }
    val inProgressList = remember(ui.watchlist, ui.activeCategory) {
        ui.watchlist.filter { item ->
            item.status == WatchStatus.WATCHING &&
                (ui.activeCategory == MediaCategory.ALL || item.media.category == ui.activeCategory.wire)
        }
    }
    var queueIndex by remember(ui.activeCategory) { mutableIntStateOf(0) }
    val activeWatchItem = inProgressList.getOrNull(queueIndex) ?: inProgressList.firstOrNull()
    val featuredItem = remember(ui.catalogItems) {
        ui.catalogItems.firstOrNull { it.backdrop.isNotBlank() && it.description.isNotBlank() }
            ?: ui.catalogItems.firstOrNull()
    }
    val heroMedia = activeWatchItem?.media ?: featuredItem

    val displayedItems = remember(ui.catalogItems, ui.watchlist, ui.activeCategory, ui.filterLibraryOnly, ui.sortOption) {
        val base = if (ui.filterLibraryOnly) {
            ui.watchlist
                .filter { ui.activeCategory == MediaCategory.ALL || it.media.category == ui.activeCategory.wire }
                .map { it.media }
        } else {
            ui.catalogItems
        }
        when (ui.sortOption) {
            SortOption.DEFAULT -> base
            SortOption.SCORE -> base.sortedByDescending { it.numericScore }
            SortOption.YEAR -> base.sortedByDescending { it.numericYear }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.clickable { onSelectCategory(MediaCategory.ALL) },
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_eclipse_logo),
                    contentDescription = "Eclipse Stream",
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Eclipse",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onNavigateTab(MainTab.SEARCH) }) {
                    Icon(Icons.Outlined.Search, contentDescription = "Search")
                }
                IconButton(onClick = { onNavigateTab(MainTab.SYNC) }) {
                    Box {
                        Icon(
                            imageVector = Icons.Outlined.Wifi,
                            contentDescription = "LAN Sync",
                            tint = if (ui.syncCode.isNotBlank() && ui.serverUrl.isNotBlank()) Emerald500 else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                IconButton(onClick = onToggleTheme) {
                    Icon(
                        imageVector = if (ui.darkTheme) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                        contentDescription = "Toggle theme",
                    )
                }
            }
        }

        // Category Strip
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(bottom = 6.dp),
        ) {
            items(MediaCategory.entries) { category ->
                val selected = ui.activeCategory == category
                FilterChip(
                    selected = selected,
                    onClick = { onSelectCategory(category) },
                    label = { Text(category.label, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
        }

        // Language Filter Row (works for every video category)
        if (ui.activeCategory in listOf(MediaCategory.ALL, MediaCategory.MOVIES, MediaCategory.SERIES, MediaCategory.KDRAMA, MediaCategory.INDIA)) {
            Column(modifier = Modifier.padding(bottom = 8.dp)) {
                Text(
                    text = "Language",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                )
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(LANGUAGES) { lang ->
                        val selected = ui.selectedLanguage == lang.code
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectLanguage(lang.code) },
                            label = { Text(lang.label, style = MaterialTheme.typography.bodySmall) },
                        )
                    }
                }
            }
        }

        // Main Scrollable Grid
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 112.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.weight(1f),
        ) {
            // Hero Spotlight / Continue Watching
            if (heroMedia != null) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    HeroCard(
                        media = heroMedia,
                        watchItem = activeWatchItem,
                        queue = inProgressList,
                        selectedQueueIdx = queueIndex,
                        onSelectQueue = { queueIndex = it },
                        onPlay = {
                            onPlayMedia(
                                heroMedia,
                                activeWatchItem?.season ?: 1,
                                maxOf(1, activeWatchItem?.progress ?: 1),
                            )
                        },
                        onDetails = { onOpenDetails(heroMedia) },
                        onUpdateProgress = { delta -> onUpdateProgress(heroMedia.id, delta) },
                    )
                }
            }

            // Catalog Header & Controls
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(modifier = Modifier.padding(top = 4.dp)) {
                    Text(
                        text = CATEGORY_TITLES[ui.activeCategory] ?: "Discover",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SegmentedPill(
                                label = "Catalog",
                                selected = !ui.filterLibraryOnly,
                                onClick = { onSetLibraryFilter(false) },
                            )
                            SegmentedPill(
                                label = "In Library",
                                selected = ui.filterLibraryOnly,
                                onClick = { onSetLibraryFilter(true) },
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SortOption.entries.forEach { opt ->
                                val active = ui.sortOption == opt
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.clickable { onSetSortOption(opt) },
                                ) {
                                    Text(
                                        text = when (opt) {
                                            SortOption.DEFAULT -> "Trend"
                                            SortOption.SCORE -> "Score"
                                            SortOption.YEAR -> "Year"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (ui.loadingCatalog && displayedItems.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(strokeWidth = 2.5.dp)
                    }
                }
            } else if (ui.catalogError != null && displayedItems.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = ui.catalogError,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            OutlinedButton(onClick = onRetryCatalog) { Text("Retry") }
                        }
                    }
                }
            } else if (ui.catalogError != null && displayedItems.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(ui.catalogError, style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(12.dp))
                            Button(onClick = onRetryCatalog) {
                                Text("Retry")
                            }
                        }
                    }
                }
            } else if (displayedItems.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (ui.filterLibraryOnly) "Your library is empty for this category." else "No titles available right now.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                items(displayedItems, key = { it.id }) { media ->
                    PosterGridCard(
                        media = media,
                        inLibrary = watchlistMap.containsKey(media.id),
                        onClick = { onOpenDetails(media) },
                        onToggleLibrary = { onToggleWatchlist(media) },
                    )
                }

                if (!ui.filterLibraryOnly) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            OutlinedButton(
                                onClick = onLoadMore,
                                enabled = !ui.loadingMore,
                            ) {
                                if (ui.loadingMore) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Text(if (ui.loadingMore) "Loading more..." else "Load More")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroCard(
    media: MediaItem,
    watchItem: WatchlistItem?,
    queue: List<WatchlistItem>,
    selectedQueueIdx: Int,
    onSelectQueue: (Int) -> Unit,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    onUpdateProgress: (Int) -> Unit,
) {
    val knownTotal = EclipseLogic.getKnownTotal(media)
    val progress = watchItem?.progress ?: 0
    val percent = if (knownTotal > 0) (progress.toFloat() / knownTotal.toFloat()).coerceIn(0f, 1f) else 0f

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(290.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF09090B))
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp))
            .clickable(onClick = onDetails),
    ) {
        MediaPoster(
            url = media.backdrop.ifBlank { media.poster },
            title = media.title,
            modifier = Modifier.fillMaxSize(),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Black.copy(alpha = 0.15f),
                            Color.Black.copy(alpha = 0.65f),
                            Color.Black.copy(alpha = 0.94f),
                        ),
                    ),
                ),
        )

        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            Text(
                text = buildString {
                    append(if (watchItem != null) "Continue Watching" else "Featured Now")
                    append(" · ")
                    append(media.categoryDisplay)
                    if (media.languageDisplay.isNotBlank()) append(" · ${media.languageDisplay}")
                    if (media.year != "—") append(" · ${media.year}")
                    if (media.score != "NR") append(" · ★ ${media.score}")
                },
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = media.title,
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (media.description.isNotBlank() && watchItem == null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = media.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.78f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (watchItem != null) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (media.isReading) "Reading progress" else "Watch progress",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f),
                    )
                    Text(
                        text = buildString {
                            append(progress)
                            if (knownTotal > 0) append(" / $knownTotal")
                            append(if (media.isReading) " ch" else " ep")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                    )
                }
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { percent },
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.2f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(CircleShape),
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onPlay,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color(0xFF09090B),
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = if (media.isReading) Icons.AutoMirrored.Outlined.MenuBook else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            media.isReading && watchItem != null -> "Read Ch. ${maxOf(1, progress)}"
                            media.isReading -> "Read Now"
                            watchItem != null && media.type == "movie" -> "Resume Film"
                            watchItem != null -> "Resume Ep. ${maxOf(1, progress)}"
                            else -> "Watch Now"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }

                OutlinedButton(
                    onClick = onDetails,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Icon(Icons.Outlined.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Details", style = MaterialTheme.typography.labelMedium)
                }

                if (watchItem != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White.copy(alpha = 0.14f)),
                    ) {
                        IconButton(
                            onClick = { onUpdateProgress(-1) },
                            enabled = progress > 0,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(Icons.Outlined.Remove, contentDescription = "Decrease", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                        Text(
                            text = progress.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                        )
                        IconButton(
                            onClick = { onUpdateProgress(1) },
                            enabled = knownTotal == 0 || progress < knownTotal,
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = "Increase", tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            if (queue.size > 1) {
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(queue.take(5).size) { idx ->
                        val q = queue[idx]
                        val active = idx == selectedQueueIdx
                        Text(
                            text = q.media.title,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            color = if (active) Color.White else Color.White.copy(alpha = 0.65f),
                            maxLines = 1,
                            modifier = Modifier.clickable { onSelectQueue(idx) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PosterGridCard(
    media: MediaItem,
    inLibrary: Boolean,
    onClick: () -> Unit,
    onToggleLibrary: () -> Unit,
) {
    Column(modifier = Modifier.clickable(onClick = onClick)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
        ) {
            MediaPoster(
                url = media.poster,
                title = media.title,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable(onClick = onToggleLibrary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (inLibrary) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    contentDescription = if (inLibrary) "In library" else "Add to library",
                    tint = Color.White,
                    modifier = Modifier.size(15.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = media.title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = buildString {
                append(media.categoryDisplay)
                if (media.languageDisplay.isNotBlank()) append(" · ${media.languageDisplay}")
                if (media.year != "—") append(" · ${media.year}")
                if (media.score != "NR") append(" · ★ ${media.score}")
            },
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SegmentedPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}
