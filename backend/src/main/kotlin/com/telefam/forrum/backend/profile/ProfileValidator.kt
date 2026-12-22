package com.telefam.forrum.backend.profile

import java.time.LocalDate
import java.time.Period
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

sealed interface ProfileFieldResult<out T> {
    data class Valid<T>(val value: T) : ProfileFieldResult<T>
    data class Invalid(val errorCode: String, val message: String) : ProfileFieldResult<Nothing>
}

data class ValidatedProfileUpdate(
    val displayName: String,
    val username: String,
    val dateOfBirth: LocalDate,
    val gender: String,
    val bio: String
)

/**
 * Server-authoritative sanitizer and validator for Telefam profiles.
 * Mirrors client rules so forged or direct API requests are strictly enforced.
 */
object ProfileValidator {
    const val NAME_MIN_LENGTH = 2
    const val NAME_MAX_LENGTH = 50
    const val USERNAME_MIN_LENGTH = 3
    const val USERNAME_MAX_LENGTH = 24
    const val BIO_MAX_LENGTH = 160
    const val MIN_AGE_YEARS = 13
    const val MAX_AGE_YEARS = 120

    val ALLOWED_GENDERS = setOf("male", "female", "non_binary", "prefer_not_to_say")

    private val USERNAME_REGEX = Regex("^[a-z0-9._]{3,24}$")
    private val CONSECUTIVE_PUNCT_REGEX = Regex("[._]{2,}")
    private val CONTROL_AND_BIDI_REGEX = Regex("[\\p{Cc}\\p{Cf}\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069]")
    private val BIO_CONTROL_AND_BIDI_REGEX = Regex("[\\p{Cc}&&[^\\r\\n\\t]]|[\\p{Cf}\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069]")
    private val MULTI_SPACE_REGEX = Regex("\\s+")
    private val MULTI_NEWLINE_REGEX = Regex("\\n{3,}")
    private val STRICT_ISO_DATE = DateTimeFormatter.ofPattern("uuuu-MM-dd")
        .withResolverStyle(ResolverStyle.STRICT)

    private val RESERVED_USERNAMES = setOf(
        "admin", "administrator", "root", "system", "support", "help", "security",
        "telefam", "forrum", "official", "staff", "moderator", "mod", "owner",
        "api", "auth", "login", "signup", "profile", "settings", "billing",
        "payments", "stars", "verified", "null", "undefined", "me", "home"
    )

    fun sanitizeName(raw: String): String =
        raw.replace(CONTROL_AND_BIDI_REGEX, "")
            .replace("<", "")
            .replace(">", "")
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()

    fun sanitizeUsername(raw: String): String =
        raw.replace(CONTROL_AND_BIDI_REGEX, "")
            .trim()
            .removePrefix("@")
            .lowercase()

    fun sanitizeBio(raw: String): String =
        raw.replace("\r\n", "\n")
            .replace("\r", "\n")
            .replace(BIO_CONTROL_AND_BIDI_REGEX, "")
            .replace("<", "")
            .replace(">", "")
            .replace(MULTI_NEWLINE_REGEX, "\n\n")
            .trim()

    fun validateName(raw: String): ProfileFieldResult<String> {
        val cleaned = sanitizeName(raw)
        if (cleaned.length < NAME_MIN_LENGTH) {
            return ProfileFieldResult.Invalid("INVALID_NAME", "Name must be 2 to 50 characters.")
        }
        if (cleaned.length > NAME_MAX_LENGTH) {
            return ProfileFieldResult.Invalid("INVALID_NAME", "Name must be 2 to 50 characters.")
        }
        return ProfileFieldResult.Valid(cleaned)
    }

    fun validateUsername(raw: String): ProfileFieldResult<String> {
        val cleaned = sanitizeUsername(raw)
        if (cleaned.length !in USERNAME_MIN_LENGTH..USERNAME_MAX_LENGTH) {
            return ProfileFieldResult.Invalid("INVALID_USERNAME", "Username must be 3 to 24 characters.")
        }
        if (!USERNAME_REGEX.matches(cleaned)) {
            return ProfileFieldResult.Invalid("INVALID_USERNAME", "Use lowercase letters, numbers, dots, or underscores.")
        }
        if (cleaned.startsWith('.') || cleaned.startsWith('_') || cleaned.endsWith('.') || cleaned.endsWith('_')) {
            return ProfileFieldResult.Invalid("INVALID_USERNAME", "Username cannot start or end with a dot or underscore.")
        }
        if (CONSECUTIVE_PUNCT_REGEX.containsMatchIn(cleaned)) {
            return ProfileFieldResult.Invalid("INVALID_USERNAME", "Username cannot contain consecutive dots or underscores.")
        }
        if (cleaned in RESERVED_USERNAMES) {
            return ProfileFieldResult.Invalid("USERNAME_RESERVED", "This username is reserved.")
        }
        return ProfileFieldResult.Valid(cleaned)
    }

    fun validateDateOfBirth(
        isoDate: String,
        todayUtc: LocalDate = LocalDate.now(ZoneOffset.UTC)
    ): ProfileFieldResult<LocalDate> {
        val trimmed = isoDate.trim()
        val parsed = runCatching { LocalDate.parse(trimmed, STRICT_ISO_DATE) }.getOrNull()
            ?: return ProfileFieldResult.Invalid("INVALID_DOB", "Enter a valid date of birth.")

        if (parsed.isAfter(todayUtc)) {
            return ProfileFieldResult.Invalid("INVALID_DOB", "Date of birth cannot be in the future.")
        }

        val age = Period.between(parsed, todayUtc).years
        if (age < MIN_AGE_YEARS) {
            return ProfileFieldResult.Invalid("UNDERAGE", "You must be at least 13 years old.")
        }
        if (age > MAX_AGE_YEARS) {
            return ProfileFieldResult.Invalid("INVALID_DOB", "Enter a valid date of birth.")
        }
        return ProfileFieldResult.Valid(parsed)
    }

    fun validateGender(raw: String): ProfileFieldResult<String> {
        val normalized = raw.trim().lowercase()
        if (normalized !in ALLOWED_GENDERS) {
            return ProfileFieldResult.Invalid("INVALID_GENDER", "Select a valid gender option.")
        }
        return ProfileFieldResult.Valid(normalized)
    }

    fun validateBio(raw: String): ProfileFieldResult<String> {
        val cleaned = sanitizeBio(raw)
        if (cleaned.length > BIO_MAX_LENGTH) {
            return ProfileFieldResult.Invalid("INVALID_BIO", "Bio must be 160 characters or fewer.")
        }
        return ProfileFieldResult.Valid(cleaned)
    }

    fun validateAll(
        displayName: String,
        username: String,
        dateOfBirth: String,
        gender: String,
        bio: String,
        todayUtc: LocalDate = LocalDate.now(ZoneOffset.UTC)
    ): ProfileFieldResult<ValidatedProfileUpdate> {
        val name = when (val r = validateName(displayName)) {
            is ProfileFieldResult.Valid -> r.value
            is ProfileFieldResult.Invalid -> return r
        }
        val user = when (val r = validateUsername(username)) {
            is ProfileFieldResult.Valid -> r.value
            is ProfileFieldResult.Invalid -> return r
        }
        val dob = when (val r = validateDateOfBirth(dateOfBirth, todayUtc)) {
            is ProfileFieldResult.Valid -> r.value
            is ProfileFieldResult.Invalid -> return r
        }
        val gen = when (val r = validateGender(gender)) {
            is ProfileFieldResult.Valid -> r.value
            is ProfileFieldResult.Invalid -> return r
        }
        val cleanBio = when (val r = validateBio(bio)) {
            is ProfileFieldResult.Valid -> r.value
            is ProfileFieldResult.Invalid -> return r
        }
        return ProfileFieldResult.Valid(ValidatedProfileUpdate(name, user, dob, gen, cleanBio))
    }
}
