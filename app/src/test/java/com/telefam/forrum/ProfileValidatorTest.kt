package com.telefam.forrum

import com.telefam.forrum.data.profile.ProfileImageProcessor
import com.telefam.forrum.data.profile.ProfileValidationError
import com.telefam.forrum.data.profile.ProfileValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ProfileValidatorTest {

    private fun utcMillis(year: Int, month: Int, day: Int): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month - 1, day)
        }.timeInMillis
    }

    @Test
    fun sanitizeNameStripsControlBidiAndTags() {
        val cleaned = ProfileValidator.sanitizeName("  \u202E<b>Taylor\u200B  Morgan</b>  ")
        assertEquals("bTaylor Morgan/b", cleaned)
        assertNull(ProfileValidator.validateName("Taylor Morgan"))
        assertEquals(ProfileValidationError.INVALID_NAME, ProfileValidator.validateName("A"))
        assertEquals(ProfileValidationError.INVALID_NAME, ProfileValidator.validateName("..."))
    }

    @Test
    fun usernameEnforcesFormatAndReservedList() {
        assertNull(ProfileValidator.validateUsername("tele_dev.01"))
        assertEquals("tele_dev.01", ProfileValidator.sanitizeUsername("Tele_Dev.01!"))
        assertEquals(ProfileValidationError.RESERVED_USERNAME, ProfileValidator.validateUsername("admin"))
        assertEquals(ProfileValidationError.INVALID_USERNAME, ProfileValidator.validateUsername("ab"))
        assertEquals(ProfileValidationError.INVALID_USERNAME, ProfileValidator.validateUsername("bad..name"))
        assertEquals(ProfileValidationError.INVALID_USERNAME, ProfileValidator.validateUsername(".leading"))
    }

    @Test
    fun dateOfBirthEnforcesMinimumAge13AndValidCalendar() {
        val ref = utcMillis(2026, 12, 22)
        assertNull(ProfileValidator.validateDateOfBirth("2013-12-22", ref))
        assertEquals(ProfileValidationError.DOB_UNDER_13, ProfileValidator.validateDateOfBirth("2013-12-23", ref))
        assertEquals(ProfileValidationError.DOB_INVALID, ProfileValidator.validateDateOfBirth("2027-01-01", ref))
        assertEquals(ProfileValidationError.DOB_INVALID, ProfileValidator.validateDateOfBirth("2010-02-30", ref))
        assertEquals(ProfileValidationError.DOB_INVALID, ProfileValidator.validateDateOfBirth("1890-01-01", ref))
    }

    @Test
    fun bioSanitizesAndEnforces160CharacterCap() {
        val longBio = "x".repeat(200)
        assertEquals(160, ProfileValidator.sanitizeBio(longBio).length)
        assertEquals("Line1\n\nLine2", ProfileValidator.sanitizeBio("Line1\r\n\r\n\r\nLine2"))
        assertEquals("clean", ProfileValidator.sanitizeBio("<\u200Bclean>"))
    }

    @Test
    fun magicByteDetectionAcceptsValidSignaturesAndRejectsSpoofedFiles() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 0, 0, 0, 0, 0, 0, 0)
        val png = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0)
        val webp = "RIFF0000WEBP".toByteArray()
        val html = "<html><script>alert(1)</script></html>".toByteArray()

        assertEquals("image/jpeg", ProfileImageProcessor.detectMagicByteMime(jpeg))
        assertEquals("image/png", ProfileImageProcessor.detectMagicByteMime(png))
        assertEquals("image/webp", ProfileImageProcessor.detectMagicByteMime(webp))
        assertNull(ProfileImageProcessor.detectMagicByteMime(html))
        assertNull(ProfileImageProcessor.detectMagicByteMime(byteArrayOf(1, 2, 3)))
    }
}
