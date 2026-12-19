package com.eclipsestream.mobile

import com.eclipsestream.mobile.data.EclipseLogic
import com.eclipsestream.mobile.model.ImageUrlHelper
import com.eclipsestream.mobile.model.MediaItem
import com.eclipsestream.mobile.model.SeasonInfo
import com.eclipsestream.mobile.model.WatchStatus
import com.eclipsestream.mobile.model.WatchlistItem
import com.eclipsestream.mobile.network.EmbedServers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EclipseLogicTest {
    private fun sampleSeries(seasons: List<SeasonInfo> = emptyList(), totalEp: Int? = null) = MediaItem(
        id = "tmdb-tv-100",
        source = "tmdb-tv",
        sourceId = "100",
        title = "Sample Series",
        category = "series",
        poster = "https://image.tmdb.org/t/p/w500/p.jpg",
        type = "tv",
        tmdbId = "100",
        totalEpisodes = totalEp,
        seasons = seasons,
    )

    @Test
    fun knownTotalSumsSeasonsAndPreventsFakeOneOfOneCompletion() {
        val unknown = sampleSeries()
        assertEquals(0, EclipseLogic.getKnownTotal(unknown))

        val brokenItem = WatchlistItem(
            mediaId = unknown.id,
            media = unknown,
            status = WatchStatus.COMPLETED,
            progress = 1,
            total = 1,
            lastWatched = "2026-12-01T10:00:00Z",
        )
        val fixed = EclipseLogic.normaliseWatchItem(brokenItem)
        assertEquals(WatchStatus.WATCHING, fixed.status)

        val withSeasons = sampleSeries(
            seasons = listOf(SeasonInfo(1, "S1", 10), SeasonInfo(2, "S2", 12)),
        )
        assertEquals(22, EclipseLogic.getKnownTotal(withSeasons))
    }

    @Test
    fun mergeWatchlistsKeepsNewerTimestamp() {
        val m = sampleSeries(totalEp = 12)
        val older = WatchlistItem(
            mediaId = m.id,
            media = m,
            status = WatchStatus.WATCHING,
            progress = 2,
            total = 12,
            lastWatched = "2026-12-01T10:00:00Z",
        )
        val newer = older.copy(progress = 7, lastWatched = "2026-12-05T10:00:00Z")
        val merged = EclipseLogic.mergeWatchlists(listOf(older), listOf(newer))
        assertEquals(1, merged.size)
        assertEquals(7, merged.first().progress)
    }

    @Test
    fun syncCodeValidationAndGenerationWork() {
        val code = EclipseLogic.makeSyncCode()
        assertEquals(8, code.length)
        assertTrue(EclipseLogic.isValidSyncCode(code))
        assertFalse(EclipseLogic.isValidSyncCode("ab"))
        assertFalse(EclipseLogic.isValidSyncCode("bad code!"))
    }

    @Test
    fun imageProxyRoundTripMatchesServerFormat() {
        val raw = "https://uploads.mangadex.org/covers/abc/cover.512.jpg"
        val proxied = ImageUrlHelper.toWebProxyIfNeeded(raw)
        assertTrue(proxied.startsWith("/api/img?url="))
        assertEquals(raw, ImageUrlHelper.unwrapProxyUrl(proxied))
    }

    @Test
    fun embedServersRankAndBuildUrlsProperly() {
        val anime = MediaItem(
            id = "anilist-anime-21",
            source = "anilist-anime",
            sourceId = "21",
            malId = "21",
            tmdbId = "37854",
            title = "One Piece",
            category = "anime",
            poster = "https://s4.anilist.co/file/onepiece.jpg",
            type = "tv",
        )
        val servers = EmbedServers.getAvailableServersForMedia(anime)
        assertTrue(servers.isNotEmpty())
        assertEquals("vidlink", servers.first().id)
        val url = EmbedServers.buildEmbedUrl(anime, "vidlink", season = 1, episode = 5)
        assertNotNull(url)
        assertTrue(url!!.contains("https://vidlink.pro/tv/37854/1/5"))
        assertTrue(EmbedServers.isLikelyAdUrl("https://cdn.adsterra.com/pop"))
        assertFalse(EmbedServers.isLikelyAdUrl("https://vidlink.pro/tv/37854/1/5"))
    }
}
