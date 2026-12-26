package com.telefam.forrum.backend.reels

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReelsPoliciesAndLogicTest {

    @Test
    fun viewThresholdUsesThreeSecondsOrHalfOfShortVideo() {
        assertEquals(3_000L, ReelsViewVerifier.requiredViewThresholdMs(15_000L))
        assertEquals(3_000L, ReelsViewVerifier.requiredViewThresholdMs(6_000L))
        assertEquals(2_000L, ReelsViewVerifier.requiredViewThresholdMs(4_000L))
        assertEquals(1_000L, ReelsViewVerifier.requiredViewThresholdMs(1_500L))
    }

    @Test
    fun heartbeatCapsFabricatedWatchTimeByWallClock() {
        val eval = ReelsViewVerifier.evaluateHeartbeat(
            videoDurationMs = 20_000L,
            previousVerifiedWatchMs = 500L,
            elapsedWallClockMs = 2_000L,
            reportedWatchDeltaMs = 15_000L, // spoofed jump
            playbackRate = 1.0
        )
        assertEquals(3_500L, eval.acceptedWatchDeltaMs) // 2000ms + 1500ms slack
        assertEquals(4_000L, eval.newVerifiedWatchMs)
        assertTrue(eval.qualifiesForUniqueView)
        assertFalse(eval.completed)
    }

    @Test
    fun botEngineHoldsCoordinatedSpikeButProtectsOrganicViralBurst() {
        val organicViral = ReelsBotRiskEngine.evaluate(
            BotRiskSignals(
                eventType = "VIEW",
                accountAgeHours = 240L,
                isVerifiedAccount = false,
                actorEventsLastMinute = 4,
                sameIpEventsLastMinute = 3,
                sameDeviceEventsLastMinute = 1,
                uniqueActorsOnPostLastHour = 420,
                totalEventsOnPostLastHour = 500, // 84% unique diversity
                verifiedWatchMsOnPost = 8_000L,
                videoDurationMs = 12_000L
            )
        )
        assertTrue(organicViral.viralBurstDetected)
        assertEquals(ReelsBotRiskEngine.DECISION_VERIFIED, organicViral.decision)

        val botCluster = ReelsBotRiskEngine.evaluate(
            BotRiskSignals(
                eventType = "LIKE",
                accountAgeHours = 1L,
                isVerifiedAccount = false,
                actorEventsLastMinute = 80,
                sameIpEventsLastMinute = 60,
                sameDeviceEventsLastMinute = 20,
                uniqueActorsOnPostLastHour = 10,
                totalEventsOnPostLastHour = 120, // low diversity
                verifiedWatchMsOnPost = 100L,
                videoDurationMs = 12_000L
            )
        )
        assertFalse(botCluster.viralBurstDetected)
        assertEquals(ReelsBotRiskEngine.DECISION_HELD_REVIEW, botCluster.decision)
    }

    @Test
    fun rankingBoostsInterestsExcludesHiddenAndDiversifiesCreators() {
        val c1 = ReelCandidateFeatures("p1", "u1", listOf("music"), false, 100, 10, 2, 1, 2.0, false, false, false)
        val c2 = ReelCandidateFeatures("p2", "u1", listOf("music"), false, 95, 9, 2, 1, 2.0, false, false, false)
        val c3 = ReelCandidateFeatures("p3", "u2", listOf("comedy"), false, 80, 8, 1, 1, 2.0, false, false, false)
        val hidden = ReelCandidateFeatures("p4", "u3", listOf("music"), false, 500, 90, 20, 10, 1.0, false, true, false)
        val notInt = ReelCandidateFeatures("p5", "u4", listOf("music"), false, 500, 90, 20, 10, 1.0, false, false, true)

        val ranked = ReelsRankingEngine.rankAndDiversify(
            candidates = listOf(c1, c2, c3, hidden, notInt),
            userInterestWeights = mapOf("music" to 4.0, "comedy" to 2.0),
            limit = 10
        )
        assertEquals(listOf("p1", "p3", "p2"), ranked.map { it.postId })
    }
}
