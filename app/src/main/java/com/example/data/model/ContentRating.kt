package com.example.data.model

import java.util.Locale

enum class ContentRatingLimit(
    val wireValue: String,
    val label: String,
    val rank: Int
) {
    G("G", "G", 1),
    PG("PG", "PG", 2),
    PG_13("PG-13", "PG-13", 3),
    R("R", "R", 4),
    NC_17("NC-17", "NC-17", 5);

    companion object {
        fun fromWire(raw: String?): ContentRatingLimit {
            val norm = raw.orEmpty().trim().uppercase(Locale.US)
                .replace('_', '-')
                .replace(" ", "")
            return when (norm) {
                "G" -> G
                "PG" -> PG
                "PG-13", "PG13" -> PG_13
                "R" -> R
                "NC-17", "NC17" -> NC_17
                else -> NC_17
            }
        }

        fun normalizeItemRating(raw: String?): String {
            val cleaned = raw.orEmpty().trim().uppercase(Locale.US)
                .replace('_', '-')
                .replace(Regex("""\s+"""), " ")
            if (cleaned.isBlank()) return ""
            return when (cleaned) {
                "G", "TV-G", "TVG", "TV-Y", "TVY", "TV-Y7", "TVY7", "TV-Y7-FV", "ALL", "APPROVED", "PASSED" -> "G"
                "PG", "TV-PG", "TVPG", "GP" -> "PG"
                "PG-13", "PG13", "PG 13", "TV-14", "TV14" -> "PG-13"
                "R", "TV-MA", "TVMA", "M" -> "R"
                "NC-17", "NC17", "NC 17", "X", "AO" -> "NC-17"
                "NR", "UNRATED", "NOT RATED", "N/A", "NONE" -> ""
                else -> {
                    val noHyphen = cleaned.replace("-", "").replace(" ", "")
                    when (noHyphen) {
                        "G", "TVG", "TVY", "TVY7" -> "G"
                        "PG", "TVPG" -> "PG"
                        "PG13", "TV14" -> "PG-13"
                        "R", "TVMA" -> "R"
                        "NC17", "X", "AO" -> "NC-17"
                        else -> ""
                    }
                }
            }
        }

        fun itemRank(raw: String?): Int? {
            val norm = normalizeItemRating(raw)
            if (norm.isBlank()) return null
            return entries.firstOrNull { it.wireValue == norm }?.rank
        }

        fun isAllowed(itemRating: String?, maxRating: ContentRatingLimit): Boolean {
            if (maxRating == NC_17) return true
            val rank = itemRank(itemRating) ?: return true
            return rank <= maxRating.rank
        }
    }
}

data class HostProfile(
    val serverId: String,
    val id: String,
    val name: String,
    val maxRating: ContentRatingLimit = ContentRatingLimit.NC_17,
    val avatarColorHex: String = "#00E5FF",
    val isDefault: Boolean = false,
    val isActiveOnHost: Boolean = false,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
) {
    val compositeKey: String
        get() = "${serverId}_$id"

    val initial: String
        get() = name.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "P"

    val isPg13OrLower: Boolean
        get() = maxRating.rank <= ContentRatingLimit.PG_13.rank
}
