package com.example.data.remote

import com.example.data.model.MediaItem
import com.example.data.model.MediaType
import java.net.URLDecoder
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

data class ParsedMediaQuery(
    val cleanTitle: String,
    val year: Int?,
    val isSeries: Boolean,
    val isGame: Boolean = false,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val extractedSeriesName: String? = null,
    val imdbId: String? = null,
    val queryCandidates: List<String> = listOf(cleanTitle).filter { it.isNotBlank() },
    val episodeTitleHint: String? = null
)

object MediaTitleParser {
    private val imdbIdRegex = Regex("""(?i)(?<![A-Za-z0-9])(tt\d{6,9})(?![A-Za-z0-9])""")
    private val mediaExtRegex = Regex(
        """(?i)\.(mkv|mp4|avi|mov|m4v|webm|wmv|flv|ts|m2ts|mpg|mpeg|vob|iso|ogv|3gp|mp3|flac|m4a|wav|aac|ogg)$"""
    )

    // Episode patterns (use (?![A-Za-z0-9]) instead of \b so S01E03_720p matches cleanly)
    private val sxeExtractRegex = Regex(
        """(?i)(?:^|[\s._\-\[\(]|(?<=[a-z]))S(\d{1,2})[\s._-]*E(\d{1,3})(?:[\s._-]*E\d{1,3})*(?![A-Za-z0-9])|(?<![A-Za-z0-9])(\d{1,2})[xX](\d{1,3})(?![A-Za-z0-9])"""
    )
    private val folderSeasonEpRegex = Regex(
        """(?i)\b(?:Season|Series|Staffel|Temporada)[\s._-]*(\d{1,2})\b.*?\b(?:Episode|Ep\.?|E)?[\s._-]*(\d{1,3})(?![A-Za-z0-9])"""
    )
    private val standaloneEpRegex = Regex("""(?i)\b(?:Episode|Ep\.?)[\s._-]*(\d{1,3})(?![A-Za-z0-9])""")
    private val animeGroupEpRegex = Regex(
        """^(?:\[[^\]]+\]\s*)+(.+?)\s+[-–—]\s+0*(\d{1,3})(?:v\d)?(?=\s*(?:\(|\[|\d{3,4}p|$))"""
    )
    private val seasonDirRegex = Regex("""(?i)^(?:season|series|staffel|temporada|s)[\s._-]*0*(\d{1,2})$""")
    private val genericMediaDirSet = setOf(
        "tv", "shows", "tv shows", "series", "anime", "movies", "movie", "films", "videos", "video",
        "downloads", "download", "media", "library", "files", "host", "stream", "api", "storage", "emulated", "0"
    )

    private val seasonAndTailRegex = Regex(
        """(?i)(?:^|[\s._\-\[\(]|(?<=[a-z]))(?:S\d{1,2}[\s._-]*E\d{1,3}(?:[\s._-]*E\d{1,3})*|(?<![A-Za-z0-9])\d{1,2}[xX]\d{1,3}|(?:Season|Series|Staffel|Temporada)[\s._-]*\d{1,2}(?:[\s._-]*(?:Episode|Ep\.?)[\s._-]*\d{1,3})?)(?![A-Za-z0-9]).*$"""
    )
    private val standaloneEpAndTailRegex = Regex("""(?i)[\s._-]*(?:Episode|Ep\.?)[\s._-]*\d{1,3}(?![A-Za-z0-9]).*$""")

    // Game tags: avoid matching standalone "repack" because movie/TV releases often include REPACK
    private val gameTagRegex = Regex(
        """(?i)(?:\[game\]|\(game\))|\b(?:fitgirl|dodi|codex|rune|skidrow|plaza|elamigos|gog|steamrip|nsp|xci|walkthrough|longplay|playthrough)\b"""
    )

    private val bracketYearRegex = Regex("""[\(\[]((?:19|20)\d{2})[\)\]]""")
    private val bareYearRegex = Regex("""(?:^|[\s._(\[-]|(?<=[A-Za-z]))((?:19|20)\d{2})(?=$|[\s._\)\]-])""")

    private val idTagStripRegex = Regex(
        """(?i)(?:\{(?:imdb|tmdb|tvdb|edition)[^\}]*\}|\[(?:imdb|tmdb|tvdb)[-_][^\]]*\]|(?:imdb|tmdb|tvdb)[-_]?\s*(?:tt)?\d{5,9}|(?<![A-Za-z0-9])tt\d{6,9}(?![A-Za-z0-9]))"""
    )
    private val siteDomainPrefixRegex = Regex(
        """(?i)^(?:https?://)?(?:www\.)?[a-z0-9.-]+\.(?:com|org|net|to|tv|cc|io|me|gg|mx|sx|ws|info|club|live)\s*[-–—|_:]+\s*"""
    )
    private val cameraPrefixRegex = Regex(
        """(?i)^(?:VID|IMG|PXL|MOV|MVI|DSC|CLIP|REC|WA|V)[_-]?\d{6,8}(?:[_-]?\d{4,6})?[_-]*"""
    )
    private val leadingNoisePrefixRegex = Regex(
        """(?i)^(?:copy\s+of|watch(?:\s+online)?|download|stream|new\s+folder)\s+(?=\S)"""
    )
    private val leadingTrackIndexRegex = Regex("""^(?:\[\d{1,3}\]|\d{1,2}[.)]|\d{1,2}\s+-\s+)\s*(?=\S)""")
    private val leadingJunkHashRegex = Regex("""^(?:\[[A-Fa-f0-9]{6,10}\]\s*)+""")
    private val trailingJunkHashRegex = Regex("""(?:\s*\[[A-Fa-f0-9]{6,10}\])+$""")

    private val bracketGroupRegex = Regex("""\[[^\]]*\]|\{[^\}]*\}""")
    private val parenJunkRegex = Regex(
        """(?i)\((?:[^\)]*(?:\d{3,4}p|x26[45]|h\.?26[45]|hevc|av1|bluray|blu-ray|bdrip|brrip|web[- ]?dl|webrip|dvdrip|hdtv|remux|aac|ac3|eac3|dts|atmos|truehd|10bit|8bit|yify|yts|rarbg|dual|multi|dubbed|subbed|extended|unrated|uncut|remastered|repack|proper|cam|hdcam|ts|telesync|\b(?:19|20)\d{2}\b)[^\)]*)\)"""
    )
    private val anyParenRegex = Regex("""\([^\)]*\)""")

    private val multiWordReleasePhraseRegex = Regex(
        """(?i)\b(?:director'?s?\s*cut|extended\s*(?:cut|edition)|special\s*edition|final\s*cut|theatrical\s*(?:cut|edition)|unrated\s*(?:cut|edition)|anniversary\s*edition|collector'?s?\s*edition|ultimate\s*edition|criterion\s*collection|dual\s*audio|dolby\s*(?:vision|atmos|digital)|web[\s.-]*dl|blu[\s.-]*ray|hdr10\s*plus|hd[\s.-]*rip|no\s*commentary)\b"""
    )

    private val knownSceneGroups = setOf(
        "yify", "yts", "rarbg", "ettv", "eztv", "psa", "tigole", "qxr", "joy", "utr",
        "galaxyrg", "galaxytv", "sparks", "geckos", "ntb", "flux", "monolith", "fgt",
        "ion10", "evo", "vxt", "cmrg", "ethel", "syncopy", "kogi", "amiable", "subsplease",
        "horriblesubs", "erai", "judas", "ember", "dkb", "pahe", "psa", "tgx", "meGusta",
        "megusta", "killers", "fleet", "rovers", "blow", "dimension", "lol", "avs", "sva",
        "tb", "cakes", "ggez", "successfulcrab", "nogrp", "msd", "stuttershit"
    )

    // Tier A: unmistakable release/codec/resolution tokens stripped anywhere
    private val strictReleaseTokens = setOf(
        "2160p", "1080p", "1080i", "720p", "576p", "480p", "360p", "uhd", "fhd",
        "hdr10+", "hdr10plus", "hdr10", "hdr", "dovi", "dv", "hlg", "sdr",
        "bluray", "blu-ray", "bdrip", "brrip", "bdremux", "remux", "web-dl", "webdl",
        "webrip", "webhd", "hdtv", "pdtv", "sdtv", "dvdrip", "dvdscr", "dvd-r", "dvdr",
        "hdrip", "hdcam", "telesync", "hdts", "telecine", "hdrip", "screener", "workprint",
        "x264", "x265", "h264", "h265", "hevc", "av1", "vp9", "xvid", "divx", "mpeg2",
        "10bit", "8bit", "aac", "aac2", "ac3", "eac3", "ddp", "ddp5", "dd5", "dd2",
        "dts", "dtshd", "dts-hd", "atmos", "truehd", "flac", "opus", "mp3", "5.1", "7.1",
        "2.0", "6ch", "2ch", "proper", "repack", "rerip", "internal", "extended", "unrated",
        "uncut", "remastered", "criterion", "theatrical", "imax", "nf", "amzn", "dsnp",
        "hmax", "atvp", "pcok", "yify", "yts", "rarbg", "ettv", "eztv", "galaxyrg",
        "galaxytv", "subsplease", "horriblesubs", "tigole", "qxr", "cmrg", "ntb", "flux",
        "sparks", "geckos", "ion10", "dual", "multi", "dubbed", "subbed", "hc", "korsub",
        "readnfo", "sample", "trailer", "muxed", "reenc", "encoded", "videoplayback"
    )

    // Tier B: extra noise/language/export tokens stripped if Tier A falls short
    private val looseNoiseTokens = setOf(
        "4k", "8k", "hd", "sd", "web", "cam", "ts", "tc", "r5", "scr", "retail", "real",
        "limited", "complete", "batch", "eng", "english", "spa", "spanish", "latino",
        "fre", "french", "ger", "german", "ita", "italian", "jpn", "japanese", "kor",
        "korean", "hin", "hindi", "rus", "russian", "ara", "por", "chi", "sub", "subs",
        "subtitles", "audio", "hulu", "cr", "bili", "copy", "final", "export", "render",
        "v2", "v3", "v4", "hq", "lq", "rip", "movie", "film", "video", "clip", "sync",
        "fixed", "plus", "edition", "version", "part"
    )

    private val genericEmbeddedTitles = setOf(
        "", "videoplayback", "untitled", "unknown", "no title", "title", "movie", "video",
        "film", "sample", "trailer", "clip", "recording", "output", "final", "render",
        "local media", "media"
    )

    private val multiSpaceRegex = Regex("""\s+""")

    fun isJunkEmbeddedTitle(raw: String): Boolean {
        val trimmed = raw.trim().lowercase(Locale.US)
        if (genericEmbeddedTitles.contains(trimmed)) return true
        if (trimmed.matches(Regex("""^(?:track|video|audio|clip|file|mov|vid|img)[\s._-]*\d+$"""))) return true
        if (trimmed.matches(Regex("""^[a-f0-9]{12,}$"""))) return true
        if (trimmed.matches(Regex("""^(?:https?://)?(?:www\.)?[a-z0-9.-]+\.(?:com|org|net|to|tv|cc|io|me|gg|mx|sx|ws|info|club|live)$"""))) return true
        if (siteDomainPrefixRegex.containsMatchIn(raw)) {
            val afterSite = siteDomainPrefixRegex.replace(raw, "").let { mediaExtRegex.replace(it, "") }.trim()
            if (afterSite.length < 2) return true
        }
        if (trimmed.contains("encoded by ") || trimmed.contains("downloaded from ")) return true
        return false
    }

    fun parse(item: MediaItem): ParsedMediaQuery {
        val importedName = extractImportedDisplayName(item.overview)
        val urlSegments = extractUrlPathSegments(item.streamUrl)
        val rawUrlLast = urlSegments.lastOrNull()?.let { mediaExtRegex.replace(it, "") }.orEmpty()
        val isOpaqueUrlId = item.streamUrl.startsWith("content://", ignoreCase = true) ||
            item.streamUrl.contains("/api/stream/", ignoreCase = true) ||
            rawUrlLast.matches(Regex("""^\d+$""")) ||
            rawUrlLast.matches(Regex("""^[a-fA-F0-9]{10,}$"""))
        val urlFilename = if (isOpaqueUrlId) "" else rawUrlLast

        // 1) Inline IMDb ID anywhere in item fields
        val imdbId = listOfNotNull(
            item.imdbId,
            item.title,
            item.seriesName,
            item.subtitle,
            item.overview,
            urlSegments.joinToString("/")
        ).firstNotNullOfOrNull { text ->
            imdbIdRegex.find(text)?.groupValues?.getOrNull(1)?.lowercase(Locale.US)
        }

        // 2) Pick cleanest candidate source inputs
        val rawTitle = if (!isJunkEmbeddedTitle(item.title)) {
            item.title
        } else {
            importedName.ifBlank { urlFilename.ifBlank { item.title } }
        }
        val extraClues = listOfNotNull(
            rawTitle,
            importedName.takeIf { it.isNotBlank() },
            urlFilename.takeIf { it.isNotBlank() },
            item.subtitle.takeIf { it.isNotBlank() }
        )
        val combinedText = (listOfNotNull(item.seriesName) + extraClues + urlSegments).joinToString(" ")

        // 3) Episode & Series extraction across title, imported filename, subtitle, and URL path
        var sxeMatch: MatchResult? = null
        var sxeSource = ""
        for (src in extraClues) {
            val found = sxeExtractRegex.find(src)
            if (found != null) {
                sxeMatch = found
                sxeSource = src
                break
            }
        }
        val folderMatch = if (sxeMatch == null) {
            extraClues.firstNotNullOfOrNull { folderSeasonEpRegex.find(it) }
                ?: folderSeasonEpRegex.find(urlSegments.joinToString(" "))
        } else null
        val animeMatch = if (sxeMatch == null && folderMatch == null) {
            extraClues.firstNotNullOfOrNull { animeGroupEpRegex.find(it.trim()) }
        } else null
        val standaloneEpMatch = if (sxeMatch == null && folderMatch == null && animeMatch == null) {
            extraClues.firstNotNullOfOrNull { standaloneEpRegex.find(it) }
        } else null

        val folderSeasonInfo = if (sxeMatch == null && folderMatch == null && animeMatch == null) {
            extractFolderSeriesAndSeason(urlSegments, rawTitle)
        } else null

        val extractedSeason = item.seasonNumber ?: when {
            sxeMatch != null -> (sxeMatch.groupValues[1].ifBlank { sxeMatch.groupValues[3] }).toIntOrNull()
            folderMatch != null -> folderMatch.groupValues[1].toIntOrNull()
            animeMatch != null -> 1
            folderSeasonInfo?.second != null -> folderSeasonInfo.second
            standaloneEpMatch != null -> 1
            else -> null
        }
        val extractedEpisode = item.episodeNumber ?: when {
            sxeMatch != null -> (sxeMatch.groupValues[2].ifBlank { sxeMatch.groupValues[4] }).toIntOrNull()
            folderMatch != null -> folderMatch.groupValues[2].toIntOrNull()
            animeMatch != null -> animeMatch.groupValues[2].toIntOrNull()
            folderSeasonInfo?.third != null -> folderSeasonInfo.third
            standaloneEpMatch != null -> standaloneEpMatch.groupValues[1].toIntOrNull()
            else -> null
        }

        val isGame = item.mediaType == MediaType.GAME ||
            gameTagRegex.containsMatchIn(combinedText) ||
            urlSegments.dropLast(1).any { it.lowercase(Locale.US) in setOf("games", "game", "videogames", "video games", "roms") }

        val hasEpisodeMarker = sxeMatch != null || folderMatch != null || animeMatch != null ||
            standaloneEpMatch != null || folderSeasonInfo?.second != null || extractedSeason != null
        val isSeries = !isGame && (
            item.mediaType == MediaType.SERIES ||
                item.mediaType == MediaType.EPISODE ||
                !item.seriesName.isNullOrBlank() ||
                hasEpisodeMarker ||
                urlSegments.dropLast(1).any { it.lowercase(Locale.US) in setOf("tv", "shows", "tv shows", "series", "anime") }
            )

        // Extract possible episode title after S01E01 (helpful if show name was missing or as extra hint)
        val episodeTitleHint = extractEpisodeTitleHint(sxeMatch, sxeSource, animeMatch)

        val folderSeriesFallback = folderSeasonInfo?.first
            ?: findSeriesFolderFromUrlSegments(urlSegments)

        val rawQuerySource = when {
            isSeries && !item.seriesName.isNullOrBlank() -> item.seriesName
            animeMatch != null -> animeMatch.groupValues[1]
            isSeries -> {
                val beforeEp = stripAfterEpisodeMarker(sxeSource.ifBlank { rawTitle })
                val cleanedBefore = sanitizeMessyTitle(beforeEp, loose = false).first
                if (cleanedBefore.isNotBlank()) beforeEp
                else folderSeriesFallback ?: episodeTitleHint ?: rawTitle
            }
            else -> rawTitle
        }

        val (strictTitle, strictYear) = sanitizeMessyTitle(rawQuerySource, loose = false)
        val (looseTitle, looseYear) = sanitizeMessyTitle(rawQuerySource, loose = true)

        val yearFromClues = item.releaseYear
            ?: strictYear
            ?: looseYear
            ?: extraClues.firstNotNullOfOrNull { extractYearOnly(it) }

        val finalCleanTitle = strictTitle
            .ifBlank { looseTitle }
            .ifBlank { folderSeriesFallback.orEmpty() }
            .ifBlank { episodeTitleHint.orEmpty() }
            .ifBlank { rawTitle }
            .trim()

        val candidates = buildQueryCandidates(
            primary = finalCleanTitle,
            looseVariant = looseTitle,
            rawSource = rawQuerySource,
            folderFallback = folderSeriesFallback,
            episodeTitleHint = if (isSeries && finalCleanTitle == episodeTitleHint) null else episodeTitleHint
        )

        return ParsedMediaQuery(
            cleanTitle = finalCleanTitle,
            year = yearFromClues,
            isSeries = isSeries,
            isGame = isGame,
            seasonNumber = extractedSeason,
            episodeNumber = extractedEpisode,
            extractedSeriesName = if (isSeries) finalCleanTitle else null,
            imdbId = imdbId,
            queryCandidates = candidates,
            episodeTitleHint = episodeTitleHint
        )
    }

    /**
     * Cleans any messy filename or query string, returning (cleanTitle, extractedYear).
     */
    fun sanitizeMessyTitle(raw: String, loose: Boolean = false): Pair<String, Int?> {
        var working = decodeUrlEncodedIfNeeded(raw).trim()
        if (working.isBlank()) return "" to null

        // Strip file path if someone passed a path-like string
        if (working.contains('/') || working.contains('\\')) {
            val seg = working.substringAfterLast('/').substringAfterLast('\\')
            if (seg.isNotBlank()) working = seg
        }

        working = mediaExtRegex.replace(working, "")
        working = idTagStripRegex.replace(working, " ")
        working = siteDomainPrefixRegex.replace(working, "")
        working = cameraPrefixRegex.replace(working, "")
        working = leadingJunkHashRegex.replace(working, "")
        working = trailingJunkHashRegex.replace(working, "")
        working = leadingTrackIndexRegex.replace(working, "")
        working = stripAfterEpisodeMarker(working)

        // Replace common messy delimiters before year/tag parsing
        working = working.replace('_', ' ').replace('~', ' ')
        if (working.contains('.') && !working.contains(' ')) {
            working = working.replace('.', ' ')
        } else {
            // Also convert dot-separated words like "Spider-Man.No.Way.Home" while leaving "S.H.I.E.L.D." usable
            working = working.replace(Regex("""(?<=[A-Za-z0-9]{2})\.(?=[A-Za-z0-9])"""), " ")
            working = working.replace('.', ' ')
        }

        // Extract year before removing brackets
        val bracketYear = bracketYearRegex.find(working)
            ?.groupValues?.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1920..2035 }
        val bareYear = if (bracketYear == null) {
            bareYearRegex.findAll(working)
                .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull()?.takeIf { yr -> yr in 1920..2035 } }
                .lastOrNull()
        } else null
        val extractedYear = bracketYear ?: bareYear

        working = bracketGroupRegex.replace(working, " ")
        working = parenJunkRegex.replace(working, " ")
        if (loose) {
            working = anyParenRegex.replace(working, " ")
        } else {
            // Strip parenthesized years even if mixed with spaces
            if (extractedYear != null) {
                working = working.replace(Regex("""\(\s*$extractedYear\s*\)"""), " ")
            }
        }

        working = multiWordReleasePhraseRegex.replace(working, " ")

        // Strip trailing hyphenated scene group like "-YIFY", "-RARBG", "-NTb", "-SPARKS"
        working = stripTrailingSceneGroup(working)

        // Split CamelCase (e.g. TheDarkKnight -> The Dark Knight) & letter/year boundaries (Knight2008 -> Knight 2008)
        working = splitCamelCaseAndDigits(working)

        if (loose) {
            working = leadingNoisePrefixRegex.replace(working, "")
        }

        // Remove extracted year only if other meaningful text remains (preserves titles like "1917" or "2001")
        if (extractedYear != null) {
            val withoutYear = working.replace(Regex("""(?i)\b$extractedYear\b"""), " ")
                .replace(Regex("""[\(\)\[\]]"""), " ")
            if (withoutYear.any { it.isLetter() } || withoutYear.trim().length >= 2) {
                working = withoutYear
            }
        }

        // Token-level release & noise stripping anywhere in the string
        val tokens = working
            .replace(Regex("""[\(\)\[\]\{\}]"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.isNotBlank() }

        val kept = mutableListOf<String>()
        for (rawTok in tokens) {
            val trimmed = rawTok.trim(',', ';')
            if (trimmed.isBlank()) continue
            val lower = trimmed.lowercase(Locale.US).trim('-', ':')
            if (lower.isBlank()) continue
            if (strictReleaseTokens.contains(lower)) continue
            if (loose && looseNoiseTokens.contains(lower)) continue
            if (loose && kept.isEmpty() && knownSceneGroups.contains(lower)) continue
            // Drop pure hex CRC hashes or resolution dimensions like 1920x1080
            if (lower.matches(Regex("""^\d{3,4}x\d{3,4}$"""))) continue
            if (lower.matches(Regex("""^[a-f0-9]{8}$""")) && trimmed.any { it in 'a'..'f' || it in 'A'..'F' }) continue
            kept += trimmed
        }

        var cleaned = kept.joinToString(" ")
        cleaned = cleaned.trim().trim('-', ':', '|', '/', '\\', ',').trim()
        cleaned = multiSpaceRegex.replace(cleaned, " ")
        return cleaned to extractedYear
    }

    private fun stripAfterEpisodeMarker(text: String): String {
        var out = seasonAndTailRegex.replace(text, " ")
        out = standaloneEpAndTailRegex.replace(out, " ")
        return out
    }

    private fun stripTrailingSceneGroup(text: String): String {
        val m = Regex("""^(.*\S)\s*-\s*([A-Za-z0-9]{2,16})$""").find(text.trim()) ?: return text
        val prefix = m.groupValues[1]
        val suffix = m.groupValues[2]
        val suffixLower = suffix.lowercase(Locale.US)
        val hasSpaceBeforeHyphen = Regex("""\s-\s*$suffix$""").containsMatchIn(text.trim())
        val isAllCapsGroup = suffix.length >= 2 && suffix.all { it.isUpperCase() || it.isDigit() }
        val isMixedSceneTag = knownSceneGroups.contains(suffixLower) ||
            isAllCapsGroup ||
            (hasSpaceBeforeHyphen && strictReleaseTokens.any { prefix.lowercase(Locale.US).contains(it) })
        return if (isMixedSceneTag && prefix.any { it.isLetter() }) prefix else text
    }

    private fun splitCamelCaseAndDigits(text: String): String {
        // Protect tokens like x264, h264, h265, hdr10, mp4, 1080p, 720p, 2160p, 4k before splitting
        var out = text
        // Lower->Upper boundary: TheDarkKnight -> The Dark Knight
        out = out.replace(Regex("""([a-z])([A-Z])"""), "$1 $2")
        // Acronym->Word boundary: USOffice -> US Office
        out = out.replace(Regex("""([A-Z]{2,})([A-Z][a-z])"""), "$1 $2")
        // Letter->Year boundary: Knight2008 -> Knight 2008
        out = out.replace(Regex("""([A-Za-z])((?:19|20)\d{2})\b"""), "$1 $2")
        // Trailing single/double sequel digit attached to word (len>=3 before digit, e.g., ToyStory3 -> Toy Story 3)
        // Skip known stylizations like Se7en or M3GAN or release codecs
        out = out.replace(Regex("""([A-Za-z]{3,})(\d{1,2})(?=$|\s)""")) { mr ->
            val word = mr.groupValues[1]
            val num = mr.groupValues[2]
            val combinedLower = (word + num).lowercase(Locale.US)
            if (strictReleaseTokens.contains(combinedLower) || combinedLower == "mp4" || combinedLower == "mp3") {
                mr.value
            } else {
                "$word $num"
            }
        }
        return out
    }

    private fun buildQueryCandidates(
        primary: String,
        looseVariant: String,
        rawSource: String,
        folderFallback: String?,
        episodeTitleHint: String?
    ): List<String> {
        val out = LinkedHashSet<String>()

        fun addIfUseful(candidate: String) {
            val c = multiSpaceRegex.replace(candidate.trim().trim('-', ':', '|').trim(), " ")
            if (c.length >= 2 && (c.any { it.isLetterOrDigit() })) {
                out.add(c)
            }
        }

        addIfUseful(primary)
        if (looseVariant.isNotBlank()) addIfUseful(looseVariant)

        // Variant with punctuation normalized (& -> and, hyphens -> space, accents removed)
        val normalizedPunct = foldAccents(primary)
            .replace("&", " and ")
            .replace("+", " ")
            .replace(Regex("""[:/\\–—|]"""), " ")
            .replace('-', ' ')
        addIfUseful(normalizedPunct)

        // If title still contains parenthesized suffix like "(US)", also add without parens
        val noParens = anyParenRegex.replace(primary, " ")
        addIfUseful(noParens)

        // Split before colon or " - " (e.g. "Mad Max - Extended Cut" -> "Mad Max")
        val beforeSep = primary.split(Regex("""\s+[-–—:]\s+|:\s+"""), limit = 2).firstOrNull().orEmpty()
        addIfUseful(beforeSep)

        // Also try parent folder fallback if different
        if (!folderFallback.isNullOrBlank()) {
            val cleanedFolder = sanitizeMessyTitle(folderFallback, loose = true).first
            addIfUseful(cleanedFolder)
        }

        // Progressive suffix trim if messy trailing tokens stayed (max 2 trims, keep >= 2 words)
        val baseForTrim = (looseVariant.ifBlank { primary }).split(Regex("""\s+""")).filter { it.isNotBlank() }
        if (baseForTrim.size >= 3) {
            for (dropCount in 1..min(2, baseForTrim.size - 2)) {
                addIfUseful(baseForTrim.dropLast(dropCount).joinToString(" "))
            }
        }

        // Drop suspicious leading short alphanumeric/prefix noise token (e.g. "xd77 Interstellar" -> "Interstellar")
        if (baseForTrim.size >= 2) {
            val first = baseForTrim.first()
            val looksNoisyPrefix = (first.any { it.isDigit() } && first.any { it.isLetter() }) ||
                knownSceneGroups.contains(first.lowercase(Locale.US)) ||
                first.length == 1
            if (looksNoisyPrefix) {
                addIfUseful(baseForTrim.drop(1).joinToString(" "))
            }
        }

        if (!episodeTitleHint.isNullOrBlank() && out.isEmpty()) {
            addIfUseful(episodeTitleHint)
        }
        if (out.isEmpty()) {
            addIfUseful(rawSource)
        }

        return out.take(7)
    }

    private fun extractEpisodeTitleHint(
        sxeMatch: MatchResult?,
        sxeSource: String,
        animeMatch: MatchResult?
    ): String? {
        if (sxeMatch != null && sxeSource.isNotBlank()) {
            val after = sxeSource.substring(sxeMatch.range.last + 1)
            val cleaned = sanitizeMessyTitle(after, loose = true).first
            if (cleaned.length >= 2 && !cleaned.matches(Regex("""^\d+$"""))) {
                return cleaned
            }
        }
        if (animeMatch != null) return null
        return null
    }

    private fun extractImportedDisplayName(overview: String): String {
        val prefix = "Imported from device:"
        val idx = overview.indexOf(prefix, ignoreCase = true)
        if (idx < 0) return ""
        return overview.substring(idx + prefix.length).trim()
    }

    private fun extractUrlPathSegments(streamUrl: String): List<String> {
        val trimmed = streamUrl.trim()
        if (trimmed.isBlank()) return emptyList()
        val noQuery = trimmed.substringBefore('?').substringBefore('#')
        val pathPart = when {
            noQuery.contains("://") -> noQuery.substringAfter("://").substringAfter('/', "")
            else -> noQuery
        }
        if (pathPart.isBlank()) return emptyList()
        return pathPart.split('/', '\\')
            .map { seg -> decodeUrlEncodedIfNeeded(seg).trim() }
            .filter { it.isNotBlank() && !it.startsWith("primary:", ignoreCase = true) }
            .takeLast(4)
    }

    private fun extractFolderSeriesAndSeason(urlSegments: List<String>, rawTitle: String): Triple<String?, Int?, Int?>? {
        if (urlSegments.size < 2) return null
        for (i in urlSegments.size - 2 downTo 0) {
            val folder = urlSegments[i]
            val m = seasonDirRegex.matchEntire(folder)
            if (m != null) {
                val seasonNum = m.groupValues[1].toIntOrNull()
                val parentSeries = if (i > 0) {
                    val cand = urlSegments[i - 1]
                    if (cand.lowercase(Locale.US) !in genericMediaDirSet) sanitizeMessyTitle(cand, loose = true).first else null
                } else null
                val epNum = Regex("""^(?:[Ee](?:p(?:isode)?)?[\s._-]*)?0*(\d{1,3})\b""")
                    .find(rawTitle.trim())?.groupValues?.getOrNull(1)?.toIntOrNull()
                return Triple(parentSeries?.takeIf { it.isNotBlank() }, seasonNum, epNum)
            }
        }
        return null
    }

    private fun findSeriesFolderFromUrlSegments(urlSegments: List<String>): String? {
        if (urlSegments.size < 2) return null
        val dirs = urlSegments.dropLast(1)
        for (dir in dirs.asReversed()) {
            if (seasonDirRegex.matches(dir)) continue
            if (dir.lowercase(Locale.US) in genericMediaDirSet) continue
            val cleaned = sanitizeMessyTitle(dir, loose = true).first
            if (cleaned.length >= 2) return cleaned
        }
        return null
    }

    private fun extractYearOnly(raw: String): Int? {
        val normalized = raw.replace('.', ' ').replace('_', ' ')
        bracketYearRegex.find(normalized)?.groupValues?.getOrNull(1)?.toIntOrNull()
            ?.takeIf { it in 1920..2035 }?.let { return it }
        return bareYearRegex.findAll(normalized)
            .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull()?.takeIf { yr -> yr in 1920..2035 } }
            .lastOrNull()
    }

    private fun decodeUrlEncodedIfNeeded(text: String): String {
        if (!text.contains('%') && !(text.contains('+') && text.contains("http"))) return text
        return runCatching {
            URLDecoder.decode(text.replace("+", "%2B"), "UTF-8")
        }.getOrDefault(text)
    }

    fun foldAccents(input: String): String {
        if (input.all { it.code < 128 }) return input
        val normalized = Normalizer.normalize(input, Normalizer.Form.NFD)
        return normalized.replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
    }

    fun normalizeForMatch(input: String): String {
        return foldAccents(input)
            .lowercase(Locale.US)
            .replace("&", " and ")
            .replace(Regex("""['’`´]"""), "")
            .replace(Regex("""[^a-z0-9]+"""), " ")
            .trim()
    }

    fun levenshteinSimilarity(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1.0
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in 1..a.length) {
            curr[0] = i
            val ca = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (ca == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            System.arraycopy(curr, 0, prev, 0, b.length + 1)
        }
        return 1.0 - (prev[b.length].toDouble() / maxLen.toDouble())
    }

    fun scoreImdbMatch(
        candidateLabel: String,
        candidateQid: String,
        candidateYear: Int?,
        hasPoster: Boolean,
        rankIndex: Int,
        searchQuery: String,
        parsedQuery: ParsedMediaQuery
    ): Double {
        val normLabel = normalizeForMatch(candidateLabel)
        val normSearch = normalizeForMatch(searchQuery)
        val normPrimary = normalizeForMatch(parsedQuery.cleanTitle)
        if (normLabel.isBlank() || (normSearch.isBlank() && normPrimary.isBlank())) return Double.NEGATIVE_INFINITY

        val labelCompact = normLabel.replace(" ", "")
        val searchCompact = normSearch.replace(" ", "")
        val primaryCompact = normPrimary.replace(" ", "")

        val labelTokens = normLabel.split(' ').filter { it.isNotBlank() }.toSet()
        val searchTokens = normSearch.split(' ').filter { it.isNotBlank() }.toSet()
        val primaryTokens = normPrimary.split(' ').filter { it.isNotBlank() }.toSet()

        var titleScore = 0.0
        when {
            normLabel == normPrimary || labelCompact == primaryCompact -> titleScore = 72.0
            normLabel == normSearch || labelCompact == searchCompact -> titleScore = 62.0
            normLabel.startsWith(normPrimary) || normPrimary.startsWith(normLabel) -> titleScore = 44.0
            normLabel.startsWith(normSearch) || normSearch.startsWith(normLabel) -> titleScore = 38.0
            else -> {
                val bestCoverage = max(
                    tokenOverlapScore(primaryTokens, labelTokens),
                    tokenOverlapScore(searchTokens, labelTokens)
                )
                val bestEdit = max(
                    levenshteinSimilarity(normPrimary, normLabel),
                    levenshteinSimilarity(normSearch, normLabel)
                )
                val editBonus = if (bestEdit >= 0.72) bestEdit * 36.0 else bestEdit * 14.0
                titleScore = max(bestCoverage * 48.0, editBonus) + min(bestCoverage * 14.0, editBonus * 0.4)
            }
        }

        // Guard against matching totally unrelated titles when query was trimmed/noisy
        if (titleScore < 16.0) return -100.0

        val qid = candidateQid.trim().lowercase(Locale.US)
        val typeScore = if (parsedQuery.isGame) {
            when {
                qid.contains("videogame") || qid.contains("game") -> 48.0
                qid.contains("tv") -> -18.0
                else -> -8.0
            }
        } else if (parsedQuery.isSeries) {
            when {
                qid == "tvseries" || qid == "tvminiseries" || qid == "tv series" || qid == "tv mini series" -> 42.0
                qid.contains("tv") -> 24.0
                qid.contains("game") -> -28.0
                else -> -2.0
            }
        } else {
            when {
                qid == "movie" || qid == "tvmovie" || qid == "feature" || qid == "tv movie" -> 34.0
                qid == "short" || qid == "video" -> 16.0
                qid.contains("tvseries") || qid.contains("tv") -> 6.0
                qid.contains("game") -> -24.0
                else -> 4.0
            }
        }

        val yearScore = if (parsedQuery.year != null && candidateYear != null) {
            when (abs(parsedQuery.year - candidateYear)) {
                0 -> 28.0
                1 -> 14.0
                2 -> 4.0
                else -> -16.0
            }
        } else 0.0

        val posterBonus = if (hasPoster) 8.0 else 0.0
        val rankPenalty = rankIndex * 0.45

        return titleScore + typeScore + yearScore + posterBonus - rankPenalty
    }

    private fun tokenOverlapScore(queryTokens: Set<String>, labelTokens: Set<String>): Double {
        if (queryTokens.isEmpty() || labelTokens.isEmpty()) return 0.0
        val intersection = queryTokens.intersect(labelTokens).size.toDouble()
        if (intersection == 0.0) return 0.0
        val queryRecall = intersection / queryTokens.size.toDouble()
        val labelPrecision = intersection / labelTokens.size.toDouble()
        // Weighted F1 favoring recall on clean query tokens while penalizing extra mismatched words
        return (queryRecall * 0.65) + (labelPrecision * 0.35)
    }
}
