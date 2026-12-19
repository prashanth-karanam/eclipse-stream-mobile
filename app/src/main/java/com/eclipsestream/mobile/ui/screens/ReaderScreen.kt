package com.eclipsestream.mobile.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.ImageNotSupported
import androidx.compose.material.icons.outlined.OfflinePin
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material.icons.outlined.ViewCarousel
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.eclipsestream.mobile.EclipseApp
import com.eclipsestream.mobile.model.ManhwaChapter
import com.eclipsestream.mobile.model.MediaItem
import com.eclipsestream.mobile.ui.theme.Emerald500
import kotlinx.coroutines.launch

@Composable
fun ReaderScreen(
    media: MediaItem,
    initialChapterId: String?,
    downloadedChapters: Set<String>,
    downloadingChapterId: String?,
    onClose: () -> Unit,
    onUpdateProgress: (mediaId: String, progress: Int) -> Unit,
    onDownloadChapter: (chapterId: String, title: String, chapterNumber: String) -> Unit,
) {
    BackHandler(onBack = onClose)

    val app = LocalContext.current.applicationContext as EclipseApp
    val scope = rememberCoroutineScope()

    var currentMedia by remember(media.id) { mutableStateOf(media) }
    var loadingMedia by remember(media.id) { mutableStateOf(false) }
    var activeChapterId by remember(media.id) { mutableStateOf(initialChapterId ?: "") }
    var pages by remember { mutableStateOf<List<String>>(emptyList()) }
    var loadingPages by remember { mutableStateOf(false) }
    var stripMode by remember { mutableStateOf(true) }
    var showHud by remember { mutableStateOf(true) }
    var loggedConfirm by remember { mutableStateOf(false) }
    var showChapterMenu by remember { mutableStateOf(false) }

    LaunchedEffect(media.id) {
        if (media.chapters.isEmpty()) {
            loadingMedia = true
            val full = app.repository.fetchMediaDetails(media.source, media.sourceId)
            if (full != null) {
                currentMedia = full
                if (activeChapterId.isBlank()) {
                    activeChapterId = full.chapters.firstOrNull()?.id ?: ""
                }
            }
            loadingMedia = false
        } else if (activeChapterId.isBlank()) {
            activeChapterId = media.chapters.firstOrNull()?.id ?: ""
        }
    }

    val chapters = remember(currentMedia.chapters) {
        currentMedia.chapters.filter { it.pages > 0 && it.externalUrl == null }
    }
    val activeChapter = remember(chapters, activeChapterId) {
        chapters.firstOrNull { it.id == activeChapterId } ?: chapters.firstOrNull()
    }
    val activeIdx = remember(chapters, activeChapter) {
        chapters.indexOfFirst { it.id == activeChapter?.id }
    }

    LaunchedEffect(activeChapter?.id) {
        val chId = activeChapter?.id ?: return@LaunchedEffect
        loadingPages = true
        val offlinePages = app.libraryStore.getDownloadedChapterPages(chId)
        pages = offlinePages ?: app.repository.fetchChapterPages(chId)
        loadingPages = false
    }

    fun selectChapter(ch: ManhwaChapter) {
        activeChapterId = ch.id
        loggedConfirm = false
        val chNum = (ch.chapter.toDoubleOrNull() ?: 1.0).toInt().coerceAtLeast(1)
        onUpdateProgress(currentMedia.id, chNum)
    }

    val isDownloaded = activeChapter != null && downloadedChapters.contains(activeChapter.id)
    val isDownloading = activeChapter != null && downloadingChapterId == activeChapter.id

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF09090B)),
    ) {
        when {
            loadingMedia || loadingPages -> {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                    Spacer(Modifier.height(10.dp))
                    Text("Loading pages...", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
                }
            }

            pages.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Outlined.ImageNotSupported, contentDescription = null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(36.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Pages are not ready for this chapter", color = Color.White, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Try another chapter or title from the list.",
                        color = Color.White.copy(alpha = 0.65f),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }

            stripMode -> {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) { showHud = !showHud },
                    contentPadding = PaddingValues(top = 64.dp, bottom = 96.dp),
                ) {
                    itemsIndexed(pages, key = { idx, url -> "$idx-$url" }) { idx, pageUrl ->
                        AsyncImage(
                            model = pageUrl,
                            contentDescription = "Page ${idx + 1}",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp, horizontal = 16.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = { if (activeIdx > 0) selectChapter(chapters[activeIdx - 1]) },
                                enabled = activeIdx > 0,
                            ) {
                                Text("Previous")
                            }
                            Spacer(Modifier.width(12.dp))
                            Button(
                                onClick = {
                                    if (activeIdx in 0 until chapters.lastIndex) {
                                        selectChapter(chapters[activeIdx + 1])
                                    }
                                },
                                enabled = activeIdx in 0 until chapters.lastIndex,
                            ) {
                                Text("Next Chapter")
                            }
                        }
                    }
                }
            }

            else -> {
                val pagerState = rememberPagerState(pageCount = { pages.size })
                Box(modifier = Modifier.fillMaxSize()) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { showHud = !showHud },
                    ) { pageIdx ->
                        AsyncImage(
                            model = pages[pageIdx],
                            contentDescription = "Page ${pageIdx + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .clickable {
                                    if (pageIdx < pages.lastIndex) {
                                        scope.launch { pagerState.animateScrollToPage(pageIdx + 1) }
                                    } else {
                                        showHud = !showHud
                                    }
                                },
                        )
                    }
                    Surface(
                        color = Color.Black.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = if (showHud) 76.dp else 16.dp),
                    ) {
                        Text(
                            text = "${pagerState.currentPage + 1} / ${pages.size}",
                            color = Color.White,
                            fontFamily = FontFamily.Monospace,
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }

        // Top HUD
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Surface(
                color = Color(0xFF09090B).copy(alpha = 0.9f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = currentMedia.title,
                            color = Color.White,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (activeChapter != null) {
                            Text(
                                text = buildString {
                                    append("Ch. ${activeChapter.chapter}")
                                    append(" · ${pages.size}p")
                                    if (isDownloaded) append(" · Offline")
                                    else if (currentMedia.pageSource.isNotBlank()) append(" · ${currentMedia.pageSource}")
                                },
                                color = Color.White.copy(alpha = 0.72f),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }

                    IconButton(onClick = { stripMode = !stripMode }) {
                        Icon(
                            imageVector = if (stripMode) Icons.Outlined.ViewCarousel else Icons.Outlined.ViewAgenda,
                            contentDescription = "Switch reader mode",
                            tint = Color.White,
                        )
                    }

                    if (activeChapter != null) {
                        if (isDownloading) {
                            CircularProgressIndicator(
                                color = Color.White,
                                modifier = Modifier
                                    .padding(12.dp)
                                    .size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            IconButton(onClick = {
                                if (!isDownloaded) {
                                    onDownloadChapter(activeChapter.id, currentMedia.title, activeChapter.chapter)
                                }
                            }) {
                                Icon(
                                    imageVector = if (isDownloaded) Icons.Outlined.OfflinePin else Icons.Outlined.Download,
                                    contentDescription = "Save chapter offline",
                                    tint = if (isDownloaded) Emerald500 else Color.White,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom HUD
        AnimatedVisibility(
            visible = showHud,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Surface(
                color = Color(0xFF09090B).copy(alpha = 0.92f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { if (activeIdx > 0) selectChapter(chapters[activeIdx - 1]) },
                            enabled = activeIdx > 0,
                        ) {
                            Icon(
                                Icons.Outlined.ChevronLeft,
                                contentDescription = "Previous chapter",
                                tint = if (activeIdx > 0) Color.White else Color.White.copy(alpha = 0.3f),
                            )
                        }

                        Box {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                                color = Color.White.copy(alpha = 0.08f),
                                modifier = Modifier.clickable(enabled = chapters.isNotEmpty()) {
                                    showChapterMenu = true
                                },
                            ) {
                                Text(
                                    text = activeChapter?.let { "Ch. ${it.chapter}" } ?: "No chapters",
                                    color = Color.White,
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                            DropdownMenu(
                                expanded = showChapterMenu,
                                onDismissRequest = { showChapterMenu = false },
                                modifier = Modifier.height(320.dp),
                            ) {
                                chapters.take(150).forEach { ch ->
                                    DropdownMenuItem(
                                        text = {
                                            Text("Ch. ${ch.chapter}${if (ch.language.isNotBlank()) " · ${ch.language}" else ""}")
                                        },
                                        onClick = {
                                            showChapterMenu = false
                                            selectChapter(ch)
                                        },
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = {
                                if (activeIdx in 0 until chapters.lastIndex) {
                                    selectChapter(chapters[activeIdx + 1])
                                }
                            },
                            enabled = activeIdx in 0 until chapters.lastIndex,
                        ) {
                            Icon(
                                Icons.Outlined.ChevronRight,
                                contentDescription = "Next chapter",
                                tint = if (activeIdx in 0 until chapters.lastIndex) Color.White else Color.White.copy(alpha = 0.3f),
                            )
                        }
                    }

                    Button(
                        onClick = {
                            loggedConfirm = true
                            val chNum = (activeChapter?.chapter?.toDoubleOrNull() ?: 1.0).toInt().coerceAtLeast(1)
                            onUpdateProgress(currentMedia.id, chNum)
                        },
                    ) {
                        Icon(
                            Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = if (loggedConfirm) Emerald500 else MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (loggedConfirm) "Read" else "Mark Read", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
