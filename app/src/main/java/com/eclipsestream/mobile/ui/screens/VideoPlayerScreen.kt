package com.eclipsestream.mobile.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.OpenInBrowser
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.eclipsestream.mobile.EclipseApp
import com.eclipsestream.mobile.model.MediaItem
import com.eclipsestream.mobile.model.SeasonInfo
import com.eclipsestream.mobile.network.EmbedServers
import com.eclipsestream.mobile.ui.theme.Amber500
import com.eclipsestream.mobile.ui.theme.Emerald500

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun VideoPlayerScreen(
    media: MediaItem,
    initialSeason: Int,
    initialEpisode: Int,
    onClose: () -> Unit,
    onUpdateProgress: (mediaId: String, progress: Int, season: Int) -> Unit,
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val app = context.applicationContext as EclipseApp

    var currentMedia by remember(media.id) { mutableStateOf(media) }
    var loadingDetails by remember(media.id) { mutableStateOf(false) }
    var season by remember(media.id, initialSeason) { mutableIntStateOf(initialSeason.coerceAtLeast(1)) }
    var episode by remember(media.id, initialEpisode) { mutableIntStateOf(initialEpisode.coerceAtLeast(1)) }
    var chosenServer by remember(media.id) { mutableStateOf("") }
    var reloadNonce by remember { mutableIntStateOf(0) }
    var sourceHealth by remember(media.id) { mutableStateOf<Map<String, Boolean>?>(null) }
    var loggedConfirm by remember(media.id, season, episode) { mutableStateOf(false) }
    var expandedPlayer by remember(media.id) { mutableStateOf(false) }

    // Fullscreen custom view state from WebChromeClient
    var customView by remember { mutableStateOf<View?>(null) }
    var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val exitCustomFullscreen = remember(activity) {
        {
            customViewCallback?.onCustomViewHidden()
            customView = null
            customViewCallback = null
            activity?.let { act ->
                act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
            Unit
        }
    }

    BackHandler {
        if (customView != null) {
            exitCustomFullscreen()
        } else {
            onClose()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            exitCustomFullscreen()
            webViewRef?.apply {
                stopLoading()
                loadUrl("about:blank")
                destroy()
            }
            webViewRef = null
        }
    }

    // Load full details if seasons or anime TMDB id are missing
    LaunchedEffect(media.id) {
        val needsDetails = media.seasons.isEmpty() || (media.category == "anime" && media.tmdbId.isNullOrBlank())
        if (needsDetails) {
            loadingDetails = true
            val full = app.repository.fetchMediaDetails(media.source, media.sourceId)
            if (full != null) currentMedia = full
            loadingDetails = false
        }
    }

    val availableServers = remember(currentMedia) { EmbedServers.getAvailableServersForMedia(currentMedia) }

    LaunchedEffect(currentMedia.id, currentMedia.tmdbId, season, episode) {
        if (currentMedia.tmdbId.isNullOrBlank()) {
            sourceHealth = emptyMap()
        } else {
            sourceHealth = null
            sourceHealth = EmbedServers.probeSourceHealth(app.httpClient, currentMedia, season, episode)
        }
    }

    val visibleServers = remember(availableServers, sourceHealth) {
        val map = sourceHealth ?: return@remember availableServers
        val healthy = availableServers.filter { map[it.id] != false }
        healthy.ifEmpty { availableServers }
    }

    val selectedServer = remember(chosenServer, visibleServers) {
        if (chosenServer.isNotBlank() && visibleServers.any { it.id == chosenServer }) {
            chosenServer
        } else {
            visibleServers.firstOrNull()?.id ?: "vidlink"
        }
    }

    val embedUrl = remember(currentMedia, selectedServer, season, episode, reloadNonce) {
        EmbedServers.buildEmbedUrl(currentMedia, selectedServer, season, episode)
    }

    val seasons = remember(currentMedia) {
        currentMedia.seasons.ifEmpty {
            listOf(SeasonInfo(1, "Season 1", currentMedia.totalEpisodes ?: 12))
        }
    }
    val currentSeasonObj = seasons.firstOrNull { it.seasonNumber == season } ?: seasons.first()
    val episodeCount = currentSeasonObj.episodeCount.coerceAtLeast(1)

    fun changeEpisode(next: Int) {
        if (next < 1 || next > episodeCount) return
        episode = next
        loggedConfirm = false
        onUpdateProgress(currentMedia.id, next, season)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = currentMedia.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (currentMedia.isEpisodic) {
                        Text(
                            text = "Season $season · Episode $episode",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (embedUrl != null) {
                    IconButton(onClick = { expandedPlayer = !expandedPlayer }) {
                        Icon(
                            if (expandedPlayer) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                            contentDescription = if (expandedPlayer) "Shrink player" else "Expand player",
                        )
                    }
                    IconButton(onClick = { reloadNonce++ }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "Reload player")
                    }
                    IconButton(onClick = {
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(embedUrl)))
                        }
                    }) {
                        Icon(Icons.Outlined.OpenInBrowser, contentDescription = "Open in browser")
                    }
                }
            }

            // Video WebView Viewport (16:9, or tall when expanded so site prompts can scroll)
            Box(
                modifier = (if (expandedPlayer) {
                    Modifier.fillMaxWidth().weight(1f)
                } else {
                    Modifier.fillMaxWidth().aspectRatio(16f / 9f)
                }).background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                if (loadingDetails && embedUrl == null) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                        Spacer(Modifier.height(8.dp))
                        Text("Finding a source...", color = Color.White, style = MaterialTheme.typography.bodySmall)
                    }
                } else if (embedUrl != null) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                setBackgroundColor(AndroidColor.BLACK)
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                )
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    mediaPlaybackRequiresUserGesture = false
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                    mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                    setSupportMultipleWindows(true)
                                    javaScriptCanOpenWindowsAutomatically = true
                                    userAgentString = WebSettings.getDefaultUserAgent(ctx).replace("; wv", "")
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                        val uri = request?.url ?: return false
                                        val scheme = uri.scheme?.lowercase().orEmpty()
                                        if (scheme != "http" && scheme != "https") return true
                                        val target = uri.toString()
                                        // Only block known ad hosts. Same-site and player-host
                                        // links (such as Catflix Continue) must stay usable.
                                        return EmbedServers.isLikelyAdUrl(target)
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        if (url != null && EmbedServers.isLikelyAdUrl(url)) view?.stopLoading()
                                    }
                                }
                                webChromeClient = object : WebChromeClient() {
                                    override fun onCreateWindow(
                                        view: WebView?,
                                        isDialog: Boolean,
                                        isUserGesture: Boolean,
                                        resultMsg: Message?,
                                    ): Boolean {
                                        if (!isUserGesture || resultMsg == null) return false
                                        val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                                        val hostContext = view?.context ?: return false
                                        val popup = WebView(hostContext)
                                        var handled = false
                                        fun openInMain(target: String?) {
                                            if (handled || target.isNullOrBlank()) return
                                            handled = true
                                            val uri = Uri.parse(target)
                                            val scheme = uri.scheme?.lowercase().orEmpty()
                                            if ((scheme == "http" || scheme == "https") && !EmbedServers.isLikelyAdUrl(target)) {
                                                view?.loadUrl(target)
                                            }
                                            popup.destroy()
                                        }
                                        popup.webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(popupView: WebView?, request: WebResourceRequest?): Boolean {
                                                openInMain(request?.url?.toString())
                                                return true
                                            }
                                            override fun onPageStarted(popupView: WebView?, url: String?, favicon: Bitmap?) {
                                                if (!url.isNullOrBlank() && url != "about:blank") openInMain(url)
                                            }
                                        }
                                        transport.webView = popup
                                        resultMsg.sendToTarget()
                                        return true
                                    }

                                    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                        if (view == null) return
                                        customViewCallback?.onCustomViewHidden()
                                        customView = view
                                        customViewCallback = callback
                                        activity?.let { act ->
                                            act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                            val controller = WindowCompat.getInsetsController(act.window, act.window.decorView)
                                            controller.systemBarsBehavior =
                                                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                                            controller.hide(WindowInsetsCompat.Type.systemBars())
                                        }
                                    }

                                    override fun onHideCustomView() {
                                        exitCustomFullscreen()
                                    }
                                }
                                webViewRef = this
                            }
                        },
                        update = { wv ->
                            val tagKey = "$embedUrl#$reloadNonce"
                            if (wv.tag != tagKey) {
                                wv.tag = tagKey
                                wv.loadUrl(embedUrl)
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(
                        text = "No streaming source available for this title yet.",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }

            // Player Controls & Server Switcher
            if (!expandedPlayer) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Health Warning if all probed servers failed
                val health = sourceHealth
                if (health != null && health.isNotEmpty() && health.values.all { !it }) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Amber500.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, Amber500.copy(alpha = 0.4f)),
                    ) {
                        Text(
                            text = "Sources appear blocked on this Wi-Fi/carrier DNS. Try enabling Private DNS (1dot1dot1dot1.cloudflare-dns.com or dns.google) or open in browser.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Amber500,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                } else if (health == null && !currentMedia.tmdbId.isNullOrBlank()) {
                    Text(
                        text = "Checking playable sources...",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // Episode & Mark Watched controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (currentMedia.isEpisodic) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { changeEpisode(episode - 1) },
                                    enabled = episode > 1,
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(Icons.Outlined.ChevronLeft, contentDescription = "Previous episode")
                                }
                                Text(
                                    text = "Ep $episode / $episodeCount",
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp),
                                )
                                IconButton(
                                    onClick = { changeEpisode(episode + 1) },
                                    enabled = episode < episodeCount,
                                    modifier = Modifier.size(36.dp),
                                ) {
                                    Icon(Icons.Outlined.ChevronRight, contentDescription = "Next episode")
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }

                    Button(
                        onClick = {
                            loggedConfirm = true
                            onUpdateProgress(currentMedia.id, episode, season)
                        },
                    ) {
                        Icon(
                            Icons.Outlined.CheckCircle,
                            contentDescription = null,
                            tint = if (loggedConfirm) Emerald500 else MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (loggedConfirm) "Logged" else "Mark Watched")
                    }
                }

                // Seasons quick selector
                if (currentMedia.isEpisodic && seasons.size > 1) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Season", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(seasons) { s ->
                                FilterChip(
                                    selected = s.seasonNumber == season,
                                    onClick = {
                                        season = s.seasonNumber
                                        episode = 1
                                        loggedConfirm = false
                                    },
                                    label = { Text("${s.name} (${s.episodeCount})") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                    ),
                                )
                            }
                        }
                    }
                }

                // Servers
                HorizontalDivider(color = MaterialTheme.colorScheme.outline)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Streaming Sources", style = MaterialTheme.typography.titleMedium)
                        if (visibleServers.size > 1) {
                            OutlinedButton(
                                onClick = {
                                    val idx = visibleServers.indexOfFirst { it.id == selectedServer }
                                    val next = visibleServers[(idx + 1) % visibleServers.size]
                                    chosenServer = next.id
                                },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            ) {
                                Icon(Icons.Outlined.Sync, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Next Source", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(visibleServers, key = { it.id }) { srv ->
                            val selected = srv.id == selectedServer
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                                modifier = Modifier.clickable { chosenServer = srv.id },
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    Text(
                                        text = srv.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = srv.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            }
        }

        // Fullscreen Video Overlay
        customView?.let { fsView ->
            AndroidView(
                factory = { ctx ->
                    FrameLayout(ctx).apply {
                        setBackgroundColor(AndroidColor.BLACK)
                        (fsView.parent as? ViewGroup)?.removeView(fsView)
                        addView(
                            fsView,
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            ),
                        )
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
