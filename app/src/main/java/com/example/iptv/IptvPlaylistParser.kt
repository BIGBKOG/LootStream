package com.example.iptv

import com.example.data.model.EpgProgram
import com.example.data.model.IptvChannel
import com.example.data.model.IptvSourceType
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class ParsedM3uPlaylist(
    val channels: List<IptvChannel>,
    val embeddedXmltvUrl: String = ""
)

data class ParsedXmlGuide(
    val channels: List<IptvChannel>,
    val programs: List<EpgProgram>
)

object IptvPlaylistParser {

    private val attrRegex = Regex("""([a-zA-Z0-9_-]+)\s*=\s*"([^"]*)"""")

    /**
     * Parses .m3u / .m3u8 playlists (both IPTV channel playlists and single HLS live .m3u8 streams).
     */
    fun parseM3u(
        rawContent: String,
        sourceId: String,
        sourceName: String,
        sourceType: IptvSourceType,
        originalUrl: String = ""
    ): ParsedM3uPlaylist {
        val cleaned = rawContent.removePrefix("\uFEFF")
        val lines = cleaned.lineSequence().map { it.trim() }.toList()
        if (lines.isEmpty()) return ParsedM3uPlaylist(emptyList())

        // Detect if this is an HLS media/master playlist (.m3u8) rather than a multi-channel IPTV .m3u list
        val isHlsStreamPlaylist = lines.any {
            it.startsWith("#EXT-X-STREAM-INF", ignoreCase = true) ||
                it.startsWith("#EXT-X-TARGETDURATION", ignoreCase = true) ||
                it.startsWith("#EXT-X-MEDIA-SEQUENCE", ignoreCase = true)
        }
        if (isHlsStreamPlaylist && isSupportedStreamUrl(originalUrl)) {
            val singleChannel = IptvChannel(
                id = stableChannelId(sourceId, "1", sourceName, originalUrl),
                sourceId = sourceId,
                channelNumber = "1",
                name = sourceName.ifBlank { "Live HLS Stream" },
                streamUrl = originalUrl.trim(),
                groupTitle = "HLS Live",
                isHd = originalUrl.contains("1080") || originalUrl.contains("hd", ignoreCase = true),
                sourceType = sourceType,
                sortOrder = 0
            )
            return ParsedM3uPlaylist(listOf(singleChannel))
        }

        var embeddedXmltv = ""
        val firstHeader = lines.firstOrNull { it.startsWith("#EXTM3U", ignoreCase = true) }
        if (firstHeader != null) {
            val headerAttrs = parseAttributes(firstHeader)
            embeddedXmltv = (
                headerAttrs["url-tvg"]
                    ?: headerAttrs["x-tvg-url"]
                    ?: headerAttrs["tvg-url"]
                    ?: ""
                ).split(",").firstOrNull()?.trim().orEmpty()
        }

        val channels = mutableListOf<IptvChannel>()
        var pendingName = ""
        var pendingTvgId = ""
        var pendingTvgName = ""
        var pendingLogo = ""
        var pendingGroup = "Live TV"
        var pendingNumber = ""
        var pendingUserAgent = ""
        var pendingReferer = ""
        var hasExtInf = false

        for (line in lines) {
            if (line.isBlank()) continue
            when {
                line.startsWith("#EXTINF:", ignoreCase = true) -> {
                    hasExtInf = true
                    val attrs = parseAttributes(line)
                    pendingTvgId = attrs["tvg-id"] ?: attrs["channel-id"] ?: ""
                    pendingTvgName = attrs["tvg-name"] ?: ""
                    pendingLogo = attrs["tvg-logo"] ?: ""
                    pendingGroup = attrs["group-title"]?.takeIf { it.isNotBlank() } ?: "Live TV"
                    pendingNumber = attrs["tvg-chno"] ?: attrs["chno"] ?: attrs["channel-number"] ?: ""
                    // Channel title is after the last unquoted comma
                    pendingName = extractExtInfTitle(line).ifBlank { pendingTvgName }
                }
                line.startsWith("#EXTGRP:", ignoreCase = true) -> {
                    val grp = line.substringAfter(":").trim()
                    if (grp.isNotBlank()) pendingGroup = grp
                }
                line.startsWith("#EXTVLCOPT:", ignoreCase = true) -> {
                    val opt = line.substringAfter(":").trim()
                    when {
                        opt.startsWith("http-user-agent=", ignoreCase = true) -> {
                            pendingUserAgent = opt.substringAfter("=").trim()
                        }
                        opt.startsWith("http-referrer=", ignoreCase = true) ||
                            opt.startsWith("http-referer=", ignoreCase = true) -> {
                            pendingReferer = opt.substringAfter("=").trim()
                        }
                    }
                }
                line.startsWith("#") -> {
                    // Other comment/directive
                }
                else -> {
                    val rawUrl = line.trim()
                    val url = if (rawUrl.startsWith("/") &&
                        (originalUrl.startsWith("http://", ignoreCase = true) || originalUrl.startsWith("https://", ignoreCase = true))
                    ) {
                        runCatching {
                            val parsedOrig = java.net.URI(originalUrl)
                            val portPart = if (parsedOrig.port != -1) ":${parsedOrig.port}" else ""
                            "${parsedOrig.scheme}://${parsedOrig.host}$portPart$rawUrl"
                        }.getOrDefault(rawUrl)
                    } else {
                        rawUrl
                    }
                    if (isSupportedStreamUrl(url)) {
                        val idx = channels.size
                        val resolvedName = pendingName.ifBlank {
                            if (hasExtInf) "Channel ${idx + 1}"
                            else deriveNameFromUrl(url, idx + 1)
                        }
                        val chNum = pendingNumber.ifBlank { (idx + 1).toString() }
                        val isHd = resolvedName.contains("HD", ignoreCase = true) ||
                            resolvedName.contains("1080") ||
                            resolvedName.contains("4K", ignoreCase = true) ||
                            resolvedName.contains("FHD", ignoreCase = true)
                        channels.add(
                            IptvChannel(
                                id = stableChannelId(sourceId, chNum, resolvedName, url),
                                sourceId = sourceId,
                                channelNumber = chNum,
                                name = resolvedName,
                                streamUrl = url,
                                logoUrl = pendingLogo,
                                groupTitle = pendingGroup.ifBlank { "Live TV" },
                                tvgId = pendingTvgId.ifBlank { resolvedName.lowercase(Locale.US) },
                                tvgName = pendingTvgName.ifBlank { resolvedName },
                                isHd = isHd,
                                sourceType = sourceType,
                                userAgent = pendingUserAgent,
                                referer = pendingReferer,
                                sortOrder = idx
                            )
                        )
                    }
                    // Reset pending metadata after consuming stream URL
                    pendingName = ""
                    pendingTvgId = ""
                    pendingTvgName = ""
                    pendingLogo = ""
                    pendingGroup = "Live TV"
                    pendingNumber = ""
                    pendingUserAgent = ""
                    pendingReferer = ""
                    hasExtInf = false
                }
            }
        }

        return ParsedM3uPlaylist(
            channels = channels.distinctBy { it.id },
            embeddedXmltvUrl = embeddedXmltv
        )
    }

    /**
     * Parses XMLTV (.xml) guide files AND generic XML IPTV channel list files (e.g., HDHomeRun lineup.xml or custom XML channel playlists).
     * Uses XmlPullParser with external entity expansion disabled for XXE safety.
     */
    fun parseXml(
        rawXml: String,
        sourceId: String,
        sourceType: IptvSourceType
    ): ParsedXmlGuide {
        val cleaned = rawXml.removePrefix("\uFEFF").trim()
        if (cleaned.isEmpty()) return ParsedXmlGuide(emptyList(), emptyList())

        val factory = XmlPullParserFactory.newInstance().apply {
            isNamespaceAware = false
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", false) }
        }
        val parser = factory.newPullParser()
        parser.setInput(StringReader(cleaned))

        val channels = mutableListOf<IptvChannel>()
        val programs = mutableListOf<EpgProgram>()

        // Channel tracking state (handles XMLTV <channel>, HDHomeRun <Program>, and generic <item>/<channel>)
        var inChannel = false
        var chIdAttr = ""
        var chName = ""
        var chNumber = ""
        var chUrl = ""
        var chLogo = ""
        var chGroup = "Live TV"
        var chIsHd = false

        // Programme tracking state (XMLTV <programme>)
        var inProgramme = false
        var progChannelId = ""
        var progStartMs = 0L
        var progEndMs = 0L
        var progTitle = ""
        var progSubTitle = ""
        var progDesc = ""
        var progCategory = ""
        var progIcon = ""

        var currentTag = ""
        val nowCutoffMs = System.currentTimeMillis() - 6L * 3600L * 1000L
        val maxFutureMs = System.currentTimeMillis() + 7L * 24L * 3600L * 1000L

        var eventType = parser.eventType
        while (eventType != XmlPullParser.END_DOCUMENT) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name?.lowercase(Locale.US).orEmpty()
                    currentTag = tag
                    when (tag) {
                        "channel", "program", "item" -> {
                            // Note: HDHomeRun lineup.xml uses <Program><GuideNumber>..<GuideName>..<URL>..</Program>
                            if (!inProgramme) {
                                inChannel = true
                                chIdAttr = parser.getAttributeValue(null, "id")
                                    ?: parser.getAttributeValue(null, "tvg-id")
                                    ?: ""
                                chName = parser.getAttributeValue(null, "name")
                                    ?: parser.getAttributeValue(null, "title")
                                    ?: ""
                                chNumber = parser.getAttributeValue(null, "number")
                                    ?: parser.getAttributeValue(null, "chno")
                                    ?: ""
                                chUrl = parser.getAttributeValue(null, "url")
                                    ?: parser.getAttributeValue(null, "stream")
                                    ?: parser.getAttributeValue(null, "src")
                                    ?: ""
                                chLogo = parser.getAttributeValue(null, "logo")
                                    ?: parser.getAttributeValue(null, "icon")
                                    ?: ""
                                chGroup = parser.getAttributeValue(null, "group")
                                    ?: parser.getAttributeValue(null, "category")
                                    ?: "Live TV"
                                chIsHd = false
                            }
                        }
                        "programme" -> {
                            inProgramme = true
                            progChannelId = parser.getAttributeValue(null, "channel").orEmpty().trim()
                            progStartMs = parseXmltvTimestamp(parser.getAttributeValue(null, "start"))
                            progEndMs = parseXmltvTimestamp(parser.getAttributeValue(null, "stop"))
                            progTitle = ""
                            progSubTitle = ""
                            progDesc = ""
                            progCategory = ""
                            progIcon = ""
                        }
                        "icon" -> {
                            val src = parser.getAttributeValue(null, "src").orEmpty().trim()
                            if (src.isNotBlank()) {
                                if (inProgramme) progIcon = src
                                else if (inChannel && chLogo.isBlank()) chLogo = src
                            }
                        }
                    }
                }
                XmlPullParser.TEXT -> {
                    val text = parser.text?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        if (inProgramme) {
                            when (currentTag) {
                                "title" -> if (progTitle.isBlank()) progTitle = text
                                "sub-title", "subtitle" -> if (progSubTitle.isBlank()) progSubTitle = text
                                "desc", "description" -> if (progDesc.isBlank()) progDesc = text
                                "category" -> if (progCategory.isBlank()) progCategory = text
                            }
                        } else if (inChannel) {
                            when (currentTag) {
                                "display-name", "name", "guidename", "title" -> {
                                    if (chName.isBlank()) {
                                        chName = text
                                    } else if (chNumber.isBlank() && text.all { it.isDigit() || it == '.' }) {
                                        chNumber = text
                                    }
                                }
                                "guidenumber", "number", "channel-number", "lcn" -> {
                                    if (chNumber.isBlank()) chNumber = text
                                }
                                "url", "stream", "stream_url", "streamurl", "link", "m3u8" -> {
                                    if (chUrl.isBlank() && isSupportedStreamUrl(text)) chUrl = text
                                }
                                "logo", "tvg-logo", "poster" -> {
                                    if (chLogo.isBlank()) chLogo = text
                                }
                                "group", "group-title", "category" -> {
                                    if (chGroup == "Live TV") chGroup = text
                                }
                                "hd" -> {
                                    chIsHd = text == "1" || text.equals("true", ignoreCase = true)
                                }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name?.lowercase(Locale.US).orEmpty()
                    if (tag == "programme" && inProgramme) {
                        if (progChannelId.isNotBlank() && progTitle.isNotBlank() && progStartMs > 0L) {
                            val effectiveEnd = if (progEndMs > progStartMs) progEndMs else progStartMs + 30L * 60_000L
                            if (effectiveEnd >= nowCutoffMs && progStartMs <= maxFutureMs && programs.size < 15_000) {
                                programs.add(
                                    EpgProgram(
                                        id = stableProgramId(sourceId, progChannelId, progStartMs, progTitle),
                                        sourceId = sourceId,
                                        channelTvgId = progChannelId,
                                        title = progTitle,
                                        subtitle = progSubTitle,
                                        description = progDesc,
                                        category = progCategory,
                                        startTimeMs = progStartMs,
                                        endTimeMs = effectiveEnd,
                                        iconUrl = progIcon
                                    )
                                )
                            }
                        }
                        inProgramme = false
                    } else if ((tag == "channel" || tag == "program" || tag == "item") && inChannel) {
                        val effectiveName = chName.ifBlank { chIdAttr }
                        if (effectiveName.isNotBlank() && isSupportedStreamUrl(chUrl)) {
                            val idx = channels.size
                            val num = chNumber.ifBlank { (idx + 1).toString() }
                            channels.add(
                                IptvChannel(
                                    id = stableChannelId(sourceId, num, effectiveName, chUrl),
                                    sourceId = sourceId,
                                    channelNumber = num,
                                    name = effectiveName,
                                    streamUrl = chUrl,
                                    logoUrl = chLogo,
                                    groupTitle = chGroup.ifBlank { "Live TV" },
                                    tvgId = chIdAttr.ifBlank { effectiveName.lowercase(Locale.US) },
                                    tvgName = effectiveName,
                                    isHd = chIsHd || effectiveName.contains("HD", ignoreCase = true),
                                    sourceType = sourceType,
                                    sortOrder = idx
                                )
                            )
                        }
                        inChannel = false
                    }
                    currentTag = ""
                }
            }
            eventType = parser.next()
        }

        return ParsedXmlGuide(
            channels = channels.distinctBy { it.id },
            programs = programs.distinctBy { it.id }
        )
    }

    fun isSupportedStreamUrl(url: String): Boolean {
        val u = url.trim()
        return u.startsWith("http://", ignoreCase = true) ||
            u.startsWith("https://", ignoreCase = true) ||
            u.startsWith("rtsp://", ignoreCase = true) ||
            u.startsWith("rtmp://", ignoreCase = true) ||
            u.startsWith("udp://", ignoreCase = true)
    }

    private fun parseAttributes(line: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        attrRegex.findAll(line).forEach { m ->
            val key = m.groupValues[1].lowercase(Locale.US)
            val value = m.groupValues[2].trim()
            result[key] = value
        }
        return result
    }

    private fun extractExtInfTitle(line: String): String {
        var inQuotes = false
        var lastComma = -1
        for (i in line.indices) {
            val ch = line[i]
            if (ch == '"') inQuotes = !inQuotes
            else if (ch == ',' && !inQuotes) lastComma = i
        }
        return if (lastComma >= 0 && lastComma + 1 < line.length) {
            line.substring(lastComma + 1).trim()
        } else {
            ""
        }
    }

    private fun deriveNameFromUrl(url: String, fallbackIndex: Int): String {
        val seg = url.substringBefore('?').substringAfterLast('/').substringBeforeLast('.')
        return seg.replace('_', ' ').replace('-', ' ').trim().ifBlank { "Channel $fallbackIndex" }
    }

    /**
     * Parses XMLTV timestamps such as "20261216140000 +0000" or "20261216140000 -0800" or "20261216140000".
     */
    fun parseXmltvTimestamp(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        val trimmed = raw.trim()
        val formats = listOf(
            "yyyyMMddHHmmss Z",
            "yyyyMMddHHmmssZ",
            "yyyyMMddHHmm Z",
            "yyyyMMddHHmmss",
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            "yyyy-MM-dd'T'HH:mm:ssZ"
        )
        for (pattern in formats) {
            runCatching {
                val sdf = SimpleDateFormat(pattern, Locale.US)
                if (!pattern.contains("Z")) {
                    sdf.timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(trimmed)
                if (parsed != null) return parsed.time
            }
        }
        return 0L
    }

    private fun stableChannelId(sourceId: String, chNum: String, name: String, url: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest("$sourceId|$chNum|$name|$url".toByteArray(Charsets.UTF_8))
        return "ch_" + digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun stableProgramId(sourceId: String, chId: String, startMs: Long, title: String): String {
        val digest = MessageDigest.getInstance("SHA-1")
            .digest("$sourceId|$chId|$startMs|$title".toByteArray(Charsets.UTF_8))
        return "epg_" + digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
