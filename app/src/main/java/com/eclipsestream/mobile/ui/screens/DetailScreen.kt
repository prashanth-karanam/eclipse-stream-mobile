package com.eclipsestream.mobile.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import com.eclipsestream.mobile.EclipseApp
import com.eclipsestream.mobile.data.EclipseLogic
import com.eclipsestream.mobile.model.MediaItem
import com.eclipsestream.mobile.model.WatchStatus
import com.eclipsestream.mobile.model.WatchlistItem
import com.eclipsestream.mobile.ui.components.MediaPoster
import com.eclipsestream.mobile.ui.theme.Emerald500
import java.time.Instant

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DetailScreen(
    media: MediaItem,
    watchlistItem: WatchlistItem?,
    downloadedChapters: Set<String>,
    downloadingChapterId: String?,
    onClose: () -> Unit,
    onSelectMedia: (MediaItem) -> Unit,
    onPlayMedia: (MediaItem, Int, Int, String?) -> Unit,
    onSaveWatchlist: (WatchlistItem) -> Unit,
    onRemoveFromWatchlist: (String) -> Unit,
    onDownloadChapter: (chapterId: String, title: String, chapterNumber: String) -> Unit,
    centralUrl: String = "",
    memberId: String = "",
    memberName: String = "Guest",
) {
    BackHandler(onBack = onClose)

    val context = LocalContext.current
    val app = context.applicationContext as EclipseApp
    val scope = rememberCoroutineScope()
    var personLinks by remember { mutableStateOf<Pair<String, List<Pair<String, String>>>?>(null) }
    var loadingLinks by remember { mutableStateOf(false) }
    var fullMedia by remember(media.id) { mutableStateOf(media) }
    var loadingDetails by remember(media.id) { mutableStateOf(true) }

    var status by remember(media.id, watchlistItem) { mutableStateOf(watchlistItem?.status ?: WatchStatus.WATCHING) }
    var progress by remember(media.id, watchlistItem) { mutableIntStateOf(watchlistItem?.progress ?: 0) }
    var userScore by remember(media.id, watchlistItem) { mutableIntStateOf(watchlistItem?.score ?: 0) }
    var notes by remember(media.id, watchlistItem) { mutableStateOf(watchlistItem?.notes ?: "") }

    LaunchedEffect(media.id, media.source, media.sourceId) {
        loadingDetails = true
        val fetched = app.repository.fetchMediaDetails(media.source, media.sourceId)
        if (fetched != null) fullMedia = fetched
        loadingDetails = false
    }

    val knownTotal = EclipseLogic.getKnownTotal(fullMedia)
    val total = if (knownTotal > 0) knownTotal else maxOf(progress, 1)

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Banner Header
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(280.dp)
                    .background(Color(0xFF09090B)),
            ) {
                MediaPoster(
                    url = fullMedia.backdrop.ifBlank { fullMedia.poster },
                    title = fullMedia.title,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    Color.Black.copy(alpha = 0.45f),
                                    Color.Black.copy(alpha = 0.55f),
                                    Color.Black.copy(alpha = 0.94f),
                                ),
                            ),
                        ),
                )

                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(10.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f)),
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Box(
                        modifier = Modifier
                            .width(86.dp)
                            .aspectRatio(2f / 3f)
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(10.dp)),
                    ) {
                        MediaPoster(url = fullMedia.poster, title = fullMedia.title)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = buildString {
                                append(fullMedia.categoryDisplay)
                                if (fullMedia.year != "—") append(" · ${fullMedia.year}")
                                if (fullMedia.score != "NR") append(" · ★ ${fullMedia.score}")
                                fullMedia.runtime?.let { append(" · ${it}m") }
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = fullMedia.title,
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (fullMedia.tagline.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = fullMedia.tagline,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        // Primary Action Row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    onClick = {
                        onPlayMedia(fullMedia, watchlistItem?.season ?: 1, maxOf(1, progress), null)
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = if (fullMedia.isReading) Icons.AutoMirrored.Outlined.MenuBook else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = when {
                            fullMedia.isReading -> "Read Now"
                            fullMedia.type == "movie" -> "Watch Film"
                            else -> "Watch Ep. ${maxOf(1, progress)}"
                        },
                    )
                }

                OutlinedButton(
                    onClick = {
                        onSaveWatchlist(
                            WatchlistItem(
                                mediaId = fullMedia.id,
                                media = fullMedia,
                                status = status,
                                progress = progress,
                                season = watchlistItem?.season ?: 1,
                                total = total,
                                score = userScore.takeIf { it > 0 },
                                notes = notes.trim(),
                                lastWatched = Instant.now().toString(),
                                completedAt = if (status == WatchStatus.COMPLETED) Instant.now().toString() else watchlistItem?.completedAt,
                            ),
                        )
                    },
                ) {
                    Icon(
                        imageVector = if (watchlistItem != null) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (watchlistItem != null) "Update" else "Save")
                }

                if (watchlistItem != null) {
                    IconButton(onClick = {
                        onRemoveFromWatchlist(fullMedia.id)
                        onClose()
                    }) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove from library")
                    }
                }
            }
        }

        // Synopsis & Credits
        item {
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                Text("Synopsis", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = fullMedia.description.ifBlank { "No synopsis available for this title." },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (fullMedia.genres.isNotEmpty() || fullMedia.directorOrCreator.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    if (fullMedia.genres.isNotEmpty()) {
                        Text(
                            text = "Genres: ${fullMedia.genres.joinToString(", ")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (fullMedia.directorOrCreator.isNotBlank()) {
                        Spacer(Modifier.height(2.dp))
                        val label = when {
                            fullMedia.isReading -> "Author / Artist"
                            fullMedia.category == "anime" -> "Studio"
                            else -> "Creator"
                        }
                        Text(
                            text = "$label: ${fullMedia.directorOrCreator}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Cast / Characters
        item {
            Column(modifier = Modifier.padding(top = 18.dp)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = when {
                            fullMedia.category == "anime" -> "Characters & Voice Cast"
                            fullMedia.isReading -> "Characters"
                            else -> "Cast"
                        },
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if (loadingDetails) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    }
                }

                if (fullMedia.cast.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(fullMedia.cast.take(12)) { person ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier
                                    .width(180.dp)
                                    .clickable {
                                        personLinks = person.name to emptyList()
                                        loadingLinks = true
                                        scope.launch {
                                            val links = runCatching {
                                                app.repository.fetchPersonLinks(person.id, person.name)
                                            }.getOrDefault(emptyList())
                                            personLinks = person.name to links
                                            loadingLinks = false
                                        }
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (person.image.isNotBlank()) {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(RoundedCornerShape(8.dp)),
                                        ) {
                                            MediaPoster(url = person.image, title = person.name)
                                        }
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(44.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(Icons.Outlined.Person, contentDescription = null, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                    Spacer(Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = person.name,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = person.character.ifBlank { person.role },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (!loadingDetails) {
                    Text(
                        text = "Cast details are not listed for this title.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }

        // Reviews (internet + community)
        item {
            ReviewsSection(
                media = fullMedia,
                centralUrl = centralUrl,
                memberId = memberId,
                memberName = memberName,
            )
        }

        // Seasons
        if (!fullMedia.isReading && fullMedia.seasons.isNotEmpty()) {
            item {
                Column(modifier = Modifier.padding(top = 18.dp, start = 16.dp, end = 16.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Spacer(Modifier.height(12.dp))
                    Text("Seasons", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        fullMedia.seasons.forEach { s ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.clickable {
                                    onPlayMedia(fullMedia, s.seasonNumber, 1, null)
                                },
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                    Text(s.name, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${s.episodeCount} episodes",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Chapters (Manhwa / Manga)
        if (fullMedia.isReading && fullMedia.chapters.isNotEmpty()) {
            item {
                Column(modifier = Modifier.padding(top = 18.dp, start = 16.dp, end = 16.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Chapters (${fullMedia.chapters.size})", style = MaterialTheme.typography.titleMedium)
                        if (fullMedia.pageSource.isNotBlank()) {
                            Text(
                                fullMedia.pageSource,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }

            items(fullMedia.chapters.take(120), key = { it.id }) { ch ->
                val isDownloaded = downloadedChapters.contains(ch.id)
                val isDownloading = downloadingChapterId == ch.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val num = ch.chapter.toDoubleOrNull()?.toInt() ?: 1
                            onPlayMedia(fullMedia, 1, num, ch.id)
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = buildString {
                                append("Ch. ${ch.chapter}")
                                if (ch.title.isNotBlank() && ch.title != "Chapter ${ch.chapter}") {
                                    append(" · ${ch.title}")
                                }
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${if (ch.pages > 0) "${ch.pages}p" else "Web"} · ${ch.scanlationGroup}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    when {
                        isDownloading -> CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        isDownloaded -> Icon(
                            Icons.Outlined.OfflinePin,
                            contentDescription = "Saved offline",
                            tint = Emerald500,
                            modifier = Modifier.size(20.dp),
                        )
                        else -> IconButton(
                            onClick = { onDownloadChapter(ch.id, fullMedia.title, ch.chapter) },
                            modifier = Modifier.size(34.dp),
                        ) {
                            Icon(
                                Icons.Outlined.Download,
                                contentDescription = "Save offline",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }

        // Library Tracking Controls
        item {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Spacer(Modifier.height(4.dp))
                Text("Your Library & Progress", style = MaterialTheme.typography.titleMedium)

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    WatchStatus.entries.forEach { st ->
                        FilterChip(
                            selected = status == st,
                            onClick = {
                                status = st
                                if (st == WatchStatus.COMPLETED) progress = total
                            },
                            label = { Text(st.label, style = MaterialTheme.typography.bodySmall) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (fullMedia.isReading) "Chapters Read" else "Episodes Watched",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { progress = maxOf(0, progress - 1) },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.Outlined.Remove, contentDescription = "Decrease")
                            }
                            Text(
                                text = if (knownTotal > 0) "$progress / $knownTotal" else "$progress",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 8.dp),
                            )
                            IconButton(
                                onClick = { progress = if (knownTotal > 0) minOf(knownTotal, progress + 1) else progress + 1 },
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = "Increase")
                            }
                        }
                    }
                }

                // Rating 1..10
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = userScore == 0,
                            onClick = { userScore = 0 },
                            label = { Text("Unrated") },
                        )
                    }
                    items((10 downTo 1).toList()) { scoreVal ->
                        FilterChip(
                            selected = userScore == scoreVal,
                            onClick = { userScore = scoreVal },
                            label = { Text("★ $scoreVal") },
                        )
                    }
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Personal notes") },
                    minLines = 2,
                    maxLines = 3,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // Similar Titles
        if (fullMedia.recommendations.isNotEmpty()) {
            item {
                Column(modifier = Modifier.padding(bottom = 28.dp)) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Similar Titles",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                    Spacer(Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(fullMedia.recommendations.take(6)) { rec ->
                            Column(
                                modifier = Modifier
                                    .width(108.dp)
                                    .clickable { onSelectMedia(rec) },
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(2f / 3f)
                                        .clip(RoundedCornerShape(10.dp)),
                                ) {
                                    MediaPoster(url = rec.poster, title = rec.title)
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = rec.title,
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    personLinks?.let { (name, links) ->
        Dialog(onDismissRequest = { personLinks = null }) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                color = MaterialTheme.colorScheme.surface,
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Internet profiles and search links",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (loadingLinks) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                    links.forEach { (label, url) ->
                        TextButton(onClick = {
                            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                        }) { Text(label) }
                    }
                    if (!loadingLinks && links.isEmpty()) {
                        Text(
                            text = "No profile links found.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { personLinks = null }) { Text("Close") }
                }
            }
        }
    }
}
