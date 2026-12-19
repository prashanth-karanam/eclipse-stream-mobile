package com.eclipsestream.mobile.model

/** One review, from the central server or from TMDB / AniList. */
data class ReviewItem(
    val id: String,
    val sourceLabel: String,
    val author: String,
    val rating: Int = 0, // 0 = no score, else 1..10
    val title: String = "",
    val body: String = "",
    val updatedAt: String = "",
    val mine: Boolean = false,
)

/** Result of an update check. Only returned when a newer build exists. */
data class UpdateInfo(
    val versionName: String,
    val versionCode: Int,
    val downloadUrl: String,
    val releaseNotes: String = "",
    val source: String = "GitHub",
)
