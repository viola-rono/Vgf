package com.telefam.forrum.backend.profile

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.time.LocalDate
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfileSecurityTest {

    private val referenceDate = LocalDate.of(2026, 12, 22)

    @Test
    fun `name strips control chars bidi and angle brackets`() {
        val result = ProfileValidator.validateName("  \u202E<script>Alex\u200B  Rivera  ")
        assertIs<ProfileFieldResult.Valid<String>>(result)
        assertEquals("scriptAlex Rivera", result.value)
    }

    @Test
    fun `username enforces lowercase format and blocks reserved words`() {
        assertIs<ProfileFieldResult.Invalid>(ProfileValidator.validateUsername("admin"))
        assertIs<ProfileFieldResult.Invalid>(ProfileValidator.validateUsername("a..b"))
        assertIs<ProfileFieldResult.Invalid>(ProfileValidator.validateUsername(".telefam"))
        assertIs<ProfileFieldResult.Invalid>(ProfileValidator.validateUsername("ab"))

        val valid = ProfileValidator.validateUsername("  @Tele_Dev.99 ")
        assertIs<ProfileFieldResult.Valid<String>>(valid)
        assertEquals("tele_dev.99", valid.value)
    }

    @Test
    fun `date of birth enforces minimum age 13 strictly`() {
        val exact13 = referenceDate.minusYears(13).toString()
        val oneDayYoung = referenceDate.minusYears(13).plusDays(1).toString()
        assertIs<ProfileFieldResult.Valid<LocalDate>>(ProfileValidator.validateDateOfBirth(exact13, referenceDate))
        assertIs<ProfileFieldResult.Invalid>(ProfileValidator.validateDateOfBirth(oneDayYoung, referenceDate))
        assertIs<ProfileFieldResult.Invalid>(ProfileValidator.validateDateOfBirth("2026-02-30", referenceDate))
    }

    @Test
    fun `bio enforces 160 character cap and sanitizes markup`() {
        val tooLong = "a".repeat(161)
        assertIs<ProfileFieldResult.Invalid>(ProfileValidator.validateBio(tooLong))

        val ok = ProfileValidator.validateBio("Hello\r\n\r\n\r\n<b>World</b>\u200B")
        assertIs<ProfileFieldResult.Valid<String>>(ok)
        assertEquals("Hello\n\nbWorld/b", ok.value)
    }

    @Test
    fun `image service rejects spoofed extension and fake magic bytes`() {
        val tempDir = Files.createTempDirectory("telefam_avatar_test")
        try {
            val service = ImageValidationService(tempDir.toString())
            val fakePayload = "<?php echo 'hack'; ?>".toByteArray()
            val rejected = service.validateAndReencode(fakePayload, "image/jpeg", "avatar.jpg")
            assertIs<ImageValidationResult.Rejected>(rejected)

            val realPng = makePngBytes(120, 120)
            val mimeMismatch = service.validateAndReencode(realPng, "image/jpeg", "avatar.jpg")
            assertIs<ImageValidationResult.Rejected>(mimeMismatch)

            val clean = service.validateAndReencode(realPng, "image/png", "avatar.png")
            assertIs<ImageValidationResult.Reencoded>(clean)
            assertEquals(ImageValidationService.DetectedFormat.JPEG, service.detectFormat(clean.jpegBytes))
            assertTrue(clean.jpegBytes.size <= ImageValidationService.MAX_OUTPUT_BYTES)

            val key = service.saveConfinedAvatar(clean.jpegBytes)
            assertNotNull(service.readConfinedAvatar(key))
            assertNull(service.readConfinedAvatar("../secret.txt"))
        } finally {
            tempDir.toFile().deleteRecursively()
        }
    }

    private fun makePngBytes(width: Int, height: Int): ByteArray {
        val img = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val g = img.createGraphics()
        g.color = Color.RED
        g.fillRect(0, 0, width, height)
        g.dispose()
        val out = ByteArrayOutputStream()
        ImageIO.write(img, "png", out)
        return out.toByteArray()
    }
}
