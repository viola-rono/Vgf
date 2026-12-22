package com.telefam.forrum.data.profile

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class GenderOption(val wireValue: String) {
    MALE("male"),
    FEMALE("female"),
    NON_BINARY("non_binary"),
    PREFER_NOT_TO_SAY("prefer_not_to_say");

    companion object {
        fun fromWire(value: String?): GenderOption? =
            entries.firstOrNull { it.wireValue.equals(value, ignoreCase = true) }
    }
}

enum class ProfileValidationError {
    INVALID_NAME,
    INVALID_USERNAME,
    RESERVED_USERNAME,
    USERNAME_TAKEN,
    DOB_INVALID,
    DOB_UNDER_13,
    BIO_TOO_LONG
}

object ProfileValidator {
    const val MIN_NAME_LEN = 2
    const val MAX_NAME_LEN = 50
    const val MIN_USERNAME_LEN = 3
    const val MAX_USERNAME_LEN = 24
    const val MAX_BIO_LEN = 160
    const val MIN_AGE_YEARS = 13
    const val MAX_AGE_YEARS = 120

    private val usernameRegex = Regex("^[a-z0-9](?!.*[_.]{2})[a-z0-9._]{1,22}[a-z0-9]$")
    private val isoDateRegex = Regex("^\\d{4}-\\d{2}-\\d{2}$")

    // Strips control chars, zero-width/bidi spoofing characters, and HTML angle brackets.
    private val invisibleAndControlRegex = Regex("[\\p{Cntrl}\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]")
    private val htmlTagRegex = Regex("[<>]")

    private val reservedUsernames = setOf(
        "admin", "administrator", "root", "system", "support", "help", "security",
        "telefam", "forrum", "api", "auth", "profile", "settings", "moderator",
        "staff", "official", "null", "undefined", "me", "home", "explore"
    )

    fun sanitizeName(raw: String): String =
        raw.replace(invisibleAndControlRegex, "")
            .replace(htmlTagRegex, "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(MAX_NAME_LEN)

    fun sanitizeUsername(raw: String): String =
        raw.replace(invisibleAndControlRegex, "")
            .lowercase(Locale.US)
            .filter { it in 'a'..'z' || it in '0'..'9' || it == '.' || it == '_' }
            .take(MAX_USERNAME_LEN)

    fun sanitizeBio(raw: String): String {
        val cleaned = raw
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(Regex("[\\u0000-\\u0008\\u000B\\u000C\\u000E-\\u001F\\u007F]"), "")
            .replace(Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069\\uFEFF]"), "")
            .replace(htmlTagRegex, "")
            .replace(Regex("\\n{3,}"), "\n\n")
        return cleaned.take(MAX_BIO_LEN)
    }

    fun validateName(raw: String): ProfileValidationError? {
        val clean = sanitizeName(raw)
        if (clean.length !in MIN_NAME_LEN..MAX_NAME_LEN) return ProfileValidationError.INVALID_NAME
        if (clean.none { it.isLetterOrDigit() }) return ProfileValidationError.INVALID_NAME
        return null
    }

    fun validateUsername(raw: String): ProfileValidationError? {
        val clean = sanitizeUsername(raw)
        if (clean.length !in MIN_USERNAME_LEN..MAX_USERNAME_LEN) return ProfileValidationError.INVALID_USERNAME
        if (!usernameRegex.matches(clean)) return ProfileValidationError.INVALID_USERNAME
        if (clean in reservedUsernames) return ProfileValidationError.RESERVED_USERNAME
        return null
    }

    fun validateBio(raw: String): ProfileValidationError? {
        val clean = sanitizeBio(raw)
        return if (clean.length > MAX_BIO_LEN) ProfileValidationError.BIO_TOO_LONG else null
    }

    fun validateDateOfBirth(isoDate: String, nowMillis: Long = System.currentTimeMillis()): ProfileValidationError? {
        if (!isoDateRegex.matches(isoDate)) return ProfileValidationError.DOB_INVALID
        val parts = isoDate.split("-").map { it.toIntOrNull() ?: return ProfileValidationError.DOB_INVALID }
        val year = parts[0]
        val month = parts[1]
        val day = parts[2]
        if (month !in 1..12 || day !in 1..31) return ProfileValidationError.DOB_INVALID

        val birthCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            isLenient = false
            clear()
            set(year, month - 1, day)
        }
        val birthTime = runCatching { birthCal.timeInMillis }.getOrNull()
            ?: return ProfileValidationError.DOB_INVALID

        val today = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        if (birthTime > today.timeInMillis) return ProfileValidationError.DOB_INVALID

        var age = today.get(Calendar.YEAR) - birthCal.get(Calendar.YEAR)
        val todayMonth = today.get(Calendar.MONTH)
        val birthMonth = birthCal.get(Calendar.MONTH)
        if (todayMonth < birthMonth ||
            (todayMonth == birthMonth && today.get(Calendar.DAY_OF_MONTH) < birthCal.get(Calendar.DAY_OF_MONTH))
        ) {
            age--
        }

        return when {
            age < MIN_AGE_YEARS -> ProfileValidationError.DOB_UNDER_13
            age > MAX_AGE_YEARS -> ProfileValidationError.DOB_INVALID
            else -> null
        }
    }

    fun maxAllowedDobMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = nowMillis
            add(Calendar.YEAR, -MIN_AGE_YEARS)
        }.timeInMillis
    }

    fun minAllowedDobMillis(nowMillis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = nowMillis
            add(Calendar.YEAR, -MAX_AGE_YEARS)
        }.timeInMillis
    }

    fun formatMillisToIso(millis: Long): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(millis)
    }

    fun parseIsoToMillis(isoDate: String): Long? {
        if (!isoDateRegex.matches(isoDate)) return null
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
            isLenient = false
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return runCatching { sdf.parse(isoDate)?.time }.getOrNull()
    }

    fun formatIsoForDisplay(isoDate: String): String {
        val millis = parseIsoToMillis(isoDate) ?: return ""
        val sdf = SimpleDateFormat("MMM d, yyyy", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(millis)
    }
}
