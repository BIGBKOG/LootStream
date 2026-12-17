package com.example.ui

import com.example.data.model.HostServerConfig
import com.example.data.model.MediaItem
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.data.model.WatchStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedLibraryEngineTest {

    private fun lanHost(id: String = "host-lan", name: String = "Living Room PC") = HostServerConfig(
        id = id,
        name = name,
        serverUrl = "http://192.168.1.25:8765",
        isActive = true
    )

    private fun tailscaleHost(id: String = "host-ts", name: String = "Office Linux") = HostServerConfig(
        id = id,
        name = name,
        serverUrl = "http://100.88.42.19:8765",
        remoteUrl = "http://100.88.42.19:8765",
        isActive = true
    )

    @Test
    fun `combines distinct items from LAN and Tailscale hosts into one unified library`() {
        val hostA = lanHost()
        val hostB = tailscaleHost()
        val itemA = MediaItem(
            id = "a-1",
            title = "Blade Runner 2049",
            mediaType = MediaType.MOVIE,
            sourceType = MediaSourceType.PC_HOST,
            streamUrl = "http://192.168.1.25:8765/api/stream/1",
            serverId = hostA.id,
            releaseYear = 2017
        )
        val itemB = MediaItem(
            id = "b-1",
            title = "Ex Machina",
            mediaType = MediaType.MOVIE,
            sourceType = MediaSourceType.PC_HOST,
            streamUrl = "http://100.88.42.19:8765/api/stream/2",
            serverId = hostB.id,
            releaseYear = 2014
        )

        val result = UnifiedLibraryEngine.unify(
            items = listOf(itemA, itemB),
            servers = listOf(hostA, hostB),
            serverOnlineStatus = mapOf(hostA.id to true, hostB.id to true),
            unifyEnabled = true,
            dedupeDuplicates = true
        )

        assertEquals(2, result.combinedHostCount)
        assertEquals(2, result.items.size)
        assertEquals("Wi-Fi LAN", result.sourcesByItemId["a-1"]?.single()?.routeLabel)
        assertEquals("Tailscale", result.sourcesByItemId["b-1"]?.single()?.routeLabel)
        assertEquals(listOf("Living Room PC", "Office Linux"), result.connectedHostNames)
    }

    @Test
    fun `drops redundant federated peer copies when origin host is already connected`() {
        val hostA = lanHost()
        val hostB = tailscaleHost()
        val directB = MediaItem(
            id = "b-direct",
            title = "The Matrix",
            mediaType = MediaType.MOVIE,
            sourceType = MediaSourceType.PC_HOST,
            streamUrl = "http://100.88.42.19:8765/api/stream/m1",
            serverId = hostB.id,
            remoteItemId = "m1",
            releaseYear = 1999
        )
        val federatedBviaA = MediaItem(
            id = "a-fed-m1",
            title = "The Matrix",
            mediaType = MediaType.MOVIE,
            sourceType = MediaSourceType.PC_HOST,
            streamUrl = "http://192.168.1.25:8765/api/peer/host-ts/stream/m1",
            serverId = hostA.id,
            remoteItemId = "fed:host-ts:m1",
            originServerId = hostB.id,
            originServerName = hostB.name,
            originItemId = "m1",
            isFederatedPeer = true,
            releaseYear = 1999
        )

        val result = UnifiedLibraryEngine.unify(
            items = listOf(directB, federatedBviaA),
            servers = listOf(hostA, hostB),
            serverOnlineStatus = mapOf(hostA.id to true, hostB.id to true),
            unifyEnabled = true,
            dedupeDuplicates = true
        )

        assertEquals(1, result.items.size)
        assertEquals("b-direct", result.items.single().id)
        val sources = result.sourcesByItemId["b-direct"].orEmpty()
        assertEquals(1, sources.size)
        assertTrue(sources.single().isDirectHost)
    }

    @Test
    fun `deduplicates identical movies and episodes across hosts and merges metadata`() {
        val hostA = lanHost()
        val hostB = tailscaleHost()
        val movieOnlineA = MediaItem(
            id = "a-dune",
            title = "Dune (2021) [4K]",
            mediaType = MediaType.MOVIE,
            sourceType = MediaSourceType.PC_HOST,
            streamUrl = "http://192.168.1.25:8765/api/stream/d1",
            serverId = hostA.id,
            imdbId = "tt1160419",
            releaseYear = 2021,
            codecBadge = "HEVC",
            fileSizeBytes = 8_000_000_000L
        )
        val movieOfflineB = MediaItem(
            id = "b-dune",
            title = "Dune",
            mediaType = MediaType.MOVIE,
            sourceType = MediaSourceType.PC_HOST,
            streamUrl = "http://100.88.42.19:8765/api/stream/d2",
            serverId = hostB.id,
            imdbId = "tt1160419",
            releaseYear = 2021,
            posterUrl = "http://100.88.42.19:8765/api/artwork/d2",
            overview = "Feature adaptation of Frank Herbert's sci-fi novel.",
            isFavorite = true,
            codecBadge = "AV1"
        )

        val epA = MediaItem(
            id = "a-ep1",
            title = "Pilot",
            seriesName = "Severance",
            seasonNumber = 1,
            episodeNumber = 1,
            mediaType = MediaType.EPISODE,
            sourceType = MediaSourceType.PC_HOST,
            streamUrl = "http://192.168.1.25:8765/api/stream/e1",
            serverId = hostA.id,
            watchStatus = WatchStatus.WATCHED,
            playCount = 1
        )
        val epB = MediaItem(
            id = "b-ep1",
            title = "Good News About Hell",
            seriesName = "Severance",
            seasonNumber = 1,
            episodeNumber = 1,
            mediaType = MediaType.EPISODE,
            sourceType = MediaSourceType.PC_HOST,
            streamUrl = "http://100.88.42.19:8765/api/stream/e2",
            serverId = hostB.id
        )

        val result = UnifiedLibraryEngine.unify(
            items = listOf(movieOnlineA, movieOfflineB, epA, epB),
            servers = listOf(hostA, hostB),
            serverOnlineStatus = mapOf(hostA.id to true, hostB.id to false),
            unifyEnabled = true,
            dedupeDuplicates = true
        )

        assertEquals(2, result.items.size)
        val dune = result.items.first { it.mediaType == MediaType.MOVIE }
        // Online Host A outranks offline Host B as primary, while merging poster/overview/favorite from B
        assertEquals("a-dune", dune.id)
        assertEquals("http://100.88.42.19:8765/api/artwork/d2", dune.posterUrl)
        assertTrue(dune.overview.isNotBlank())
        assertTrue(dune.isFavorite)
        assertEquals(2, result.sourcesByItemId[dune.id]?.size)

        val ep = result.items.first { it.mediaType == MediaType.EPISODE }
        assertEquals("a-ep1", ep.id)
        assertEquals(2, result.sourcesByItemId[ep.id]?.size)
    }

    @Test
    fun `respects unifyEnabled and dedupeDuplicates flags`() {
        val hostA = lanHost()
        val hostB = tailscaleHost()
        val movieA = MediaItem(
            id = "a-m",
            title = "Inception",
            releaseYear = 2010,
            mediaType = MediaType.MOVIE,
            sourceType = MediaSourceType.PC_HOST,
            streamUrl = "http://192.168.1.25:8765/api/stream/1",
            serverId = hostA.id
        )
        val federatedRemoteMovie = MediaItem(
            id = "fed-c",
            title = "Interstellar",
            releaseYear = 2014,
            mediaType = MediaType.MOVIE,
            sourceType = MediaSourceType.PC_HOST,
            streamUrl = "http://192.168.1.25:8765/api/peer/host-c/stream/9",
            serverId = hostA.id,
            originServerId = "host-c",
            originServerName = "Remote Nas",
            originItemId = "9",
            isFederatedPeer = true
        )
        val movieB = movieA.copy(
            id = "b-m",
            streamUrl = "http://100.88.42.19:8765/api/stream/2",
            serverId = hostB.id
        )

        val noDedupe = UnifiedLibraryEngine.unify(
            items = listOf(movieA, movieB, federatedRemoteMovie),
            servers = listOf(hostA, hostB),
            serverOnlineStatus = mapOf(hostA.id to true, hostB.id to true),
            unifyEnabled = true,
            dedupeDuplicates = false
        )
        assertEquals(3, noDedupe.items.size)
        assertEquals(3, noDedupe.combinedHostCount)
        assertEquals(listOf("Remote Nas"), noDedupe.federatedHostNames)
        assertEquals(1, noDedupe.sourcesByItemId["a-m"]?.size)

        val unifyOff = UnifiedLibraryEngine.unify(
            items = listOf(movieA, movieB, federatedRemoteMovie),
            servers = listOf(hostA, hostB),
            serverOnlineStatus = mapOf(hostA.id to true, hostB.id to true),
            unifyEnabled = false,
            dedupeDuplicates = true
        )
        assertEquals(2, unifyOff.items.size)
        assertFalse(unifyOff.items.any { it.isFederatedPeer })
        assertEquals(2, unifyOff.combinedHostCount)
    }
}
