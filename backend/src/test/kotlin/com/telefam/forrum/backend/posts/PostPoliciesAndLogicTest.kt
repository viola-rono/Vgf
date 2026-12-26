package com.telefam.forrum.backend.posts

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PostPoliciesAndLogicTest {

    @Test
    fun `background reverts cleanly to null when exceeding limit or attaching media`() {
        assertEquals("crimson_glow", PostPolicies.resolveBackgroundId("crimson_glow", "TEXT", "Short post"))
        assertNull(PostPolicies.resolveBackgroundId("crimson_glow", "PHOTO", "Caption"))
        assertNull(PostPolicies.resolveBackgroundId("crimson_glow", "VIDEO", "Caption"))
        assertNull(PostPolicies.resolveBackgroundId("crimson_glow", "TEXT", "a".repeat(PostPolicies.MAX_BG_CAPTION_LENGTH + 1)))
        assertNull(PostPolicies.resolveBackgroundId("invalid_bg", "TEXT", "Hello"))
    }

    @Test
    fun `profanity filter masks leetspeak and zero-width obfuscation`() {
        val result = PostProfanityFilter.filter("What the f\u200Buuuuck and sh1t!")
        assertTrue(result.matchedTerms.contains("fuck"))
        assertTrue(result.matchedTerms.contains("shit"))
        assertFalse(result.sanitizedText.contains("sh1t"))
        assertTrue(result.sanitizedText.contains("*"))

        val clean = PostProfanityFilter.filter("Beautiful sunset at the lake #nature")
        assertTrue(clean.matchedTerms.isEmpty())
        assertEquals("Beautiful sunset at the lake #nature", clean.sanitizedText)
    }

    @Test
    fun `content extractor pulls hashtags mentions and weighted topics`() {
        val caption = "Vibing in Nairobi #Afrobeats #Travel with @alice_m and @bob.dev"
        assertEquals(listOf("afrobeats", "travel"), PostContentExtractor.extractHashtags(caption))
        assertEquals(listOf("alice_m", "bob.dev"), PostContentExtractor.extractMentions(caption))

        val topics = PostContentExtractor.extractTopics(
            caption = caption,
            transcript = "dancing festival music stage festival",
            musicTitle = "Sunset Rhythm",
            musicArtist = "DJ Kora"
        )
        assertTrue(topics.any { it.topic == "afrobeats" && it.source == "HASHTAG" })
        assertTrue(topics.any { it.topic == "festival" && it.source == "TRANSCRIPT" })
    }

    @Test
    fun `quality ladder never upscales and lists 360p first for fast startup`() {
        val hd = PostQualityLadder.planRenditions(1920, 1080)
        assertEquals(listOf("v360", "v480", "v720", "v1080"), hd.map { it.id })

        val sd = PostQualityLadder.planRenditions(480, 854)
        assertEquals(listOf("v360", "v480"), sd.map { it.id })

        val master = PostQualityLadder.buildMasterPlaylist(hd, hasAudioFallback = true)
        assertTrue(master.indexOf("v360/stream.m3u8") < master.indexOf("v1080/stream.m3u8"))
        assertTrue(master.contains("audio/stream.m3u8"))
    }

    @Test
    fun `per-frame fingerprint matcher detects exact SHA and similar dHash frames`() {
        val exact = PostFingerprintMatcher.evaluateCandidate(
            querySha256 = "abc123",
            candidateSha256s = setOf("abc123"),
            queryFrameBits = emptyList(),
            candidateFrameBits = emptyList(),
            isVideo = true
        )
        assertTrue(exact.isMatch)
        assertEquals("EXACT", exact.matchType)

        val base = PostFingerprintMatcher.dHashHexToLong("00000000000000ff")!!
        val slightlyCropped = PostFingerprintMatcher.dHashHexToLong("000000000000007f")!! // Hamming distance 1
        val farDifferent = PostFingerprintMatcher.dHashHexToLong("ff00ff00ff00ff00")!!

        val similarVideo = PostFingerprintMatcher.evaluateCandidate(
            querySha256 = "new_sha",
            candidateSha256s = setOf("old_sha"),
            queryFrameBits = listOf(base, base, farDifferent),
            candidateFrameBits = listOf(slightlyCropped),
            isVideo = true
        )
        assertTrue(similarVideo.isMatch)
        assertEquals("EXACT", similarVideo.matchType.takeIf { it == "EXACT" } ?: "SIMILAR")

        val unrelated = PostFingerprintMatcher.evaluateCandidate(
            querySha256 = "x",
            candidateSha256s = setOf("y"),
            queryFrameBits = listOf(farDifferent),
            candidateFrameBits = listOf(base),
            isVideo = false
        )
        assertFalse(unrelated.isMatch)
    }

    @Test
    fun `omni moderation scorer handles reject flag pass and fail-open pending`() {
        val malformed = PostModerationScorer.evaluateOmniResponse("not-json")
        assertEquals("PENDING_REVIEW", malformed.internalState)

        val rejectJson = """{"results":[{"flagged":true,"categories":{"sexual/minors":true},"category_scores":{"sexual/minors":0.91}}]}"""
        val rejected = PostModerationScorer.evaluateOmniResponse(rejectJson)
        assertEquals("REJECTED", rejected.internalState)
        assertTrue(rejected.flagged)

        val flagJson = """{"results":[{"flagged":true,"categories":{"sexual":true},"category_scores":{"sexual":0.62}}]}"""
        val flagged = PostModerationScorer.evaluateOmniResponse(flagJson)
        assertEquals("FLAGGED", flagged.internalState)
        assertNotNull(flagged.categories.firstOrNull())

        val passJson = """{"results":[{"flagged":false,"categories":{},"category_scores":{"sexual":0.01}}]}"""
        assertEquals("PASSED", PostModerationScorer.evaluateOmniResponse(passJson).internalState)
    }
}
