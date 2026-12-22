package com.telefam.forrum.backend.contacts

import java.time.ZoneId
import java.util.Locale

enum class ContactsTab(val wireValue: String) {
    ALL("all"),
    FOLLOWERS("followers"),
    FOLLOWING("following");

    companion object {
        fun fromWire(raw: String?): ContactsTab =
            entries.firstOrNull { it.wireValue == raw?.trim()?.lowercase(Locale.ROOT) } ?: ALL
    }
}

enum class ContactsSort(val wireValue: String) {
    DEFAULT("default"),
    NEARBY("nearby"),
    RECENT("recent"),
    NAME("name");

    companion object {
        fun fromWire(raw: String?): ContactsSort =
            entries.firstOrNull { it.wireValue == raw?.trim()?.lowercase(Locale.ROOT) } ?: DEFAULT
    }
}

enum class RelationshipState(val wireValue: String) {
    NONE("none"),
    FOLLOWING("following"),
    FOLLOW_BACK("follow_back"),
    FRIENDS("friends")
}

enum class FollowAction(val wireValue: String) {
    FOLLOW("follow"),
    UNFOLLOW("unfollow");

    companion object {
        fun fromWire(raw: String?): FollowAction? =
            entries.firstOrNull { it.wireValue == raw?.trim()?.lowercase(Locale.ROOT) }
    }
}

data class DiscoverySignals(
    val countryIso: String?,
    val timezoneId: String?,
    val languageTag: String?
)

/**
 * Strict server-side allowlist sanitization for Contacts search, pagination,
 * sort parameters, and coarse device signals.
 */
object ContactsValidator {

    private val countryIsoRegex = Regex("^[A-Z]{2}$")
    private val languageTagRegex = Regex("^[a-z]{2,3}(-[A-Za-z0-9]{2,8})?$")
    private val knownTimezones: Set<String> by lazy { ZoneId.getAvailableZoneIds() }
    private val controlCharsRegex = Regex("[\\p{Cntrl}]")

    const val MAX_SEARCH_LENGTH = 64
    const val DEFAULT_LIMIT = 30
    const val MAX_LIMIT = 50
    const val MAX_OFFSET = 2000

    fun sanitizeSearchQuery(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val cleaned = raw
            .replace(controlCharsRegex, "")
            .trim()
            .take(MAX_SEARCH_LENGTH)
        // Strip leading @ so users can search "@username" or "username" seamlessly.
        return cleaned.removePrefix("@").trim()
    }

    /**
     * Escapes SQL LIKE wildcards so search text can only match literal characters.
     */
    fun escapeSqlLikePattern(sanitized: String): String {
        val escaped = sanitized
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        return "%$escaped%"
    }

    fun clampLimit(raw: Int?): Int = (raw ?: DEFAULT_LIMIT).coerceIn(1, MAX_LIMIT)

    fun clampOffset(raw: Int?): Int = (raw ?: 0).coerceIn(0, MAX_OFFSET)

    fun sanitizeCountryIso(raw: String?): String? {
        val upper = raw?.trim()?.uppercase(Locale.ROOT) ?: return null
        return upper.takeIf { countryIsoRegex.matches(it) }
    }

    fun sanitizeTimezoneId(raw: String?): String? {
        val candidate = raw?.trim().orEmpty()
        if (candidate.length !in 2..64) return null
        return candidate.takeIf { it in knownTimezones }
    }

    fun sanitizeLanguageTag(raw: String?): String? {
        val candidate = raw?.trim()?.replace('_', '-').orEmpty()
        if (candidate.isEmpty() || candidate.length > 16) return null
        val parts = candidate.split('-', limit = 2)
        val normalized = if (parts.size == 2) {
            "${parts[0].lowercase(Locale.ROOT)}-${parts[1].uppercase(Locale.ROOT)}"
        } else {
            parts[0].lowercase(Locale.ROOT)
        }
        return normalized.takeIf { languageTagRegex.matches(it) }
    }

    fun sanitizeSignals(
        countryIso: String?,
        timezoneId: String?,
        languageTag: String?,
        geoCountryHeader: String? = null
    ): DiscoverySignals {
        // Prefer server-side proxy geo country header if present, otherwise validated device ISO.
        val resolvedCountry = sanitizeCountryIso(geoCountryHeader) ?: sanitizeCountryIso(countryIso)
        return DiscoverySignals(
            countryIso = resolvedCountry,
            timezoneId = sanitizeTimezoneId(timezoneId),
            languageTag = sanitizeLanguageTag(languageTag)
        )
    }

    fun isValidIdempotencyKey(raw: String?): Boolean {
        val trimmed = raw?.trim().orEmpty()
        return trimmed.length in 8..128 && trimmed.all {
            it.isLetterOrDigit() || it == '-' || it == '_' || it == ':'
        }
    }
}
