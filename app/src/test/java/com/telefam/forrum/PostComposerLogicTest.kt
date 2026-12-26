package com.telefam.forrum

import com.telefam.forrum.data.posts.PostCatalog
import com.telefam.forrum.data.posts.PostComposerLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PostComposerLogicTest {

    @Test
    fun resolveEffectiveBackgroundId_respectsLengthMediaAndNoneRules() {
        assertEquals(
            "crimson_glow",
            PostComposerLogic.resolveEffectiveBackgroundId(
                selectedBgId = "crimson_glow",
                caption = "Short post",
                hasMedia = false
            )
        )
        assertEquals(
            "aurora_blue",
            PostComposerLogic.resolveEffectiveBackgroundId(
                selectedBgId = "aurora_blue",
                caption = "a".repeat(PostCatalog.MAX_BG_CAPTION_LENGTH),
                hasMedia = false
            )
        )
        assertNull(
            PostComposerLogic.resolveEffectiveBackgroundId(
                selectedBgId = "aurora_blue",
                caption = "a".repeat(PostCatalog.MAX_BG_CAPTION_LENGTH + 1),
                hasMedia = false
            )
        )
        assertNull(
            PostComposerLogic.resolveEffectiveBackgroundId(
                selectedBgId = "crimson_glow",
                caption = "Short caption",
                hasMedia = true
            )
        )
        assertNull(
            PostComposerLogic.resolveEffectiveBackgroundId(
                selectedBgId = "none",
                caption = "Short caption",
                hasMedia = false
            )
        )
        assertNull(
            PostComposerLogic.resolveEffectiveBackgroundId(
                selectedBgId = null,
                caption = "Short caption",
                hasMedia = false
            )
        )
    }

    @Test
    fun computeAutoTrimEndMs_trimsOversizedVideosOnly() {
        val underLimit = PostComposerLogic.computeAutoTrimEndMs(
            fileSizeBytes = 120L * 1024L * 1024L,
            durationMs = 60_000L
        )
        assertEquals(60_000L, underLimit.first)
        assertFalse(underLimit.second)

        val exactLimit = PostComposerLogic.computeAutoTrimEndMs(
            fileSizeBytes = PostCatalog.MAX_UPLOAD_BYTES,
            durationMs = 90_000L
        )
        assertEquals(90_000L, exactLimit.first)
        assertFalse(exactLimit.second)

        val oversized = PostComposerLogic.computeAutoTrimEndMs(
            fileSizeBytes = 400L * 1024L * 1024L,
            durationMs = 100_000L
        )
        assertTrue(oversized.second)
        assertEquals(48_000L, oversized.first)

        val tinyDurationClamped = PostComposerLogic.computeAutoTrimEndMs(
            fileSizeBytes = 900L * 1024L * 1024L,
            durationMs = 2_000L
        )
        assertTrue(tinyDurationClamped.second)
        assertEquals(1_000L, tinyDurationClamped.first)
    }

    @Test
    fun calculateChunkCount_handlesZeroExactAndPartialChunks() {
        assertEquals(0, PostComposerLogic.calculateChunkCount(0L))
        assertEquals(0, PostComposerLogic.calculateChunkCount(-10L))
        assertEquals(1, PostComposerLogic.calculateChunkCount(1L))
        assertEquals(1, PostComposerLogic.calculateChunkCount(PostCatalog.CHUNK_SIZE_BYTES.toLong()))
        assertEquals(2, PostComposerLogic.calculateChunkCount(PostCatalog.CHUNK_SIZE_BYTES.toLong() + 1L))
        assertEquals(50, PostComposerLogic.calculateChunkCount(PostCatalog.MAX_UPLOAD_BYTES))
    }

    @Test
    fun detectAndReplaceMention_handlesStartMidSentenceAndInvalidTokens() {
        val atStart = PostComposerLogic.detectActiveMention("@via", 4)
        assertNotNull(atStart)
        assertEquals("via", atStart?.query)
        assertEquals(0, atStart?.startIndex)
        assertEquals(4, atStart?.endIndex)

        val replaced = PostComposerLogic.replaceMention("@via hello", atStart!!, "viarose")
        assertEquals("@viarose  hello", replaced.first)
        assertEquals(9, replaced.second)

        val midText = PostComposerLogic.detectActiveMention("Shoutout to @john_d", 19)
        assertNotNull(midText)
        assertEquals("john_d", midText?.query)
        assertEquals(12, midText?.startIndex)
        assertEquals(19, midText?.endIndex)

        val replacedMid = PostComposerLogic.replaceMention("Shoutout to @john_d!", midText!!, "john_doe")
        assertEquals("Shoutout to @john_doe !", replacedMid.first)

        assertNull(PostComposerLogic.detectActiveMention("no mention here", 15))
        assertNull(PostComposerLogic.detectActiveMention("@bad!char", 9))
        assertNull(PostComposerLogic.detectActiveMention("@after space", 12))
    }
}
