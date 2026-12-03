package com.example.data.stats

import com.example.data.model.HostProfile
import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import com.example.data.model.WatchSession
import com.example.data.model.WatchStatus
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class WatchStatsThemeConfig(
    val isDark: Boolean = true,
    val primaryHex: String = "#00E5FF",
    val secondaryHex: String = "#A855F7",
    val tertiaryHex: String = "#00FF87",
    val backgroundHex: String = "#0B0D14",
    val surfaceHex: String = "#141824",
    val surfaceVariantHex: String = "#1E2436",
    val onSurfaceHex: String = "#F8FAFC",
    val onSurfaceVariantHex: String = "#94A3B8",
    val outlineHex: String = "#2A324B"
)

data class WatchStatsLabels(
    val allProfiles: String = "All Profiles",
    val totalViewingTime: String = "Total Viewing Time",
    val genreBreakdown: String = "Genre Breakdown",
    val frequentlyWatchedTimes: String = "Frequently Watched Times",
    val dailyActivity: String = "14-Day Viewing Activity",
    val hourlyActivity: String = "Viewing by Time of Day",
    val weeklyHeatmap: String = "Day & Hour Heatmap",
    val profileComparison: String = "Viewing Time by Profile",
    val sessionsLabel: String = "Sessions",
    val titlesWatchedLabel: String = "Titles Watched",
    val topGenreLabel: String = "Top Genre",
    val peakTimeLabel: String = "Peak Watch Time",
    val noDataTitle: String = "No Watch History Yet",
    val noDataSubtitle: String = "Play movies, episodes, music, or games to populate viewing charts for this profile.",
    val estimatedBaselineNote: String = "Includes existing watched history baseline"
)

data class ProfileComparisonEntry(
    val profileKey: String,
    val profileName: String,
    val maxRating: String,
    val avatarColorHex: String,
    val totalViewingTimeMs: Long,
    val sessionsCount: Int,
    val uniqueTitlesCount: Int,
    val topGenre: String,
    val peakHour: Int
)

data class GenreStatEntry(
    val genre: String,
    val totalMs: Long,
    val sessions: Int,
    val sharePct: Double
)

data class HourlyStatEntry(
    val hour: Int,
    val label: String,
    val sessions: Int,
    val totalMs: Long
)

data class WeekdayStatEntry(
    val day: Int,
    val label: String,
    val sessions: Int,
    val totalMs: Long
)

data class HeatmapCellEntry(
    val day: Int,
    val hour: Int,
    val sessions: Int,
    val totalMs: Long
)

data class DailyStatEntry(
    val dateKey: String,
    val label: String,
    val totalMs: Long
)

data class MediaTypeStatEntry(
    val type: String,
    val label: String,
    val totalMs: Long,
    val count: Int
)

data class TopTitleStatEntry(
    val mediaId: String,
    val title: String,
    val mediaType: String,
    val totalMs: Long,
    val sessions: Int
)

data class ProfileBucketStats(
    val profileKey: String,
    val profileName: String,
    val totalViewingTimeMs: Long,
    val sessionsCount: Int,
    val uniqueTitlesCount: Int,
    val averageSessionMs: Long,
    val topGenre: String,
    val peakHour: Int,
    val peakDay: Int,
    val genreBreakdown: List<GenreStatEntry>,
    val mediaTypeBreakdown: List<MediaTypeStatEntry>,
    val hourlyFrequency: List<HourlyStatEntry>,
    val weekdayFrequency: List<WeekdayStatEntry>,
    val timeHeatmap: List<HeatmapCellEntry>,
    val dailyRecent: List<DailyStatEntry>,
    val topTitles: List<TopTitleStatEntry>,
    val includesEstimatedBaseline: Boolean
)

data class WatchStatisticsSnapshot(
    val selectedProfileKey: String,
    val activeBucket: ProfileBucketStats,
    val bucketsByProfileKey: Map<String, ProfileBucketStats>,
    val profileComparison: List<ProfileComparisonEntry>
) {
    fun toJson(
        theme: WatchStatsThemeConfig = WatchStatsThemeConfig(),
        labels: WatchStatsLabels = WatchStatsLabels()
    ): String {
        val root = JSONObject()
        root.put("selectedProfileKey", selectedProfileKey)
        root.put("theme", JSONObject().apply {
            put("isDark", theme.isDark)
            put("primaryHex", theme.primaryHex)
            put("secondaryHex", theme.secondaryHex)
            put("tertiaryHex", theme.tertiaryHex)
            put("backgroundHex", theme.backgroundHex)
            put("surfaceHex", theme.surfaceHex)
            put("surfaceVariantHex", theme.surfaceVariantHex)
            put("onSurfaceHex", theme.onSurfaceHex)
            put("onSurfaceVariantHex", theme.onSurfaceVariantHex)
            put("outlineHex", theme.outlineHex)
        })
        root.put("labels", JSONObject().apply {
            put("allProfiles", labels.allProfiles)
            put("totalViewingTime", labels.totalViewingTime)
            put("genreBreakdown", labels.genreBreakdown)
            put("frequentlyWatchedTimes", labels.frequentlyWatchedTimes)
            put("dailyActivity", labels.dailyActivity)
            put("hourlyActivity", labels.hourlyActivity)
            put("weeklyHeatmap", labels.weeklyHeatmap)
            put("profileComparison", labels.profileComparison)
            put("sessionsLabel", labels.sessionsLabel)
            put("titlesWatchedLabel", labels.titlesWatchedLabel)
            put("topGenreLabel", labels.topGenreLabel)
            put("peakTimeLabel", labels.peakTimeLabel)
            put("noDataTitle", labels.noDataTitle)
            put("noDataSubtitle", labels.noDataSubtitle)
            put("estimatedBaselineNote", labels.estimatedBaselineNote)
        })

        val comparisonArr = JSONArray()
        for (p in profileComparison) {
            comparisonArr.put(JSONObject().apply {
                put("profileKey", p.profileKey)
                put("profileName", p.profileName)
                put("maxRating", p.maxRating)
                put("avatarColorHex", p.avatarColorHex)
                put("totalViewingTimeMs", p.totalViewingTimeMs)
                put("sessionsCount", p.sessionsCount)
                put("uniqueTitlesCount", p.uniqueTitlesCount)
                put("topGenre", p.topGenre)
                put("peakHour", p.peakHour)
            })
        }
        root.put("profileComparison", comparisonArr)

        val bucketsObj = JSONObject()
        for ((key, bucket) in bucketsByProfileKey) {
            bucketsObj.put(key, bucketToJson(bucket))
        }
        root.put("buckets", bucketsObj)
        root.put("activeBucket", bucketToJson(activeBucket))
        return root.toString()
    }

    private fun bucketToJson(b: ProfileBucketStats): JSONObject = JSONObject().apply {
        put("profileKey", b.profileKey)
        put("profileName", b.profileName)
        put("totalViewingTimeMs", b.totalViewingTimeMs)
        put("sessionsCount", b.sessionsCount)
        put("uniqueTitlesCount", b.uniqueTitlesCount)
        put("averageSessionMs", b.averageSessionMs)
        put("topGenre", b.topGenre)
        put("peakHour", b.peakHour)
        put("peakDay", b.peakDay)
        put("includesEstimatedBaseline", b.includesEstimatedBaseline)
        put("genreBreakdown", JSONArray().apply {
            for (g in b.genreBreakdown) {
                put(JSONObject().apply {
                    put("genre", g.genre)
                    put("totalMs", g.totalMs)
                    put("sessions", g.sessions)
                    put("sharePct", g.sharePct)
                })
            }
        })
        put("mediaTypeBreakdown", JSONArray().apply {
            for (m in b.mediaTypeBreakdown) {
                put(JSONObject().apply {
                    put("type", m.type)
                    put("label", m.label)
                    put("totalMs", m.totalMs)
                    put("count", m.count)
                })
            }
        })
        put("hourlyFrequency", JSONArray().apply {
            for (h in b.hourlyFrequency) {
                put(JSONObject().apply {
                    put("hour", h.hour)
                    put("label", h.label)
                    put("sessions", h.sessions)
                    put("totalMs", h.totalMs)
                })
            }
        })
        put("weekdayFrequency", JSONArray().apply {
            for (w in b.weekdayFrequency) {
                put(JSONObject().apply {
                    put("day", w.day)
                    put("label", w.label)
                    put("sessions", w.sessions)
                    put("totalMs", w.totalMs)
                })
            }
        })
        put("timeHeatmap", JSONArray().apply {
            for (c in b.timeHeatmap) {
                put(JSONObject().apply {
                    put("day", c.day)
                    put("hour", c.hour)
                    put("sessions", c.sessions)
                    put("totalMs", c.totalMs)
                })
            }
        })
        put("dailyRecent", JSONArray().apply {
            for (d in b.dailyRecent) {
                put(JSONObject().apply {
                    put("dateKey", d.dateKey)
                    put("label", d.label)
                    put("totalMs", d.totalMs)
                })
            }
        })
        put("topTitles", JSONArray().apply {
            for (t in b.topTitles) {
                put(JSONObject().apply {
                    put("mediaId", t.mediaId)
                    put("title", t.title)
                    put("mediaType", t.mediaType)
                    put("totalMs", t.totalMs)
                    put("sessions", t.sessions)
                })
            }
        })
    }
}

object WatchStatisticsAggregator {

    const val ALL_PROFILES_KEY = "ALL"

    private val DAY_LABELS = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
    private val AVATAR_PALETTE = listOf("#00E5FF", "#A855F7", "#00FF87", "#F59E0B", "#38BDF8", "#EC4899")

    private data class EffectiveSession(
        val session: WatchSession,
        val isBaseline: Boolean
    )

    private data class ProfileMeta(
        val profileKey: String,
        val profileName: String,
        val maxRating: String,
        val avatarColorHex: String
    )

    fun aggregate(
        profiles: List<HostProfile>,
        sessions: List<WatchSession>,
        libraryItems: List<MediaItem>,
        selectedProfileKey: String = ALL_PROFILES_KEY,
        allProfilesLabel: String = "All Profiles",
        nowMs: Long = System.currentTimeMillis()
    ): WatchStatisticsSnapshot {
        val itemById = libraryItems.associateBy { it.id }
        val profileMap = LinkedHashMap<String, ProfileMeta>()

        profiles.forEachIndexed { idx, p ->
            profileMap[p.compositeKey] = ProfileMeta(
                profileKey = p.compositeKey,
                profileName = p.name.ifBlank { "Profile ${idx + 1}" },
                maxRating = p.maxRating.label,
                avatarColorHex = p.avatarColorHex.ifBlank { AVATAR_PALETTE[idx % AVATAR_PALETTE.size] }
            )
        }

        val effectiveSessions = ArrayList<EffectiveSession>(sessions.size + 16)
        val coveredMediaIds = HashSet<String>()

        for (raw in sessions) {
            if (raw.watchedMs <= 0L) continue
            val resolvedKey = resolveSessionProfileKey(raw, profiles, profileMap)
            val resolvedName = raw.profileName.ifBlank {
                profileMap[resolvedKey]?.profileName ?: raw.profileId.ifBlank { "Main" }
            }
            if (!profileMap.containsKey(resolvedKey)) {
                profileMap[resolvedKey] = ProfileMeta(
                    profileKey = resolvedKey,
                    profileName = resolvedName,
                    maxRating = "NC-17",
                    avatarColorHex = AVATAR_PALETTE[profileMap.size % AVATAR_PALETTE.size]
                )
            }
            val item = itemById[raw.mediaId]
            val mergedGenres = if (raw.genres.isNotEmpty()) raw.genres else (item?.genres ?: emptyList())
            val mergedTitle = raw.mediaTitle.ifBlank { item?.title ?: "Untitled" }
            val mergedType = raw.mediaType.ifBlank { item?.mediaType?.name ?: "VIDEO" }
            val enriched = raw.copy(
                profileKey = resolvedKey,
                profileName = resolvedName,
                genres = mergedGenres,
                mediaTitle = mergedTitle,
                mediaType = mergedType
            )
            effectiveSessions.add(EffectiveSession(enriched, isBaseline = false))
            if (raw.mediaId.isNotBlank()) coveredMediaIds.add(raw.mediaId)
        }

        // Backfill baseline entries for previously watched library items without granular session rows
        for (item in libraryItems) {
            if (item.id in coveredMediaIds) continue
            val isWatchedOrProgressed = item.lastPlayedAt > 0L && (
                item.watchStatus == WatchStatus.WATCHED || item.playbackPositionMs > 5_000L
            )
            if (!isWatchedOrProgressed) continue

            val estimatedMs = estimateBaselineMs(item)
            if (estimatedMs <= 0L) continue

            val fallbackProfile = chooseBaselineProfile(item, profiles, profileMap)
            val cal = Calendar.getInstance().apply { timeInMillis = item.lastPlayedAt }
            val hour = cal.get(Calendar.HOUR_OF_DAY).coerceIn(0, 23)
            val dow = (cal.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY).coerceIn(0, 6)

            effectiveSessions.add(
                EffectiveSession(
                    session = WatchSession(
                        id = "baseline_${item.id}",
                        mediaId = item.id,
                        serverId = item.serverId,
                        profileKey = fallbackProfile.profileKey,
                        profileId = fallbackProfile.profileKey.substringAfter('_', fallbackProfile.profileKey),
                        profileName = fallbackProfile.profileName,
                        mediaTitle = item.title,
                        mediaType = item.mediaType.name,
                        genres = item.genres,
                        watchedMs = estimatedMs,
                        startedAtMs = (item.lastPlayedAt - estimatedMs).coerceAtLeast(0L),
                        recordedAtMs = item.lastPlayedAt,
                        hourOfDay = hour,
                        dayOfWeek = dow
                    ),
                    isBaseline = true
                )
            )
        }

        if (profileMap.isEmpty()) {
            profileMap["local_main"] = ProfileMeta(
                profileKey = "local_main",
                profileName = "Main",
                maxRating = "NC-17",
                avatarColorHex = AVATAR_PALETTE[0]
            )
        }

        val bucketsByKey = LinkedHashMap<String, ProfileBucketStats>()
        bucketsByKey[ALL_PROFILES_KEY] = buildBucket(
            profileKey = ALL_PROFILES_KEY,
            profileName = allProfilesLabel,
            items = effectiveSessions,
            nowMs = nowMs
        )

        val comparisonList = ArrayList<ProfileComparisonEntry>(profileMap.size)
        for ((pKey, meta) in profileMap) {
            val profSessions = effectiveSessions.filter { it.session.profileKey == pKey }
            val bucket = buildBucket(
                profileKey = pKey,
                profileName = meta.profileName,
                items = profSessions,
                nowMs = nowMs
            )
            bucketsByKey[pKey] = bucket
            comparisonList.add(
                ProfileComparisonEntry(
                    profileKey = pKey,
                    profileName = meta.profileName,
                    maxRating = meta.maxRating,
                    avatarColorHex = meta.avatarColorHex,
                    totalViewingTimeMs = bucket.totalViewingTimeMs,
                    sessionsCount = bucket.sessionsCount,
                    uniqueTitlesCount = bucket.uniqueTitlesCount,
                    topGenre = bucket.topGenre,
                    peakHour = bucket.peakHour
                )
            )
        }

        comparisonList.sortWith(
            compareByDescending<ProfileComparisonEntry> { it.totalViewingTimeMs }
                .thenBy { it.profileName.lowercase(Locale.US) }
        )

        val resolvedSelected = if (bucketsByKey.containsKey(selectedProfileKey)) {
            selectedProfileKey
        } else {
            ALL_PROFILES_KEY
        }

        return WatchStatisticsSnapshot(
            selectedProfileKey = resolvedSelected,
            activeBucket = bucketsByKey[resolvedSelected] ?: bucketsByKey.getValue(ALL_PROFILES_KEY),
            bucketsByProfileKey = bucketsByKey,
            profileComparison = comparisonList
        )
    }

    private fun resolveSessionProfileKey(
        raw: WatchSession,
        profiles: List<HostProfile>,
        profileMap: Map<String, ProfileMeta>
    ): String {
        if (profileMap.containsKey(raw.profileKey)) return raw.profileKey
        if (!raw.serverId.isNullOrBlank() && raw.profileId.isNotBlank()) {
            val candidate = "${raw.serverId}_${raw.profileId}"
            if (profileMap.containsKey(candidate)) return candidate
        }
        val byPid = profiles.firstOrNull { it.id == raw.profileId }
        if (byPid != null) return byPid.compositeKey
        if (raw.profileKey.isNotBlank()) return raw.profileKey
        return profiles.firstOrNull()?.compositeKey ?: "local_main"
    }

    private fun chooseBaselineProfile(
        item: MediaItem,
        profiles: List<HostProfile>,
        profileMap: Map<String, ProfileMeta>
    ): ProfileMeta {
        val serverMatch = if (!item.serverId.isNullOrBlank()) {
            profiles.firstOrNull { it.serverId == item.serverId && it.isActiveOnHost }
                ?: profiles.firstOrNull { it.serverId == item.serverId && it.isDefault }
                ?: profiles.firstOrNull { it.serverId == item.serverId }
        } else null
        val chosen = serverMatch
            ?: profiles.firstOrNull { it.isActiveOnHost }
            ?: profiles.firstOrNull { it.isDefault }
            ?: profiles.firstOrNull()
        if (chosen != null) {
            return profileMap[chosen.compositeKey] ?: ProfileMeta(
                profileKey = chosen.compositeKey,
                profileName = chosen.name,
                maxRating = chosen.maxRating.label,
                avatarColorHex = chosen.avatarColorHex
            )
        }
        return profileMap.values.firstOrNull() ?: ProfileMeta(
            profileKey = "local_main",
            profileName = "Main",
            maxRating = "NC-17",
            avatarColorHex = AVATAR_PALETTE[0]
        )
    }

    private fun estimateBaselineMs(item: MediaItem): Long {
        return when {
            item.watchStatus == WatchStatus.WATCHED && item.durationMs > 0L -> {
                val multiplier = item.playCount.coerceIn(1, 5)
                item.durationMs * multiplier
            }
            item.playbackPositionMs > 5_000L -> item.playbackPositionMs
            item.durationMs > 0L -> (item.durationMs / 4L).coerceAtLeast(60_000L)
            else -> 15L * 60_000L
        }
    }

    private fun buildBucket(
        profileKey: String,
        profileName: String,
        items: List<EffectiveSession>,
        nowMs: Long
    ): ProfileBucketStats {
        var totalMs = 0L
        val uniqueTitles = HashSet<String>()
        var hasBaseline = false

        val genreTotals = HashMap<String, Long>()
        val genreSessions = HashMap<String, Int>()

        val typeTotals = HashMap<String, Long>()
        val typeTitles = HashMap<String, MutableSet<String>>()

        val hourTotals = LongArray(24)
        val hourCounts = IntArray(24)
        val dayTotals = LongArray(7)
        val dayCounts = IntArray(7)
        val heatmapTotals = Array(7) { LongArray(24) }
        val heatmapCounts = Array(7) { IntArray(24) }

        val titleTotals = HashMap<String, Long>()
        val titleSessions = HashMap<String, Int>()
        val titleMeta = HashMap<String, Pair<String, String>>()

        // Prepare 14-day window
        val dayFormatKey = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val dayFormatShort = SimpleDateFormat("MMM d", Locale.US)
        val recentDateKeys = ArrayList<String>(14)
        val recentDateLabels = HashMap<String, String>(14)
        val dailyTotals = HashMap<String, Long>(14)
        val windowCal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -13)
        }
        for (i in 0 until 14) {
            val d = windowCal.time
            val key = dayFormatKey.format(d)
            recentDateKeys.add(key)
            recentDateLabels[key] = dayFormatShort.format(d)
            dailyTotals[key] = 0L
            windowCal.add(Calendar.DAY_OF_YEAR, 1)
        }

        for (entry in items) {
            val s = entry.session
            if (entry.isBaseline) hasBaseline = true
            totalMs += s.watchedMs
            val titleKey = s.mediaId.ifBlank { s.mediaTitle }
            uniqueTitles.add(titleKey)

            val effGenres = if (s.genres.isNotEmpty()) {
                s.genres.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
            } else {
                listOf(fallbackGenreLabel(s.mediaType))
            }
            val perGenreMs = (s.watchedMs / effGenres.size.coerceAtLeast(1)).coerceAtLeast(1L)
            for (g in effGenres) {
                genreTotals[g] = (genreTotals[g] ?: 0L) + perGenreMs
                genreSessions[g] = (genreSessions[g] ?: 0) + 1
            }

            val normType = s.mediaType.ifBlank { "VIDEO" }.uppercase(Locale.US)
            typeTotals[normType] = (typeTotals[normType] ?: 0L) + s.watchedMs
            typeTitles.getOrPut(normType) { HashSet() }.add(titleKey)

            val hr = s.hourOfDay.coerceIn(0, 23)
            val dow = s.dayOfWeek.coerceIn(0, 6)
            hourTotals[hr] += s.watchedMs
            hourCounts[hr] += 1
            dayTotals[dow] += s.watchedMs
            dayCounts[dow] += 1
            heatmapTotals[dow][hr] += s.watchedMs
            heatmapCounts[dow][hr] += 1

            titleTotals[titleKey] = (titleTotals[titleKey] ?: 0L) + s.watchedMs
            titleSessions[titleKey] = (titleSessions[titleKey] ?: 0) + 1
            if (!titleMeta.containsKey(titleKey)) {
                titleMeta[titleKey] = s.mediaTitle to normType
            }

            if (s.recordedAtMs > 0L) {
                val dKey = dayFormatKey.format(Date(s.recordedAtMs))
                if (dailyTotals.containsKey(dKey)) {
                    dailyTotals[dKey] = (dailyTotals[dKey] ?: 0L) + s.watchedMs
                }
            }
        }

        val totalGenreWeight = genreTotals.values.sum().coerceAtLeast(1L)
        val genresList = genreTotals.entries
            .sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key })
            .map { e ->
                GenreStatEntry(
                    genre = e.key,
                    totalMs = e.value,
                    sessions = genreSessions[e.key] ?: 0,
                    sharePct = (e.value.toDouble() * 100.0) / totalGenreWeight.toDouble()
                )
            }

        val mediaTypeList = typeTotals.entries
            .sortedByDescending { it.value }
            .map { e ->
                MediaTypeStatEntry(
                    type = e.key,
                    label = mediaTypeDisplayLabel(e.key),
                    totalMs = e.value,
                    count = typeTitles[e.key]?.size ?: 0
                )
            }

        val hourlyList = (0..23).map { hr ->
            HourlyStatEntry(
                hour = hr,
                label = formatHourShort(hr),
                sessions = hourCounts[hr],
                totalMs = hourTotals[hr]
            )
        }
        val weekdayList = (0..6).map { dow ->
            WeekdayStatEntry(
                day = dow,
                label = DAY_LABELS[dow],
                sessions = dayCounts[dow],
                totalMs = dayTotals[dow]
            )
        }
        val heatmapList = buildList(7 * 24) {
            for (dow in 0..6) {
                for (hr in 0..23) {
                    add(
                        HeatmapCellEntry(
                            day = dow,
                            hour = hr,
                            sessions = heatmapCounts[dow][hr],
                            totalMs = heatmapTotals[dow][hr]
                        )
                    )
                }
            }
        }
        val dailyList = recentDateKeys.map { key ->
            DailyStatEntry(
                dateKey = key,
                label = recentDateLabels[key] ?: key,
                totalMs = dailyTotals[key] ?: 0L
            )
        }

        val topTitles = titleTotals.entries
            .sortedByDescending { it.value }
            .take(6)
            .map { e ->
                val (tName, tType) = titleMeta[e.key] ?: ("Untitled" to "VIDEO")
                TopTitleStatEntry(
                    mediaId = e.key,
                    title = tName,
                    mediaType = tType,
                    totalMs = e.value,
                    sessions = titleSessions[e.key] ?: 0
                )
            }

        val peakHour = (0..23).maxWithOrNull(
            compareBy<Int> { hourTotals[it] }.thenBy { hourCounts[it] }.thenByDescending { it }
        ) ?: 20
        val peakDay = (0..6).maxWithOrNull(
            compareBy<Int> { dayTotals[it] }.thenBy { dayCounts[it] }.thenByDescending { it }
        ) ?: 5

        val avgSessionMs = if (items.isNotEmpty()) totalMs / items.size else 0L

        return ProfileBucketStats(
            profileKey = profileKey,
            profileName = profileName,
            totalViewingTimeMs = totalMs,
            sessionsCount = items.size,
            uniqueTitlesCount = uniqueTitles.size,
            averageSessionMs = avgSessionMs,
            topGenre = genresList.firstOrNull()?.genre ?: "",
            peakHour = peakHour,
            peakDay = peakDay,
            genreBreakdown = genresList,
            mediaTypeBreakdown = mediaTypeList,
            hourlyFrequency = hourlyList,
            weekdayFrequency = weekdayList,
            timeHeatmap = heatmapList,
            dailyRecent = dailyList,
            topTitles = topTitles,
            includesEstimatedBaseline = hasBaseline
        )
    }

    private fun fallbackGenreLabel(mediaType: String): String = when (mediaType.uppercase(Locale.US)) {
        MediaType.MOVIE.name -> "Movies"
        MediaType.SERIES.name, MediaType.EPISODE.name -> "TV & Series"
        MediaType.AUDIO.name -> "Music & Audio"
        MediaType.GAME.name -> "Retro Games"
        MediaType.LIVE_STREAM.name -> "Live Streams"
        else -> "General Video"
    }

    private fun mediaTypeDisplayLabel(mediaType: String): String = when (mediaType.uppercase(Locale.US)) {
        MediaType.MOVIE.name -> "Movies"
        MediaType.SERIES.name -> "TV Shows"
        MediaType.EPISODE.name -> "Episodes"
        MediaType.AUDIO.name -> "Music"
        MediaType.GAME.name -> "Games"
        MediaType.LIVE_STREAM.name -> "Live"
        else -> "Videos"
    }

    fun formatHourShort(hour: Int): String {
        val h = hour.coerceIn(0, 23)
        return when {
            h == 0 -> "12a"
            h < 12 -> "${h}a"
            h == 12 -> "12p"
            else -> "${h - 12}p"
        }
    }

    fun formatHourRange(hour: Int): String {
        val h = hour.coerceIn(0, 23)
        val next = (h + 1) % 24
        return "${formatHourShort(h)} – ${formatHourShort(next)}"
    }

    fun formatTotalHoursMinutes(durationMs: Long): String {
        if (durationMs <= 0L) return "0m"
        val totalMin = (durationMs / 60_000L).coerceAtLeast(1L)
        val hours = totalMin / 60L
        val mins = totalMin % 60L
        return when {
            hours > 0L && mins > 0L -> "${hours}h ${mins}m"
            hours > 0L -> "${hours}h"
            else -> "${mins}m"
        }
    }
}
