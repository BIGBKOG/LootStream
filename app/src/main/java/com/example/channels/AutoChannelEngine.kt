package com.example.channels

import com.example.data.model.ChannelGuideSnapshot
import com.example.data.model.ChannelProgramSlot
import com.example.data.model.ChannelScheduleMode
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.data.model.VirtualChannel
import com.example.ui.ShowGroupingEngine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.random.Random

object AutoChannelEngine {

    private val AUTO_ACCENT_PALETTE = listOf(
        "#00E5FF", // NeonCyan
        "#A855F7", // NeonPurple
        "#FBBF24", // NeonGold
        "#22C55E", // NeonGreen
        "#38BDF8", // SkyBlue
        "#EC4899", // Pink
        "#FB923C", // Coral
        "#14B8A6"  // Teal
    )

    fun isPlayableOnChannel(item: MediaItem): Boolean {
        if (item.isEmulatedGame || item.mediaType == MediaType.GAME) return false
        return item.streamUrl.isNotBlank() || item.offlineFilePath.isNotBlank()
    }

    fun effectiveDurationMs(item: MediaItem): Long {
        if (item.durationMs > 5_000L) return item.durationMs
        return when (item.mediaType) {
            MediaType.MOVIE -> 95L * 60_000L
            MediaType.EPISODE, MediaType.SERIES -> 32L * 60_000L
            MediaType.AUDIO -> 4L * 60_000L
            MediaType.LIVE_STREAM, MediaType.VIDEO, MediaType.ALL -> 45L * 60_000L
            MediaType.GAME -> 30L * 60_000L
        }
    }

    fun resolveLineup(
        channel: VirtualChannel,
        libraryItems: List<MediaItem>
    ): List<MediaItem> {
        val genreTokens = channel.genreFilter
            .split(",")
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotEmpty() }

        val candidates = libraryItems.filter { item ->
            if (!isPlayableOnChannel(item)) return@filter false
            if (channel.favoritesOnly && !item.isFavorite) return@filter false

            if (channel.mediaTypesFilter.isNotEmpty()) {
                val matchedType = channel.mediaTypesFilter.any { filterType ->
                    when (filterType) {
                        MediaType.ALL -> true
                        MediaType.SERIES -> item.mediaType == MediaType.SERIES || item.mediaType == MediaType.EPISODE
                        else -> item.mediaType == filterType
                    }
                }
                if (!matchedType) return@filter false
            }

            if (genreTokens.isNotEmpty()) {
                val itemGenres = item.genres.map { it.trim().lowercase(Locale.US) }
                val matchedGenre = genreTokens.any { token ->
                    itemGenres.any { g -> g == token || g.contains(token) }
                }
                if (!matchedGenre) return@filter false
            }
            true
        }

        if (candidates.isEmpty()) return emptyList()

        return when (channel.scheduleMode) {
            ChannelScheduleMode.CHRONOLOGICAL -> candidates.sortedWith(
                compareBy<MediaItem>(
                    { it.releaseYear ?: Int.MAX_VALUE },
                    { (it.seriesName ?: it.title).lowercase(Locale.US) },
                    { it.seasonNumber ?: 0 },
                    { it.episodeNumber ?: 0 },
                    { it.title.lowercase(Locale.US) },
                    { it.id }
                )
            )

            ChannelScheduleMode.RECENT_FIRST -> candidates.sortedWith(
                compareByDescending<MediaItem> { it.addedAt }
                    .thenBy { it.id }
            )

            ChannelScheduleMode.SHOW_MARATHON -> {
                val episodeItems = candidates.filter {
                    it.mediaType == MediaType.SERIES || it.mediaType == MediaType.EPISODE
                }
                val nonEpisodes = candidates.filter {
                    it.mediaType != MediaType.SERIES && it.mediaType != MediaType.EPISODE
                }.sortedBy { it.id }.shuffled(Random(channel.seed))

                val byShow = episodeItems.groupBy {
                    ShowGroupingEngine.normalizeShowKey(ShowGroupingEngine.resolveShowName(it))
                }
                val showKeys = byShow.keys.sorted().shuffled(Random(channel.seed))
                val orderedEpisodes = showKeys.flatMap { key ->
                    byShow[key].orEmpty().sortedWith(
                        compareBy<MediaItem>(
                            { it.seasonNumber ?: 1 },
                            { it.episodeNumber ?: Int.MAX_VALUE },
                            { it.title.lowercase(Locale.US) },
                            { it.id }
                        )
                    )
                }
                orderedEpisodes + nonEpisodes
            }

            ChannelScheduleMode.SHUFFLE -> candidates
                .sortedBy { it.id }
                .shuffled(Random(channel.seed))
        }
    }

    fun computeGuideSnapshot(
        channel: VirtualChannel,
        libraryItems: List<MediaItem>,
        nowMs: Long = System.currentTimeMillis(),
        lookaheadCount: Int = 4
    ): ChannelGuideSnapshot {
        val lineup = resolveLineup(channel, libraryItems)
        if (lineup.isEmpty()) {
            return ChannelGuideSnapshot(
                channel = channel,
                nowPlaying = null,
                upNext = null,
                upcomingSlots = emptyList(),
                totalProgramCount = 0,
                totalCycleDurationMs = 0L
            )
        }

        val durations = lineup.map { effectiveDurationMs(it).coerceAtLeast(10_000L) }
        val cycleMs = durations.sum().coerceAtLeast(10_000L)
        val rawDiff = nowMs - channel.epochMs
        val cyclePos = ((rawDiff % cycleMs) + cycleMs) % cycleMs

        var cursor = 0L
        var activeIdx = 0
        var offsetInSlot = 0L
        for (i in lineup.indices) {
            val dur = durations[i]
            if (cyclePos < cursor + dur || i == lineup.lastIndex) {
                activeIdx = i
                offsetInSlot = (cyclePos - cursor).coerceIn(0L, dur)
                break
            }
            cursor += dur
        }

        val activeDur = durations[activeIdx]
        val activeStartMs = nowMs - offsetInSlot
        val activeEndMs = activeStartMs + activeDur
        val nowSlot = ChannelProgramSlot(
            item = lineup[activeIdx],
            slotIndex = activeIdx,
            startTimeMs = activeStartMs,
            endTimeMs = activeEndMs,
            durationMs = activeDur,
            offsetInSlotMs = offsetInSlot
        )

        val upcoming = mutableListOf<ChannelProgramSlot>()
        val maxUpcoming = lookaheadCount.coerceAtMost(lineup.size.coerceAtLeast(1))
        var nextStart = activeEndMs
        for (step in 1..maxUpcoming) {
            val idx = (activeIdx + step) % lineup.size
            val dur = durations[idx]
            upcoming += ChannelProgramSlot(
                item = lineup[idx],
                slotIndex = idx,
                startTimeMs = nextStart,
                endTimeMs = nextStart + dur,
                durationMs = dur,
                offsetInSlotMs = 0L
            )
            nextStart += dur
        }

        return ChannelGuideSnapshot(
            channel = channel,
            nowPlaying = nowSlot,
            upNext = upcoming.firstOrNull(),
            upcomingSlots = upcoming,
            totalProgramCount = lineup.size,
            totalCycleDurationMs = cycleMs
        )
    }

    fun buildTuneQueue(
        channel: VirtualChannel,
        libraryItems: List<MediaItem>,
        nowMs: Long = System.currentTimeMillis(),
        maxQueueItems: Int = 40
    ): Pair<List<MediaItem>, Long> {
        val lineup = resolveLineup(channel, libraryItems)
        if (lineup.isEmpty()) return emptyList<MediaItem>() to 0L
        val snapshot = computeGuideSnapshot(channel, libraryItems, nowMs, lookaheadCount = 1)
        val nowSlot = snapshot.nowPlaying ?: return lineup.take(maxQueueItems) to 0L
        val startIdx = nowSlot.slotIndex.coerceIn(0, lineup.lastIndex)
        val count = lineup.size.coerceAtMost(maxQueueItems)
        val rotated = (0 until count).map { offset ->
            lineup[(startIdx + offset) % lineup.size]
        }
        val seekOffset = if (nowSlot.item.durationMs > 5_000L) {
            nowSlot.offsetInSlotMs.coerceIn(0L, (nowSlot.item.durationMs - 1_500L).coerceAtLeast(0L))
        } else {
            0L
        }
        return rotated to seekOffset
    }

    fun generateAutomaticChannels(
        items: List<MediaItem>,
        existingChannels: List<VirtualChannel>,
        nowMs: Long = System.currentTimeMillis(),
        forceRebuildAuto: Boolean = false,
        suppressedAutoIds: Set<String> = emptySet()
    ): List<VirtualChannel> {
        val playable = items.filter(::isPlayableOnChannel)
        if (playable.isEmpty()) {
            return existingChannels
        }

        val customChannels = existingChannels.filter { !it.isAutoGenerated }
        val keptAutoChannels = if (forceRebuildAuto) emptyList() else existingChannels.filter { it.isAutoGenerated }
        val existingAutoBySlug = keptAutoChannels.associateBy { it.autoSlug }
        val usedNumbers = (customChannels.map { it.channelNumber } + keptAutoChannels.map { it.channelNumber }).toMutableSet()

        fun allocateNumber(preferred: Int): Int {
            var candidate = preferred
            while (usedNumbers.contains(candidate)) {
                candidate++
            }
            usedNumbers.add(candidate)
            return candidate
        }

        fun makeSeed(slug: String): Long =
            abs(slug.hashCode().toLong() * 2654435761L) + 101L

        val templates = mutableListOf<VirtualChannel>()

        fun addTemplate(
            slug: String,
            preferredNumber: Int,
            name: String,
            tagline: String,
            accentHex: String,
            mode: ChannelScheduleMode,
            types: Set<MediaType> = emptySet(),
            genre: String = "",
            favoritesOnly: Boolean = false
        ) {
            val channelId = "auto_$slug"
            if (!forceRebuildAuto && suppressedAutoIds.contains(channelId)) return
            val prev = existingAutoBySlug[slug]
            val candidate = VirtualChannel(
                id = prev?.id ?: channelId,
                channelNumber = prev?.channelNumber ?: allocateNumber(preferredNumber),
                name = prev?.name ?: name,
                tagline = tagline,
                accentColorHex = prev?.accentColorHex ?: accentHex,
                scheduleMode = prev?.scheduleMode ?: mode,
                mediaTypesFilter = types,
                genreFilter = genre,
                favoritesOnly = favoritesOnly,
                seed = prev?.seed ?: makeSeed(slug),
                epochMs = prev?.epochMs ?: VirtualChannel.DEFAULT_BROADCAST_EPOCH_MS,
                isAutoGenerated = true,
                autoSlug = slug,
                isPinned = prev?.isPinned ?: false,
                createdAtMs = prev?.createdAtMs ?: nowMs,
                updatedAtMs = nowMs
            )
            if (resolveLineup(candidate, playable).isNotEmpty()) {
                templates += candidate
            }
        }

        val movies = playable.filter { it.mediaType == MediaType.MOVIE }
        val videos = playable.filter { it.mediaType == MediaType.VIDEO }
        val series = playable.filter { it.mediaType == MediaType.SERIES || it.mediaType == MediaType.EPISODE }
        val favorites = playable.filter { it.isFavorite }
        val audio = playable.filter { it.mediaType == MediaType.AUDIO }
        val liveStreams = playable.filter { it.mediaType == MediaType.LIVE_STREAM }

        if (movies.isNotEmpty()) {
            addTemplate(
                slug = "cinema",
                preferredNumber = 101,
                name = "LootStream Cinema",
                tagline = "24/7 feature films from your library",
                accentHex = "#00E5FF",
                mode = ChannelScheduleMode.SHUFFLE,
                types = setOf(MediaType.MOVIE)
            )
        } else if (videos.isNotEmpty()) {
            addTemplate(
                slug = "cinema_videos",
                preferredNumber = 101,
                name = "LootStream Theater",
                tagline = "Continuous video rotation",
                accentHex = "#00E5FF",
                mode = ChannelScheduleMode.SHUFFLE,
                types = setOf(MediaType.VIDEO)
            )
        }

        if (series.isNotEmpty()) {
            addTemplate(
                slug = "series_marathon",
                preferredNumber = 102,
                name = "24/7 Series Marathon",
                tagline = "Back-to-back episodes in show order",
                accentHex = "#A855F7",
                mode = ChannelScheduleMode.SHOW_MARATHON,
                types = setOf(MediaType.SERIES, MediaType.EPISODE)
            )
        }

        if (favorites.size >= 2) {
            addTemplate(
                slug = "favorites",
                preferredNumber = 103,
                name = "Favorites Network",
                tagline = "Your top-starred picks on endless loop",
                accentHex = "#FBBF24",
                mode = ChannelScheduleMode.SHUFFLE,
                favoritesOnly = true
            )
        }

        if (playable.size >= 3) {
            addTemplate(
                slug = "freshly_added",
                preferredNumber = 104,
                name = "Freshly Added TV",
                tagline = "Latest arrivals on continuous broadcast",
                accentHex = "#22C55E",
                mode = ChannelScheduleMode.RECENT_FIRST
            )
        }

        // Dynamic genre channels from the user's real tags
        val genreBuckets = linkedMapOf<String, MutableList<MediaItem>>()
        for (item in playable) {
            for (rawGenre in item.genres) {
                val cleaned = rawGenre.trim()
                if (cleaned.length < 2) continue
                val key = cleaned.lowercase(Locale.US)
                genreBuckets.getOrPut(key) { mutableListOf() }.add(item)
            }
        }

        val minGenreItems = if (playable.size >= 8) 2 else 1
        val topGenres = genreBuckets.entries
            .filter { it.value.distinctBy { item -> item.id }.size >= minGenreItems }
            .sortedWith(
                compareByDescending<Map.Entry<String, MutableList<MediaItem>>> {
                    it.value.distinctBy { item -> item.id }.size
                }.thenBy { it.key }
            )
            .take(6)

        var nextGenreNumber = 105
        topGenres.forEachIndexed { idx, entry ->
            val rawLabel = entry.value.firstOrNull()?.genres?.firstOrNull {
                it.trim().equals(entry.key, ignoreCase = true)
            }?.trim() ?: entry.key.replaceFirstChar { it.titlecase(Locale.US) }
            val channelTitle = formatGenreChannelTitle(rawLabel)
            val slug = "genre_${entry.key.replace(Regex("[^a-z0-9]+"), "_").trim('_')}"
            addTemplate(
                slug = slug,
                preferredNumber = nextGenreNumber++,
                name = channelTitle,
                tagline = "Non-stop $rawLabel programming",
                accentHex = AUTO_ACCENT_PALETTE[(idx + 2) % AUTO_ACCENT_PALETTE.size],
                mode = ChannelScheduleMode.SHUFFLE,
                genre = rawLabel
            )
        }

        if (audio.size >= 2) {
            addTemplate(
                slug = "music_radio",
                preferredNumber = nextGenreNumber++,
                name = "LootStream Radio 24/7",
                tagline = "Continuous music & audio rotation",
                accentHex = "#14B8A6",
                mode = ChannelScheduleMode.SHUFFLE,
                types = setOf(MediaType.AUDIO)
            )
        }

        if (liveStreams.isNotEmpty()) {
            addTemplate(
                slug = "live_relay",
                preferredNumber = nextGenreNumber++,
                name = "Live Feeds Relay",
                tagline = "Pinned IPTV & external stream feeds",
                accentHex = "#FB923C",
                mode = ChannelScheduleMode.CHRONOLOGICAL,
                types = setOf(MediaType.LIVE_STREAM)
            )
        }

        // Guaranteed fallback channel for compact libraries
        if (templates.isEmpty()) {
            addTemplate(
                slug = "all_mix",
                preferredNumber = 101,
                name = "LootStream 24/7",
                tagline = "All-day automated channel broadcast",
                accentHex = "#00E5FF",
                mode = ChannelScheduleMode.SHUFFLE
            )
        }

        return (customChannels + templates).sortedWith(
            compareByDescending<VirtualChannel> { it.isPinned }
                .thenBy { it.channelNumber }
                .thenBy { it.name.lowercase(Locale.US) }
        )
    }

    private fun formatGenreChannelTitle(genre: String): String {
        val g = genre.trim()
        return when (g.lowercase(Locale.US)) {
            "action" -> "Action Zone TV"
            "comedy" -> "Comedy Central"
            "sci-fi", "science fiction", "sci-fi & fantasy" -> "Sci-Fi Orbit"
            "animation", "anime" -> "Anime & Toon Hub"
            "horror" -> "Midnight Horror"
            "thriller" -> "Edge Thriller TV"
            "drama" -> "Drama Showcase"
            "documentary" -> "DocuWorld 24/7"
            "adventure" -> "Adventure Club"
            "family" -> "Family Matinee"
            else -> "$g TV"
        }
    }

    fun buildM3uPlaylist(
        snapshots: List<ChannelGuideSnapshot>
    ): String {
        val sb = StringBuilder()
        sb.append("#EXTM3U\n")
        for (snap in snapshots.sortedBy { it.channel.channelNumber }) {
            val slot = snap.nowPlaying ?: continue
            val item = slot.item
            val ch = snap.channel
            val safeName = ch.name.replace("\"", "'")
            val logo = item.effectiveThumbnail.replace("\"", "'")
            val group = if (ch.isAutoGenerated) "LootStream Auto TV" else "LootStream Custom TV"
            sb.append("#EXTINF:-1 tvg-id=\"${ch.id}\" tvg-chno=\"${ch.channelNumber}\" tvg-name=\"$safeName\" tvg-logo=\"$logo\" group-title=\"$group\",${ch.channelNumber} $safeName - ${item.title}\n")
            sb.append("${item.streamUrl}\n")
        }
        return sb.toString()
    }

    fun buildXmltvGuide(
        snapshots: List<ChannelGuideSnapshot>
    ): String {
        val xmlFmt = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        fun esc(raw: String): String = raw
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")

        val sb = StringBuilder()
        sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        sb.append("<tv generator-info-name=\"LootStream AutoTV\">\n")
        for (snap in snapshots.sortedBy { it.channel.channelNumber }) {
            val ch = snap.channel
            sb.append("  <channel id=\"${esc(ch.id)}\">\n")
            sb.append("    <display-name>${ch.channelNumber} ${esc(ch.name)}</display-name>\n")
            sb.append("    <display-name>${esc(ch.name)}</display-name>\n")
            sb.append("  </channel>\n")
        }
        for (snap in snapshots.sortedBy { it.channel.channelNumber }) {
            val slots = listOfNotNull(snap.nowPlaying) + snap.upcomingSlots
            for (slot in slots) {
                val startStr = xmlFmt.format(Date(slot.startTimeMs))
                val endStr = xmlFmt.format(Date(slot.endTimeMs))
                sb.append("  <programme start=\"$startStr\" stop=\"$endStr\" channel=\"${esc(snap.channel.id)}\">\n")
                sb.append("    <title lang=\"en\">${esc(slot.item.title)}</title>\n")
                val desc = slot.item.overview.ifBlank { slot.item.subtitle.ifBlank { snap.channel.tagline } }
                if (desc.isNotBlank()) {
                    sb.append("    <desc lang=\"en\">${esc(desc)}</desc>\n")
                }
                sb.append("  </programme>\n")
            }
        }
        sb.append("</tv>\n")
        return sb.toString()
    }
}
