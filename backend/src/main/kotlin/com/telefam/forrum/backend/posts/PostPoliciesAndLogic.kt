package com.telefam.forrum.backend.posts

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.Locale

/**
 * Pure server-authoritative validation, filtering, fingerprinting,
 * quality-ladder calculation, topic extraction, and AI moderation scoring for Telefam Posts.
 */
object PostPolicies {
    const val MAX_UPLOAD_BYTES: Long = 200L * 1024L * 1024L // 200 MB
    const val DEFAULT_CHUNK_SIZE_BYTES: Int = 4 * 1024 * 1024 // 4 MB
    const val MIN_CHUNK_SIZE_BYTES: Int = 64 * 1024
    const val MAX_CHUNK_SIZE_BYTES: Int = 8 * 1024 * 1024
    const val MAX_PHOTOS_PER_POST: Int = 20
    const val MAX_CAPTION_LENGTH: Int = 5000
    const val MAX_BG_CAPTION_LENGTH: Int = 280
    const val MAX_VIDEO_DURATION_MS: Long = 300_000L // 5 min cap after auto-trim
    const val MAX_TOPICS_PER_POST: Int = 18

    val ALLOWED_VISIBILITIES = setOf("PUBLIC", "FRIENDS", "PRIVATE", "SUBSCRIBERS")
    val ALLOWED_COMMENT_AUDIENCES = setOf("EVERYONE", "FRIENDS", "SUBSCRIBERS", "NONE")
    val ALLOWED_BACKGROUNDS = setOf("crimson_glow", "aurora_blue", "sunset_bay", "obsidian_stripe", "frost_silver")
    val ALLOWED_FONTS = setOf("inter", "playfair_display", "montserrat", "space_grotesk", "pacifico")

    fun normalizeVisibility(raw: String?): String {
        val v = raw?.trim()?.uppercase(Locale.US).orEmpty()
        return if (v in ALLOWED_VISIBILITIES) v else "PUBLIC"
    }

    fun normalizeCommentAudience(raw: String?, allowComments: Boolean): String {
        if (!allowComments) return "NONE"
        val v = raw?.trim()?.uppercase(Locale.US).orEmpty()
        return if (v in ALLOWED_COMMENT_AUDIENCES) v else "EVERYONE"
    }

    fun normalizeFontId(raw: String?): String {
        val f = raw?.trim()?.lowercase(Locale.US).orEmpty()
        return if (f in ALLOWED_FONTS) f else "inter"
    }

    /**
     * Background cards only apply to text-only posts within MAX_BG_CAPTION_LENGTH.
     * Exceeding the limit cleanly reverts backgroundId to null while keeping all user text.
     */
    fun resolveBackgroundId(rawBgId: String?, postKind: String, caption: String): String? {
        if (postKind != "TEXT") return null
        if (caption.length > MAX_BG_CAPTION_LENGTH) return null
        val cleaned = rawBgId?.trim()?.lowercase(Locale.US).orEmpty()
        return if (cleaned in ALLOWED_BACKGROUNDS) cleaned else null
    }
}

data class ProfanityFilterResult(
    val sanitizedText: String,
    val matchedTerms: List<String>
)

object PostProfanityFilter {
    // Concise deterministic baseline list (normalizes leetspeak & zero-width chars).
    private val bannedTerms = setOf(
        "fuck", "fucking", "fucker", "motherfucker",
        "shit", "bullshit", "bitch", "bastard",
        "asshole", "dickhead", "cunt", "whore", "slut",
        "nigger", "nigga", "faggot", "retard", "kike", "chink"
    )

    private val invisibleRegex = Regex("[\\p{Cf}\\u200B-\\u200F\\u202A-\\u202E\\u2066-\\u2069]")
    private val wordRegex = Regex("[A-Za-z0-9@\$!*]+")

    fun filter(raw: String): ProfanityFilterResult {
        if (raw.isEmpty()) return ProfanityFilterResult("", emptyList())
        val cleaned = raw.replace(invisibleRegex, "")
        val hits = linkedSetOf<String>()

        val sanitized = wordRegex.replace(cleaned) { match ->
            val token = match.value
            val norm = normalizeToken(token)
            if (norm in bannedTerms) {
                hits.add(norm)
                maskToken(token)
            } else {
                token
            }
        }
        return ProfanityFilterResult(sanitizedText = sanitized, matchedTerms = hits.toList())
    }

    private fun normalizeToken(token: String): String {
        val folded = buildString(token.length) {
            for (ch in token.lowercase(Locale.US)) {
                val mapped = when (ch) {
                    '0' -> 'o'
                    '1', '!' -> 'i'
                    '3' -> 'e'
                    '4', '@' -> 'a'
                    '5', '$' -> 's'
                    '*' -> continue
                    else -> ch
                }
                append(mapped)
            }
        }
        // Collapse 3+ repeated letters (e.g. fuuuuck -> fuck).
        return folded.replace(Regex("(.)\\1{2,}"), "$1")
    }

    private fun maskToken(token: String): String =
        if (token.length <= 2) "*".repeat(token.length)
        else token.first() + "*".repeat(token.length - 2) + token.last()
}

data class ExtractedTopic(
    val topic: String,
    val source: String, // HASHTAG, CAPTION, TRANSCRIPT, AUDIO
    val weight: Double
)

object PostContentExtractor {
    private val hashtagRegex = Regex("#([A-Za-z0-9_]{2,40})")
    private val mentionRegex = Regex("@([A-Za-z0-9._]{3,24})")
    private val keywordRegex = Regex("[A-Za-z][A-Za-z0-9]{2,28}")

    private val stopWords = setOf(
        "the", "and", "for", "that", "this", "with", "you", "your", "are", "was", "were",
        "have", "has", "had", "not", "but", "all", "can", "from", "just", "like", "what",
        "when", "where", "who", "how", "why", "out", "about", "into", "more", "some", "them",
        "then", "they", "will", "would", "could", "should", "been", "very", "also", "really",
        "here", "there", "our", "his", "her", "she", "him", "its", "one", "two", "new", "day",
        "video", "post", "photo", "watch", "follow", "check", "getting", "going", "make"
    )

    fun extractHashtags(caption: String): List<String> =
        hashtagRegex.findAll(caption)
            .map { it.groupValues[1].lowercase(Locale.US) }
            .distinct()
            .take(15)
            .toList()

    fun extractMentions(caption: String): List<String> =
        mentionRegex.findAll(caption)
            .map { it.groupValues[1].lowercase(Locale.US) }
            .distinct()
            .take(20)
            .toList()

    fun extractTopics(
        caption: String,
        transcript: String = "",
        musicTitle: String? = null,
        musicArtist: String? = null
    ): List<ExtractedTopic> {
        val byTopic = linkedMapOf<String, ExtractedTopic>()

        fun put(raw: String, source: String, weight: Double) {
            val clean = raw.lowercase(Locale.US).replace(Regex("[^a-z0-9_]"), "").take(48)
            if (clean.length < 2 || clean in stopWords) return
            val existing = byTopic[clean]
            if (existing == null || weight > existing.weight) {
                byTopic[clean] = ExtractedTopic(clean, source, weight)
            }
        }

        extractHashtags(caption).forEach { put(it, "HASHTAG", 1.0) }

        val captionCounts = keywordRegex.findAll(caption.lowercase(Locale.US))
            .map { it.value }
            .filter { it !in stopWords && it.length >= 4 }
            .groupingBy { it }
            .eachCount()
        captionCounts.entries
            .sortedByDescending { it.value }
            .take(6)
            .forEach { (word, count) -> put(word, "CAPTION", (0.55 + count * 0.1).coerceAtMost(0.9)) }

        if (transcript.isNotBlank()) {
            val transcriptCounts = keywordRegex.findAll(transcript.lowercase(Locale.US))
                .map { it.value }
                .filter { it !in stopWords && it.length >= 4 }
                .groupingBy { it }
                .eachCount()
            transcriptCounts.entries
                .sortedByDescending { it.value }
                .take(8)
                .forEach { (word, count) -> put(word, "TRANSCRIPT", (0.45 + count * 0.08).coerceAtMost(0.85)) }
        }

        listOfNotNull(musicArtist, musicTitle).forEach { raw ->
            keywordRegex.findAll(raw.lowercase(Locale.US))
                .map { it.value }
                .filter { it !in stopWords && it.length >= 3 }
                .take(3)
                .forEach { put(it, "AUDIO", 0.5) }
        }

        return byTopic.values
            .sortedByDescending { it.weight }
            .take(PostPolicies.MAX_TOPICS_PER_POST)
    }
}

data class VideoRenditionSpec(
    val id: String,          // v360, v480, v720, v1080
    val maxShortSide: Int,
    val videoBitrateKbps: Int,
    val maxRateKbps: Int,
    val bufSizeKbps: Int,
    val audioBitrateKbps: Int
)

object PostQualityLadder {
    private val ALL_RENDITIONS = listOf(
        VideoRenditionSpec("v360", 360, 420, 520, 840, 64),
        VideoRenditionSpec("v480", 480, 800, 960, 1600, 96),
        VideoRenditionSpec("v720", 720, 1600, 1920, 3200, 128),
        VideoRenditionSpec("v1080", 1080, 3200, 3840, 6400, 128)
    )

    /**
     * Generates only renditions <= source resolution (never upscales small videos),
     * always guaranteeing at least v360 for fast start on weak connections.
     */
    fun planRenditions(sourceWidth: Int, sourceHeight: Int): List<VideoRenditionSpec> {
        val shortSide = if (sourceWidth > 0 && sourceHeight > 0) minOf(sourceWidth, sourceHeight) else 720
        val matched = ALL_RENDITIONS.filter { it.maxShortSide <= shortSide }
        return if (matched.isNotEmpty()) matched else listOf(ALL_RENDITIONS.first())
    }

    /**
     * Lists lowest bitrate stream first for instant startup on weak networks.
     */
    fun buildMasterPlaylist(renditions: List<VideoRenditionSpec>, hasAudioFallback: Boolean): String = buildString {
        appendLine("#EXTM3U")
        appendLine("#EXT-X-VERSION:3")
        for (spec in renditions.sortedBy { it.videoBitrateKbps }) {
            val bw = (spec.videoBitrateKbps + spec.audioBitrateKbps) * 1000
            appendLine("#EXT-X-STREAM-INF:BANDWIDTH=$bw,NAME=\"${spec.maxShortSide}p\"")
            appendLine("${spec.id}/stream.m3u8")
        }
        if (hasAudioFallback) {
            appendLine("#EXT-X-STREAM-INF:BANDWIDTH=64000,CODECS=\"mp4a.40.2\",NAME=\"audio\"")
            appendLine("audio/stream.m3u8")
        }
    }
}

data class DuplicateEvaluation(
    val isMatch: Boolean,
    val matchType: String, // EXACT or SIMILAR
    val matchedFrames: Int,
    val similarityRatio: Double
)

object PostFingerprintMatcher {
    const val EXACT_HAMMING_THRESHOLD = 2
    const val SIMILAR_HAMMING_THRESHOLD = 8

    fun dHashHexToLong(hex: String): Long? {
        val clean = hex.trim().lowercase(Locale.US)
        if (clean.length != 16) return null
        return runCatching { java.lang.Long.parseUnsignedLong(clean, 16) }.getOrNull()
    }

    fun hammingDistance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    fun evaluateCandidate(
        querySha256: String?,
        candidateSha256s: Set<String>,
        queryFrameBits: List<Long>,
        candidateFrameBits: List<Long>,
        isVideo: Boolean
    ): DuplicateEvaluation {
        if (!querySha256.isNullOrBlank() && querySha256 in candidateSha256s) {
            return DuplicateEvaluation(true, "EXACT", maxOf(1, queryFrameBits.size), 1.0)
        }
        if (queryFrameBits.isEmpty() || candidateFrameBits.isEmpty()) {
            return DuplicateEvaluation(false, "SIMILAR", 0, 0.0)
        }

        var exactFrames = 0
        var similarFrames = 0
        for (q in queryFrameBits) {
            val bestDist = candidateFrameBits.minOf { hammingDistance(q, it) }
            if (bestDist <= EXACT_HAMMING_THRESHOLD) exactFrames++
            if (bestDist <= SIMILAR_HAMMING_THRESHOLD) similarFrames++
        }

        val total = queryFrameBits.size.toDouble()
        val exactRatio = exactFrames / total
        val similarRatio = similarFrames / total

        if (exactRatio >= 0.90 && (exactFrames >= 2 || !isVideo)) {
            return DuplicateEvaluation(true, "EXACT", exactFrames, exactRatio)
        }
        if (!isVideo && similarFrames >= 1) {
            return DuplicateEvaluation(true, "SIMILAR", similarFrames, similarRatio)
        }
        if (isVideo && similarFrames >= 2 && similarRatio >= 0.35) {
            return DuplicateEvaluation(true, "SIMILAR", similarFrames, similarRatio)
        }
        return DuplicateEvaluation(false, "SIMILAR", similarFrames, similarRatio)
    }
}

data class PostModerationDecision(
    val internalState: String, // PASSED, FLAGGED, REJECTED, PENDING_REVIEW
    val flagged: Boolean,
    val categories: List<String>
)

object PostModerationScorer {
    private const val REJECT_THRESHOLD = 0.85
    private const val FLAG_THRESHOLD = 0.50
    private val json = Json { ignoreUnknownKeys = true }

    // Nudity, minors, graphic violence, self-harm, illegal items.
    private val strictCategories = setOf(
        "sexual/minors",
        "violence/graphic",
        "self-harm/instructions",
        "illicit/violent"
    )

    fun evaluateOmniResponse(rawJson: String): PostModerationDecision {
        val parsed = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull()
            ?: return PostModerationDecision("PENDING_REVIEW", false, emptyList())
        val first = (parsed["results"] as? JsonArray)?.firstOrNull()?.jsonObject
            ?: return PostModerationDecision("PASSED", false, emptyList())

        val flagged = first["flagged"]?.jsonPrimitive?.booleanOrNull == true
        val categories = first["categories"] as? JsonObject
        val scores = first["category_scores"] as? JsonObject

        var maxScore = 0.0
        val matched = mutableListOf<String>()
        var hitStrict = false

        scores?.forEach { (cat, value) ->
            val score = value.jsonPrimitive.content.toDoubleOrNull()?.coerceIn(0.0, 1.0) ?: 0.0
            if (score > maxScore) maxScore = score
            val boolFlag = categories?.get(cat)?.jsonPrimitive?.booleanOrNull == true
            if (cat in strictCategories && (boolFlag || score >= 0.50)) hitStrict = true
            if (boolFlag || score >= 0.35) matched.add(cat)
        }

        val state = when {
            hitStrict || maxScore >= REJECT_THRESHOLD -> "REJECTED"
            flagged || maxScore >= FLAG_THRESHOLD -> "FLAGGED"
            else -> "PASSED"
        }
        return PostModerationDecision(
            internalState = state,
            flagged = state == "REJECTED" || state == "FLAGGED",
            categories = matched.distinct()
        )
    }
}
