package com.telefam.forrum.backend.social

enum class ReportReason(val wireValue: String) {
    IMPERSONATION("IMPERSONATION"),
    HARASSMENT("HARASSMENT"),
    SPAM("SPAM"),
    INAPPROPRIATE_CONTENT("INAPPROPRIATE_CONTENT"),
    SCAM("SCAM"),
    OTHER("OTHER");

    companion object {
        fun fromWire(raw: String?): ReportReason? {
            val normalized = raw?.trim()?.uppercase() ?: return null
            return entries.firstOrNull { it.wireValue == normalized }
        }
    }
}

sealed interface SocialValidationResult<out T> {
    data class Valid<T>(val value: T) : SocialValidationResult<T>
    data class Invalid(val errorCode: String, val message: String) : SocialValidationResult<Nothing>
}

object SocialSafetyValidator {
    const val MAX_NICKNAME_LENGTH = 40
    const val MAX_REPORT_DETAILS_LENGTH = 500
    private val usernameRegex = Regex("^[a-z0-9._]{3,24}$")
    private val bidiOrControlRegex = Regex("[\\p{Cc}\\p{Cf}\\u202A-\\u202E\\u2066-\\u2069<>]")

    fun sanitizeNickname(raw: String?): String {
        if (raw == null) return ""
        return raw
            .replace(bidiOrControlRegex, "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(MAX_NICKNAME_LENGTH)
    }

    fun validateNickname(raw: String?): SocialValidationResult<String> {
        val cleaned = sanitizeNickname(raw)
        if (cleaned.isEmpty()) {
            return SocialValidationResult.Invalid("INVALID_NICKNAME", "Enter a nickname.")
        }
        if (cleaned.length > MAX_NICKNAME_LENGTH) {
            return SocialValidationResult.Invalid("INVALID_NICKNAME", "Max 40 characters.")
        }
        return SocialValidationResult.Valid(cleaned)
    }

    fun sanitizeReportDetails(raw: String?): String {
        if (raw == null) return ""
        return raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .filter { ch ->
                ch == '\n' || (!ch.isISOControl() &&
                    ch !in '\u202A'..'\u202E' &&
                    ch !in '\u2066'..'\u2069')
            }
            .replace(Regex("\\p{Cf}"), "")
            .trim()
            .take(MAX_REPORT_DETAILS_LENGTH)
    }

    fun sanitizeUsernameCandidate(raw: String?): String {
        if (raw == null) return ""
        return raw
            .trim()
            .removePrefix("@")
            .lowercase()
            .replace(bidiOrControlRegex, "")
            .trim()
    }

    fun validateImpersonatedUsername(raw: String?): SocialValidationResult<String> {
        val cleaned = sanitizeUsernameCandidate(raw)
        if (!usernameRegex.matches(cleaned)) {
            return SocialValidationResult.Invalid(
                "INVALID_USERNAME",
                "Enter a valid @username (3-24 letters, numbers, . or _)."
            )
        }
        return SocialValidationResult.Valid(cleaned)
    }
}
