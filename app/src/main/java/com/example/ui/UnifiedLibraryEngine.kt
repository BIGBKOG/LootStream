package com.example.ui

import com.example.data.model.HostServerConfig
import com.example.data.model.MediaItem
import com.example.data.model.MediaSourceType
import com.example.data.model.MediaType
import com.example.data.model.WatchStatus
import java.util.Locale

data class UnifiedMediaSource(
    val item: MediaItem,
    val serverId: String,
    val serverName: String,
    val isDirectHost: Boolean,
    val routeLabel: String,
    val isOnline: Boolean,
    val codecBadge: String,
    val fileSizeBytes: Long
)

data class UnifiedLibraryResult(
    val items: List<MediaItem> = emptyList(),
    val sourcesByItemId: Map<String, List<UnifiedMediaSource>> = emptyMap(),
    val combinedHostCount: Int = 0,
    val connectedHostNames: List<String> = emptyList(),
    val federatedHostNames: List<String> = emptyList()
)

object UnifiedLibraryEngine {

    internal fun isTailscaleAddress(url: String): Boolean {
        val clean = url.trim().lowercase(Locale.US)
        if (clean.isBlank()) return false
        val host = clean.substringAfter("://", clean).substringBefore('/').substringBefore(':')
        if (host.endsWith(".ts.net")) return true
        val parts = host.split('.')
        if (parts.size == 4) {
            val first = parts[0].toIntOrNull()
            val second = parts[1].toIntOrNull()
            if (first == 100 && second != null && second in 64..127) {
                return true
            }
        }
        return false
    }

    private fun normalizeTitleKey(raw: String): String {
        return raw.lowercase(Locale.US)
            .replace(Regex("""\[[^\]]*]|\([^)]*\)"""), " ")
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()
    }

    internal fun buildDedupeKey(item: MediaItem): String {
        if (item.sourceType != MediaSourceType.PC_HOST) {
            return "nonhost::${item.id}"
        }
        val cleanTitle = normalizeTitleKey(item.title)
        return when (item.mediaType) {
            MediaType.MOVIE -> {
                val imdb = item.imdbId.trim().lowercase(Locale.US)
                if (imdb.isNotBlank()) {
                    "movie::imdb::$imdb"
                } else {
                    "movie::$cleanTitle::${item.releaseYear ?: 0}"
                }
            }
            MediaType.EPISODE -> {
                val seriesRaw = item.seriesName?.takeIf { it.isNotBlank() }
                    ?: item.subtitle.substringBefore('•').trim()
                val seriesKey = normalizeTitleKey(seriesRaw)
                val s = item.seasonNumber
                val e = item.episodeNumber
                if (s != null && e != null) {
                    "ep::$seriesKey::s${s}e$e"
                } else {
                    "ep::$seriesKey::$cleanTitle"
                }
            }
            MediaType.SERIES -> "series::${normalizeTitleKey(item.seriesName ?: item.title)}"
            MediaType.GAME -> "game::${item.codecBadge.trim().lowercase(Locale.US)}::$cleanTitle"
            MediaType.AUDIO -> "audio::${normalizeTitleKey(item.subtitle)}::$cleanTitle"
            else -> "video::$cleanTitle::${(item.durationMs / 5_000L)}"
        }
    }

    private fun sourcePreferenceScore(source: UnifiedMediaSource): Long {
        val item = source.item
        var score = 0L
        if (item.isDownloadedOffline) score += 1_000_000L
        if (source.isDirectHost) score += 100_000L
        if (source.isOnline) score += 20_000L
        if (item.playbackPositionMs > 5_000L || item.watchStatus != WatchStatus.UNWATCHED) score += 5_000L
        if (item.metadataFetchedAt > 0L) score += 1_500L
        if (item.overview.isNotBlank()) score += 500L
        if (item.posterUrl.isNotBlank()) score += 400L
        if (item.hasSubtitles) score += 300L
        if (item.fileSizeBytes > 0L) {
            score += (item.fileSizeBytes / (100L * 1024L * 1024L)).coerceAtMost(250L)
        }
        return score
    }

    fun unify(
        items: List<MediaItem>,
        servers: List<HostServerConfig>,
        serverOnlineStatus: Map<String, Boolean>,
        unifyEnabled: Boolean = true,
        dedupeDuplicates: Boolean = true
    ): UnifiedLibraryResult {
        val activeServers = servers.filter { it.isActive }
        val serverById = servers.associateBy { it.id }
        val activeServerIds = activeServers.map { it.id }.toSet()

        // Never double-show federated peer items whose origin host is already directly connected,
        // and hide federated peer items altogether when Unified Library is turned off.
        val scopedItems = items.filter { item ->
            if (!item.isFederatedPeer) {
                true
            } else if (!unifyEnabled) {
                false
            } else {
                val originId = item.originServerId.trim()
                originId.isBlank() || originId !in activeServerIds
            }
        }

        val itemToSource = scopedItems.map { item ->
            val parentServer = item.serverId?.let { serverById[it] }
            val effectiveServerId = when {
                item.originServerId.isNotBlank() -> item.originServerId
                !item.serverId.isNullOrBlank() -> item.serverId
                else -> item.sourceType.name
            }
            val effectiveServerName = when {
                item.originServerName.isNotBlank() -> item.originServerName
                parentServer != null -> parentServer.name
                item.sourceType == MediaSourceType.LOCAL -> "This Device"
                item.sourceType == MediaSourceType.STREAM_URL -> "Stream URL"
                else -> item.subtitle.ifBlank { "Host" }
            }
            val isDirect = !item.isFederatedPeer &&
                (item.sourceType != MediaSourceType.PC_HOST || effectiveServerId in activeServerIds)
            val isOnline = when {
                item.sourceType != MediaSourceType.PC_HOST -> true
                item.isFederatedPeer -> serverOnlineStatus[item.serverId] ?: true
                else -> serverOnlineStatus[effectiveServerId] ?: (parentServer?.isActive == true)
            }
            val routeLabel = when {
                item.sourceType == MediaSourceType.LOCAL -> "Device"
                item.sourceType == MediaSourceType.STREAM_URL -> "Stream URL"
                item.isFederatedPeer -> {
                    val viaName = parentServer?.name?.ifBlank { "Peer" } ?: "Peer"
                    "Via $viaName"
                }
                isTailscaleAddress(item.streamUrl) ||
                    (parentServer != null && isTailscaleAddress(parentServer.serverUrl)) -> "Tailscale"
                else -> "Wi-Fi LAN"
            }
            val resolvedItem = if (item.sourceType == MediaSourceType.PC_HOST && item.originServerName.isBlank()) {
                item.copy(
                    originServerId = effectiveServerId,
                    originServerName = effectiveServerName,
                    originItemId = item.originItemId.ifBlank { item.remoteItemId.orEmpty() }
                )
            } else {
                item
            }
            UnifiedMediaSource(
                item = resolvedItem,
                serverId = effectiveServerId,
                serverName = effectiveServerName,
                isDirectHost = isDirect,
                routeLabel = routeLabel,
                isOnline = isOnline,
                codecBadge = resolvedItem.codecBadge,
                fileSizeBytes = resolvedItem.fileSizeBytes
            )
        }

        val sourcesByItemId = LinkedHashMap<String, List<UnifiedMediaSource>>()
        val resultItems: List<MediaItem>

        if (!unifyEnabled || !dedupeDuplicates) {
            resultItems = itemToSource.map { src ->
                sourcesByItemId[src.item.id] = listOf(src)
                src.item
            }
        } else {
            val grouped = LinkedHashMap<String, MutableList<UnifiedMediaSource>>()
            for (src in itemToSource) {
                val key = buildDedupeKey(src.item)
                grouped.getOrPut(key) { mutableListOf() }.add(src)
            }
            resultItems = grouped.values.map { group ->
                val sortedSources = group
                    .distinctBy { "${it.serverId}::${it.item.id}" }
                    .sortedByDescending { sourcePreferenceScore(it) }
                val primary = sortedSources.first().item
                val mergedItem = if (sortedSources.size == 1) {
                    primary
                } else {
                    val siblings = sortedSources.map { it.item }
                    primary.copy(
                        posterUrl = primary.posterUrl.ifBlank { siblings.firstOrNull { it.posterUrl.isNotBlank() }?.posterUrl.orEmpty() },
                        backdropUrl = primary.backdropUrl.ifBlank { siblings.firstOrNull { it.backdropUrl.isNotBlank() }?.backdropUrl.orEmpty() },
                        overview = primary.overview.ifBlank { siblings.firstOrNull { it.overview.isNotBlank() }?.overview.orEmpty() },
                        releaseYear = primary.releaseYear ?: siblings.firstNotNullOfOrNull { it.releaseYear },
                        communityRating = primary.communityRating ?: siblings.firstNotNullOfOrNull { it.communityRating },
                        genres = primary.genres.ifEmpty { siblings.firstOrNull { it.genres.isNotEmpty() }?.genres.orEmpty() },
                        cast = primary.cast.ifEmpty { siblings.firstOrNull { it.cast.isNotEmpty() }?.cast.orEmpty() },
                        director = primary.director.ifBlank { siblings.firstOrNull { it.director.isNotBlank() }?.director.orEmpty() },
                        imdbId = primary.imdbId.ifBlank { siblings.firstOrNull { it.imdbId.isNotBlank() }?.imdbId.orEmpty() },
                        contentRating = primary.contentRating.ifBlank { siblings.firstOrNull { it.contentRating.isNotBlank() }?.contentRating.orEmpty() },
                        subtitleUrl = primary.subtitleUrl.ifBlank { siblings.firstOrNull { it.subtitleUrl.isNotBlank() }?.subtitleUrl.orEmpty() },
                        isFavorite = siblings.any { it.isFavorite },
                        isWatchlist = siblings.any { it.isWatchlist },
                        playCount = siblings.maxOf { it.playCount },
                        lastPlayedAt = siblings.maxOf { it.lastPlayedAt }
                    )
                }
                for (src in sortedSources) {
                    sourcesByItemId[src.item.id] = sortedSources
                }
                sourcesByItemId[mergedItem.id] = sortedSources
                mergedItem
            }
        }

        val connectedHostNames = activeServers.map { it.name }.distinct()
        val federatedHostNames = scopedItems
            .filter { it.isFederatedPeer && it.originServerName.isNotBlank() }
            .map { it.originServerName.trim() }
            .filter { name -> connectedHostNames.none { it.equals(name, ignoreCase = true) } }
            .distinct()
        val combinedHostIds = buildSet {
            addAll(activeServerIds)
            if (unifyEnabled) {
                scopedItems.filter { it.sourceType == MediaSourceType.PC_HOST }
                    .forEach { item ->
                        val oid = item.originServerId.ifBlank { item.serverId.orEmpty() }.trim()
                        if (oid.isNotEmpty()) add(oid)
                    }
            }
        }

        return UnifiedLibraryResult(
            items = resultItems,
            sourcesByItemId = sourcesByItemId,
            combinedHostCount = combinedHostIds.size,
            connectedHostNames = connectedHostNames,
            federatedHostNames = federatedHostNames
        )
    }
}
