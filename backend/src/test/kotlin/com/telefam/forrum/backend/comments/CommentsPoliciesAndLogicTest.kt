package com.telefam.forrum.backend.comments

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

class CommentsPoliciesAndLogicTest {

    @Test
    fun `external media allowlist accepts HTTPS catalog hosts and blocks unsafe URLs`() {
        assertTrue(CommentsCatalog.isAllowedExternalMediaUrl("https://static.klipy.com/stickers/fire.webp"))
        assertTrue(CommentsCatalog.isAllowedExternalMediaUrl("https://open-mood-sticker-atlas.lovable.app/a.webp"))
        assertFalse(CommentsCatalog.isAllowedExternalMediaUrl("http://static.klipy.com/stickers/fire.webp"))
        assertFalse(CommentsCatalog.isAllowedExternalMediaUrl("https://evil.example.com/x.png"))
        assertFalse(CommentsCatalog.isAllowedExternalMediaUrl("https://localhost/internal.png"))
    }

    @Test
    fun `anti spam blocks rapid burst and duplicate comments while scoring suspicious signals`() {
        val burst = CommentsAntiSpamEngine.assess(
            normalizedBody = "hello",
            recentAuthorCount10s = 5,
            recentAuthorCount60s = 5,
            recentSameBodyCount90s = 0,
            profanityHitsCount = 0
        )
        assertFalse(burst.allowPost)
        assertEquals("SPAM_BURST", burst.rejectCode)

        val dup = CommentsAntiSpamEngine.assess(
            normalizedBody = "check my link",
            recentAuthorCount10s = 1,
            recentAuthorCount60s = 2,
            recentSameBodyCount90s = 2,
            profanityHitsCount = 0
        )
        assertFalse(dup.allowPost)
        assertEquals("DUPLICATE_COMMENT", dup.rejectCode)

        val multiLink = CommentsAntiSpamEngine.assess(
            normalizedBody = "https://a.com https://b.com https://c.com",
            recentAuthorCount10s = 0,
            recentAuthorCount60s = 1,
            recentSameBodyCount90s = 0,
            profanityHitsCount = 0
        )
        assertTrue(multiLink.allowPost)
        assertTrue(multiLink.riskScore >= 40.0)
        assertEquals("BOT_SIGNAL", multiLink.flagKind)
    }

    @Test
    fun `media validator rejects non-image payloads and resizes large PNG to sticker size`() {
        assertNull(CommentsMediaValidator.validateAndResizePhoto("<svg></svg>".toByteArray()))

        val img = BufferedImage(1200, 800, BufferedImage.TYPE_INT_ARGB)
        val baos = ByteArrayOutputStream()
        ImageIO.write(img, "png", baos)
        val validated = CommentsMediaValidator.validateAndResizePhoto(baos.toByteArray())
        assertNotNull(validated)
        assertEquals(CommentsCatalog.STICKER_MAX_DIM_PX, validated!!.width)
        assertEquals(240, validated.height)
    }

    @Test
    fun `photo safety check flags suspicious names silently as pending review`() {
        val sample = ValidatedCommentPhoto(byteArrayOf(1, 2, 3), "jpg", 320, 320, "jpg")
        assertEquals("CLEAR", CommentsPhotoSafetyCheck.inspect(sample, "sunset.jpg").status)
        assertEquals("PENDING_REVIEW", CommentsPhotoSafetyCheck.inspect(sample, "nsfw_pic.jpg").status)
    }
}
