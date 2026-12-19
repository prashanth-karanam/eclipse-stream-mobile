package com.eclipsestream.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eclipsestream.mobile.AppUiState
import com.eclipsestream.mobile.data.EclipseLogic
import com.eclipsestream.mobile.model.MediaItem
import com.eclipsestream.mobile.model.WatchStatus
import com.eclipsestream.mobile.ui.components.MediaPoster
import com.eclipsestream.mobile.ui.theme.Amber500
import com.eclipsestream.mobile.ui.theme.Emerald500

@Composable
fun LibraryScreen(
    ui: AppUiState,
    onOpenDetails: (MediaItem) -> Unit,
    onPlayMedia: (MediaItem, Int, Int) -> Unit,
    onUpdateProgress: (String, Int) -> Unit,
    onRemoveItem: (String) -> Unit,
) {
    var statusFilter by remember { mutableStateOf<WatchStatus?>(null) }
    val stats = ui.stats
    val filtered = remember(ui.watchlist, statusFilter) {
        if (statusFilter == null) ui.watchlist else ui.watchlist.filter { it.status == statusFilter }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Library & Activity", style = MaterialTheme.typography.headlineMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (ui.downloadedChapters.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Emerald500.copy(alpha = 0.14f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.OfflinePin, contentDescription = null, tint = Emerald500, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "${ui.downloadedChapters.size} offline",
                                style = MaterialTheme.typography.labelSmall,
                                color = Emerald500,
                            )
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = Amber500.copy(alpha = 0.14f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Outlined.LocalFireDepartment, contentDescription = null, tint = Amber500, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "${stats.streakDays}d streak",
                            style = MaterialTheme.typography.labelSmall,
                            color = Amber500,
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        // 4-Metric Bar matching WatchlistDrawer
        Row(
            modifier = Modifier.fillMaxWidth(),
        ) {
            MetricBox("${stats.totalHoursWatched}h", "Hours", Modifier.weight(1f))
            MetricBox("${stats.inProgressCount}", "Watching", Modifier.weight(1f))
            MetricBox("${stats.completedCount}", "Done", Modifier.weight(1f))
            MetricBox("${stats.episodesWatched + stats.chaptersRead}", "Logged", Modifier.weight(1f))
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                FilterChip(
                    selected = statusFilter == null,
                    onClick = { statusFilter = null },
                    label = { Text("All (${ui.watchlist.size})") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
            items(WatchStatus.entries) { st ->
                FilterChip(
                    selected = statusFilter == st,
                    onClick = { statusFilter = st },
                    label = { Text(st.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.6f))

        if (filtered.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "No titles saved in this view yet. Bookmark any movie, series, anime, manga, or manhwa to track progress.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(filtered, key = { it.mediaId }) { item ->
                    val media = item.media
                    val knownTotal = EclipseLogic.getKnownTotal(media)
                    val unit = if (media.isReading) "ch" else "ep"

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenDetails(media) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(52.dp)
                                .height(78.dp)
                                .clip(RoundedCornerShape(8.dp)),
                        ) {
                            MediaPoster(url = media.poster, title = media.title)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = media.title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = buildString {
                                    append(item.status.label)
                                    append(" · ${item.progress}")
                                    if (knownTotal > 0) append("/$knownTotal")
                                    append(" $unit")
                                    if (item.score != null && item.score > 0) append(" · ★ ${item.score}")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = { onPlayMedia(media, item.season, maxOf(1, item.progress)) },
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    modifier = Modifier.height(32.dp),
                                ) {
                                    Icon(
                                        imageVector = if (media.isReading) Icons.AutoMirrored.Outlined.MenuBook else Icons.Filled.PlayArrow,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(if (media.isReading) "Read" else "Watch", style = MaterialTheme.typography.labelMedium)
                                }

                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { onUpdateProgress(item.mediaId, -1) },
                                            enabled = item.progress > 0,
                                            modifier = Modifier.size(30.dp),
                                        ) {
                                            Icon(Icons.Outlined.Remove, contentDescription = "Decrease", modifier = Modifier.size(15.dp))
                                        }
                                        IconButton(
                                            onClick = { onUpdateProgress(item.mediaId, 1) },
                                            enabled = knownTotal == 0 || item.progress < knownTotal,
                                            modifier = Modifier.size(30.dp),
                                        ) {
                                            Icon(Icons.Outlined.Add, contentDescription = "Increase", modifier = Modifier.size(15.dp))
                                        }
                                    }
                                }

                                Spacer(Modifier.weight(1f))
                                IconButton(
                                    onClick = { onRemoveItem(item.mediaId) },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        Icons.Outlined.DeleteOutline,
                                        contentDescription = "Remove",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
                }
            }
        }
    }
}

@Composable
private fun MetricBox(value: String, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
