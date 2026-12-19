package com.eclipsestream.mobile.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eclipsestream.mobile.EclipseApp
import com.eclipsestream.mobile.model.MediaItem
import com.eclipsestream.mobile.model.ReviewItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Internet reviews (TMDB / AniList) plus community reviews from the central server.
 * Community reviews refresh every 45 s while this screen is open.
 */
@Composable
fun ReviewsSection(
    media: MediaItem,
    centralUrl: String,
    memberId: String,
    memberName: String,
) {
    val app = LocalContext.current.applicationContext as EclipseApp
    val scope = rememberCoroutineScope()

    var internet by remember(media.id) { mutableStateOf<List<ReviewItem>>(emptyList()) }
    var community by remember(media.id) { mutableStateOf<List<ReviewItem>>(emptyList()) }
    var loading by remember(media.id) { mutableStateOf(true) }
    var message by remember(media.id) { mutableStateOf("") }
    var submitting by remember(media.id) { mutableStateOf(false) }
    var rating by remember(media.id) { mutableIntStateOf(8) }
    var title by remember(media.id) { mutableStateOf("") }
    var body by remember(media.id) { mutableStateOf("") }

    fun refreshCommunity() {
        if (centralUrl.isBlank()) return
        scope.launch {
            val list = runCatching { app.centralClient.fetchReviews(centralUrl, media.id) }.getOrDefault(emptyList())
            community = list
        }
    }

    LaunchedEffect(media.id, centralUrl) {
        loading = true
        internet = withContext(Dispatchers.IO) {
            runCatching { app.repository.fetchExternalReviews(media) }.getOrDefault(emptyList())
        }
        if (centralUrl.isNotBlank()) {
            community = runCatching { app.centralClient.fetchReviews(centralUrl, media.id) }.getOrDefault(emptyList())
        }
        loading = false
    }

    LaunchedEffect(media.id, centralUrl) {
        if (centralUrl.isBlank()) return@LaunchedEffect
        while (true) {
            delay(45_000)
            val list = runCatching { app.centralClient.fetchReviews(centralUrl, media.id) }.getOrDefault(emptyList())
            if (list != community) community = list
        }
    }

    Column(modifier = Modifier.padding(top = 18.dp)) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outline)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Reviews", style = MaterialTheme.typography.titleMedium)
            if (loading) CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        }

        val all = internet + community
        if (all.isEmpty() && !loading) {
            Text(
                text = "No reviews yet. Be the first to review this title.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        } else if (all.isNotEmpty()) {
            LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(all.take(20)) { review ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                        modifier = Modifier.width(268.dp),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = review.author,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (review.rating > 0) {
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "★ ${review.rating}/10",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            Text(
                                text = review.sourceLabel + if (review.mine) " · yours" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (review.title.isNotBlank()) {
                                Spacer(Modifier.size(4.dp))
                                Text(review.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                            }
                            Spacer(Modifier.size(4.dp))
                            Text(
                                text = review.body.take(320),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 5,
                            )
                        }
                    }
                }
            }
        }

        // Write or update your review
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Your review", style = MaterialTheme.typography.titleSmall)
            if (centralUrl.isBlank()) {
                Text(
                    text = "Set the Central Server URL in the Sync tab to post a review. Internet reviews still show above.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items((10 downTo 1).toList()) { value ->
                        FilterChip(
                            selected = rating == value,
                            onClick = { rating = value },
                            label = { Text("★ $value") },
                        )
                    }
                }
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(120) },
                    label = { Text("Headline (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it.take(2000) },
                    label = { Text("What did you think?") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(
                        enabled = !submitting && body.isNotBlank(),
                        onClick = {
                            submitting = true
                            message = ""
                            scope.launch {
                                val result = app.centralClient.submitReview(
                                    baseUrl = centralUrl,
                                    mediaId = media.id,
                                    mediaTitle = media.title,
                                    mediaCategory = media.category,
                                    authorId = memberId,
                                    authorName = memberName,
                                    rating = rating,
                                    title = title.trim(),
                                    body = body.trim(),
                                )
                                submitting = false
                                result
                                    .onSuccess {
                                        community = it
                                        body = ""
                                        title = ""
                                        message = "Review saved."
                                    }
                                    .onFailure { message = it.message ?: "Could not save review" }
                            }
                        },
                    ) { Text(if (submitting) "Saving..." else "Post / Update") }
                    Spacer(Modifier.width(10.dp))
                    OutlinedButton(onClick = { refreshCommunity() }) { Text("Refresh") }
                }
                if (message.isNotBlank()) {
                    Text(message, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
