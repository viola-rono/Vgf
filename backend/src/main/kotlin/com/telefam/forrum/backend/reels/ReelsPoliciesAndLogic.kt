package com.telefam.forrum.backend.reels

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.min

/**
 * Pure, testable Reels domain policies: interest catalog, server-authoritative
 * view/watch-time verification, silent internal anti-bot scoring (with viral-burst
 * false-positive protection), and personalized feed ranking.
 */
object ReelsCatalog {
    const val MIN_ONBOARDING_INTERESTS = 5
    const val MAX_PROFILE_PINNED_REELS = 3
    const val MAX_FEED_PAGE_SIZE = 20
    const val MIN_VIEW_MS = 3_000L
    const val SHORT_VIDEO_THRESHOLD_MS = 6_000L
    const val HEARTBEAT_WALL_CLOCK_SLACK_MS = 1_500L

    data class InterestOption(val slug: String, val label: String)

    val INTEREST_OPTIONS: List<InterestOption> = listOf(
        InterestOption("comedy", "Comedy"),
        InterestOption("music", "Music"),
        InterestOption("sports", "Sports"),
        InterestOption("tech", "Tech"),
        InterestOption("fashion", "Fashion"),
        InterestOption("food", "Food"),
        InterestOption("travel", "Travel"),
        InterestOption("gaming", "Gaming"),
        InterestOption("dance", "Dance"),
        InterestOption("fitness", "Fitness"),
        InterestOption("art", "Art"),
        InterestOption("education", "Education"),
        InterestOption("pets", "Pets"),
        InterestOption("news", "News"),
        InterestOption("beauty", "Beauty"),
        InterestOption("nature", "Nature")
    )

    val VALID_INTEREST_SLUGS: Set<String> = INTEREST_OPTIONS.map { it.slug }.toSet()

    val VALID_REPORT_REASONS: Set<String> = setOf(
        "NUDITY",
        "VIOLENCE",
        "HARASSMENT",
        "ILLEGAL_ITEMS",
        "SPAM",
        "MISINFORMATION",
        "COPYRIGHT",
        "OTHER"
    )
}

data class WatchHeartbeatEvaluation(
    val acceptedWatchDeltaMs: Long,
    val newVerifiedWatchMs: Long,
    val thresholdMs: Long,
    val qualifiesForUniqueView: Boolean,
    val completed: Boolean
)

/**
 * Validates watch heartbeats strictly server-side using elapsed wall-clock delta
 * so clients cannot fabricate or speed-hack monetizable watch time.
 */
object ReelsViewVerifier {
    fun requiredViewThresholdMs(videoDurationMs: Long): Long {
        if (videoDurationMs <= 0L) return ReelsCatalog.MIN_VIEW_MS
        return if (videoDurationMs < ReelsCatalog.SHORT_VIDEO_THRESHOLD_MS) {
            (videoDurationMs / 2L).coerceAtLeast(1_000L)
        } else {
            ReelsCatalog.MIN_VIEW_MS
        }
    }

    fun evaluateHeartbeat(
        videoDurationMs: Long,
        previousVerifiedWatchMs: Long,
        elapsedWallClockMs: Long,
        reportedWatchDeltaMs: Long,
        playbackRate: Double = 1.0,
        completedHint: Boolean = false
    ): WatchHeartbeatEvaluation {
        val safeRate = playbackRate.coerceIn(0.5, 2.5)
        // Wall-clock cap accounts for legitimate playback speed up to 2.5x + small network jitter.
        val maxCredibleDelta = ((elapsedWallClockMs.coerceAtLeast(0L) * safeRate).toLong() +
            ReelsCatalog.HEARTBEAT_WALL_CLOCK_SLACK_MS)
            .coerceIn(0L, 30_000L)

        val acceptedDelta = reportedWatchDeltaMs.coerceIn(0L, maxCredibleDelta)
        val totalWatchMs = previousVerifiedWatchMs + acceptedDelta
        val thresholdMs = requiredViewThresholdMs(videoDurationMs)
        val completed = completedHint || (videoDurationMs > 0L && totalWatchMs >= (videoDurationMs * 0.92).toLong())
        return WatchHeartbeatEvaluation(
            acceptedWatchDeltaMs = acceptedDelta,
            newVerifiedWatchMs = totalWatchMs,
            thresholdMs = thresholdMs,
            qualifiesForUniqueView = totalWatchMs >= thresholdMs,
            completed = completed
        )
    }
}

data class BotRiskSignals(
    val eventType: String, // VIEW or LIKE
    val accountAgeHours: Long,
    val isVerifiedAccount: Boolean,
    val actorEventsLastMinute: Int,
    val sameIpEventsLastMinute: Int,
    val sameDeviceEventsLastMinute: Int,
    val uniqueActorsOnPostLastHour: Int,
    val totalEventsOnPostLastHour: Int,
    val verifiedWatchMsOnPost: Long,
    val videoDurationMs: Long
)

data class BotRiskDecision(
    val riskScore: Double,          // 0.0 (organic) .. 1.0 (automated)
    val confidenceLevel: Double,    // 0.0 .. 1.0
    val viralBurstDetected: Boolean,
    val decision: String,           // VERIFIED or HELD_REVIEW
    val triggeredReasons: List<String>
)

/**
 * STRICTLY INTERNAL anti-bot risk & confidence engine.
 * Protects legitimate viral creators by distinguishing diverse organic bursts
 * from concentrated single-IP/device or zero-watch-time bot waves.
 * Output is NEVER returned to client API responses.
 */
object ReelsBotRiskEngine {
    const val DECISION_VERIFIED = "VERIFIED"
    const val DECISION_HELD_REVIEW = "HELD_REVIEW"

    fun evaluate(signals: BotRiskSignals): BotRiskDecision {
        var score = 0.0
        var confidence = 0.35
        val reasons = mutableListOf<String>()

        // 1. Account age & verification signals.
        if (signals.isVerifiedAccount) {
            score -= 0.12
            confidence += 0.12
        } else if (signals.accountAgeHours < 2L) {
            score += 0.24
            confidence += 0.12
            reasons.add("very_new_account")
        } else if (signals.accountAgeHours < 24L) {
            score += 0.10
            confidence += 0.06
            reasons.add("new_account")
        } else if (signals.accountAgeHours > 24L * 30L) {
            confidence += 0.10
        }

        // 2. Per-actor velocity (rapid likes or view cycling).
        val maxHealthyPerMin = if (signals.eventType == "LIKE") 25 else 35
        if (signals.actorEventsLastMinute > maxHealthyPerMin * 2) {
            score += 0.40
            confidence += 0.20
            reasons.add("extreme_actor_velocity")
        } else if (signals.actorEventsLastMinute > maxHealthyPerMin) {
            score += 0.22
            confidence += 0.12
            reasons.add("elevated_actor_velocity")
        }

        // 3. Same IP / device fan-in (coordinated farm signature).
        if (signals.sameDeviceEventsLastMinute >= 10) {
            score += 0.35
            confidence += 0.20
            reasons.add("device_burst_cluster")
        } else if (signals.sameDeviceEventsLastMinute >= 5) {
            score += 0.15
            confidence += 0.08
            reasons.add("device_elevated")
        }

        if (signals.sameIpEventsLastMinute >= 35) {
            score += 0.30
            confidence += 0.16
            reasons.add("ip_burst_cluster")
        } else if (signals.sameIpEventsLastMinute >= 18) {
            score += 0.12
            confidence += 0.08
            reasons.add("ip_elevated")
        }

        // 4. Like-without-watch check (instant drive-by likes).
        if (signals.eventType == "LIKE" && signals.verifiedWatchMsOnPost < 500L) {
            score += 0.18
            confidence += 0.08
            reasons.add("instant_like_low_watch")
        }

        // 5. Viral burst protection: if post surges with HIGH actor diversity,
        // treat spike as organic virality and avoid punishing creator!
        val diversityRatio = if (signals.totalEventsOnPostLastHour > 0) {
            signals.uniqueActorsOnPostLastHour.toDouble() / signals.totalEventsOnPostLastHour.toDouble()
        } else {
            1.0
        }
        val viralBurstDetected = signals.totalEventsOnPostLastHour >= 100 && diversityRatio >= 0.72
        if (viralBurstDetected) {
            score -= 0.18
            confidence += 0.10
            reasons.add("organic_viral_burst_dampener")
        } else if (signals.totalEventsOnPostLastHour >= 50 && diversityRatio < 0.30) {
            score += 0.26
            confidence += 0.18
            reasons.add("low_diversity_spike")
        }

        val clampedScore = score.coerceIn(0.0, 1.0)
        val clampedConfidence = confidence.coerceIn(0.0, 1.0)

        // Hold silently for monetization review only when BOTH risk & confidence are meaningfully high.
        val holdForReview = clampedScore >= 0.62 && clampedConfidence >= 0.55
        return BotRiskDecision(
            riskScore = clampedScore,
            confidenceLevel = clampedConfidence,
            viralBurstDetected = viralBurstDetected,
            decision = if (holdForReview) DECISION_HELD_REVIEW else DECISION_VERIFIED,
            triggeredReasons = reasons
        )
    }
}

data class ReelCandidateFeatures(
    val postId: String,
    val ownerUserId: String,
    val topics: List<String>,
    val isFollowedCreator: Boolean,
    val viewsCount: Long,
    val likesCount: Long,
    val savesCount: Long,
    val sharesCount: Long,
    val ageHours: Double,
    val alreadyViewedByUser: Boolean,
    val creatorHiddenOrBlocked: Boolean,
    val markedNotInterested: Boolean,
    val lessSimilarPenalty: Double = 0.0
)

/**
 * Multi-signal personalized ranking with diversity interleaving so users
 * immediately receive content matching their selected interests instead of
 * repetitive or uninteresting reels.
 */
object ReelsRankingEngine {
    fun scoreCandidate(
        candidate: ReelCandidateFeatures,
        userInterestWeights: Map<String, Double>
    ): Double {
        if (candidate.creatorHiddenOrBlocked || candidate.markedNotInterested) return -1_000_000.0

        val interestAffinity = if (candidate.topics.isEmpty() || userInterestWeights.isEmpty()) {
            0.0
        } else {
            val matchedSum = candidate.topics.sumOf { topic ->
                userInterestWeights[topic.lowercase()] ?: 0.0
            }
            (matchedSum / candidate.topics.size.coerceAtLeast(1)).coerceIn(-5.0, 8.0)
        }

        val engagementScore = ln(
            1.0 + candidate.likesCount * 2.0 +
                candidate.savesCount * 3.5 +
                candidate.sharesCount * 4.0 +
                candidate.viewsCount * 0.15
        )
        val recencyBoost = 2.8 * exp(-candidate.ageHours.coerceAtLeast(0.0) / 72.0)
        val followBoost = if (candidate.isFollowedCreator) 2.2 else 0.0
        val unseenBoost = if (!candidate.alreadyViewedByUser) 3.0 else -1.8
        val negativePenalty = candidate.lessSimilarPenalty.coerceIn(0.0, 6.0)

        return (interestAffinity * 2.4) + engagementScore + recencyBoost + followBoost + unseenBoost - negativePenalty
    }

    /**
     * Ranks candidates and softly caps consecutive appearances by the same creator
     * to keep feeds fresh and diverse.
     */
    fun rankAndDiversify(
        candidates: List<ReelCandidateFeatures>,
        userInterestWeights: Map<String, Double>,
        limit: Int = ReelsCatalog.MAX_FEED_PAGE_SIZE
    ): List<ReelCandidateFeatures> {
        val eligible = candidates
            .filter { !it.creatorHiddenOrBlocked && !it.markedNotInterested }
            .map { it to scoreCandidate(it, userInterestWeights) }
            .sortedByDescending { it.second }
            .toMutableList()

        val result = mutableListOf<ReelCandidateFeatures>()
        var lastCreator: String? = null
        while (eligible.isNotEmpty() && result.size < limit) {
            val idx = eligible.indexOfFirst { it.first.ownerUserId != lastCreator }
            val pickIdx = if (idx >= 0) idx else 0
            val chosen = eligible.removeAt(pickIdx).first
            result.add(chosen)
            lastCreator = chosen.ownerUserId
        }
        return result
    }
}
