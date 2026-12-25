package com.telefam.forrum.data.stories

import androidx.compose.ui.graphics.Color
import com.squareup.moshi.JsonClass
import java.net.URI

enum class StoryMode { PHOTOS, VIDEOS, TEXT, CAMERA }

enum class StoryVisibility(val wire: String, val label: String) {
    PUBLIC("PUBLIC", "Public"),
    FRIENDS("FRIENDS", "Friends"),
    CUSTOM("CUSTOM", "Custom");

    companion object {
        fun fromWire(value: String?): StoryVisibility =
            entries.firstOrNull { it.wire.equals(value, ignoreCase = true) } ?: PUBLIC
    }
}

enum class StoryUploadState { IDLE, UPLOADING, PROCESSING, UPLOADED, FAILED }

data class StoryFontOption(
    val id: String,
    val label: String
)

data class StoryTextBackground(
    val id: String,
    val startHex: Long,
    val endHex: Long
)

object StoryCatalog {
    const val MAX_PHOTOS = 10
    const val MAX_VIDEO_BYTES = 50L * 1024L * 1024L
    const val MAX_VIDEO_DURATION_MS = 120_000L
    const val MIN_OVERLAY_SCALE = 0.45f
    const val MAX_OVERLAY_SCALE = 3.2f
    val EXPIRATION_HOURS_OPTIONS = listOf(6, 12, 24)
    val PLAYBACK_SPEEDS = listOf(0.5f, 1.0f, 1.5f, 2.0f)

    // Default red first, followed by 9 distinct rich backgrounds (10 total)
    val TEXT_BACKGROUNDS: List<StoryTextBackground> = listOf(
        StoryTextBackground("crimson", 0xFFE60023, 0xFF990018),
        StoryTextBackground("midnight", 0xFF0F172A, 0xFF020617),
        StoryTextBackground("sunset", 0xFFFF512F, 0xFFDD2476),
        StoryTextBackground("ocean", 0xFF0052D4, 0xFF4364F7),
        StoryTextBackground("emerald", 0xFF065F46, 0xFF10B981),
        StoryTextBackground("violet", 0xFF5B21B6, 0xFFEC4899),
        StoryTextBackground("amber", 0xFFB45309, 0xFFF59E0B),
        StoryTextBackground("rose", 0xFF9D174D, 0xFFF43F5E),
        StoryTextBackground("slate", 0xFF1E293B, 0xFF475569),
        StoryTextBackground("aurora", 0xFF0EA5E9, 0xFF8B5CF6)
    )

    val FONTS: List<StoryFontOption> = listOf(
        StoryFontOption("inter", "Inter"),
        StoryFontOption("serif", "Serif"),
        StoryFontOption("mono", "Mono"),
        StoryFontOption("cursive", "Script"),
        StoryFontOption("display", "Bold")
    )

    val TEXT_COLORS: List<Long> = listOf(
        0xFFFFFFFF, 0xFF000000, 0xFFE60023, 0xFFFF3B30, 0xFFFF9500,
        0xFFFFCC00, 0xFF34C759, 0xFF00C7BE, 0xFF32ADE6, 0xFF007AFF,
        0xFF5856D6, 0xFFAF52DE, 0xFFFF2D55, 0xFF64748B, 0xFFFDE047,
        0xFFA7F3D0, 0xFFBAE6FD, 0xFFFECDD3
    )

    fun textBackground(id: String?): StoryTextBackground =
        TEXT_BACKGROUNDS.firstOrNull { it.id == id } ?: TEXT_BACKGROUNDS.first()

    fun hexToColor(hex: String?, fallback: Color = Color.White): Color {
        if (hex.isNullOrBlank()) return fallback
        return runCatching {
            val cleaned = hex.trim().removePrefix("#")
            val parsed = when (cleaned.length) {
                6 -> 0xFF000000L or cleaned.toLong(16)
                8 -> cleaned.toLong(16)
                else -> return fallback
            }
            Color(parsed)
        }.getOrDefault(fallback)
    }

    fun colorToHex(argb: Long): String = "#%06X".format(argb and 0xFFFFFFL)

    fun isValidHttpsLink(raw: String?): Boolean {
        if (raw.isNullOrBlank()) return false
        return runCatching {
            val uri = URI(raw.trim())
            uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
        }.getOrDefault(false)
    }

    fun clampOverlayScale(scale: Float): Float =
        scale.coerceIn(MIN_OVERLAY_SCALE, MAX_OVERLAY_SCALE)
}

@JsonClass(generateAdapter = true)
data class StoryOverlay(
    val id: String,
    val type: String, // "TEXT" or "STICKER"
    val text: String? = null,
    val fontId: String = "inter",
    val textColorHex: String = "#FFFFFF",
    val bgColorHex: String? = null,
    val stickerUrl: String? = null,
    val x: Float = 0.5f, // normalized 0..1 inside preview
    val y: Float = 0.5f,
    val scale: Float = 1.0f,
    val rotationDeg: Float = 0f
)

data class StoryDraftSlide(
    val id: String,
    val mode: StoryMode,
    val localUri: String? = null,
    val mimeType: String = "image/jpeg",
    val fileSizeBytes: Long = 0L,
    val naturalWidth: Int = 1080,
    val naturalHeight: Int = 1350,
    val durationMs: Long = 5_000L,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val textBody: String = "",
    val textBgId: String = "crimson",
    val textColorHex: String = "#FFFFFF",
    val textFontId: String = "inter",
    val overlays: List<StoryOverlay> = emptyList()
)

@JsonClass(generateAdapter = true)
data class StoryMusicTrack(
    val trackId: String,
    val title: String,
    val artist: String,
    val previewUrl: String,
    val artworkUrl: String? = null,
    val durationMs: Long = 30_000L
)

@JsonClass(generateAdapter = true)
data class StoryItemModel(
    val id: String,
    val storyId: String,
    val sortOrder: Int,
    val mediaKind: String,
    val naturalWidth: Int,
    val naturalHeight: Int,
    val durationMs: Long,
    val trimStartMs: Long,
    val trimEndMs: Long,
    val mediaUrl: String? = null,
    val hlsUrl: String? = null,
    val audioFallbackUrl: String? = null,
    val thumbnailUrl: String? = null,
    val captionUrl: String? = null,
    val textBody: String? = null,
    val textBgId: String? = null,
    val textColorHex: String? = null,
    val textFontId: String? = null,
    val overlaysJson: String = "[]",
    val processingState: String = "READY",
    val isViewed: Boolean = false,
    val isLiked: Boolean = false,
    val viewsCount: Long = 0L,
    val likesCount: Long = 0L,
    val createdAtEpochMs: Long = 0L
) {
    val aspectRatio: Float
        get() = if (naturalWidth > 0 && naturalHeight > 0) {
            (naturalWidth.toFloat() / naturalHeight.toFloat()).coerceIn(0.42f, 2.4f)
        } else {
            9f / 16f
        }

    val effectivePlaybackDurationMs: Long
        get() = when {
            mediaKind == "VIDEO" && trimEndMs > trimStartMs -> (trimEndMs - trimStartMs).coerceIn(1_500L, StoryCatalog.MAX_VIDEO_DURATION_MS)
            mediaKind == "VIDEO" && durationMs > 0L -> durationMs.coerceIn(1_500L, StoryCatalog.MAX_VIDEO_DURATION_MS)
            else -> 5_000L
        }
}

@JsonClass(generateAdapter = true)
data class StoryGroupModel(
    val storyId: String,
    val ownerId: String,
    val ownerDisplayName: String,
    val ownerUsername: String,
    val ownerAvatarUrl: String? = null,
    val ownerOnline: Boolean = false,
    val isOwner: Boolean,
    val isMutualFriend: Boolean,
    val isFollowing: Boolean,
    val visibility: String,
    val expiresHours: Int,
    val status: String,
    val aiLabeled: Boolean,
    val locationLabel: String? = null,
    val linkUrl: String? = null,
    val linkLabel: String? = null,
    val musicTitle: String? = null,
    val musicArtist: String? = null,
    val musicPreviewUrl: String? = null,
    val musicArtworkUrl: String? = null,
    val createdAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val allViewed: Boolean,
    val firstUnseenIndex: Int,
    val customAudienceIds: List<String> = emptyList(),
    val moderationStatus: String? = null,
    val moderationReason: String? = null,
    val moderationCategories: List<String> = emptyList(),
    val appealStatus: String? = null,
    val isLocalOptimistic: Boolean = false,
    val items: List<StoryItemModel>
) {
    val previewItem: StoryItemModel?
        get() = items.firstOrNull { !it.isViewed } ?: items.firstOrNull()

    val nextUnseenStartIndex: Int
        get() = items.indexOfFirst { !it.isViewed }.takeIf { it >= 0 } ?: 0

    val hasUnseen: Boolean
        get() = items.any { !it.isViewed }

    val isFlagged: Boolean
        get() = isOwner && moderationStatus == "FLAGGED"

    val isRemovedByModeration: Boolean
        get() = isOwner && moderationStatus == "REJECTED"

    val hasModerationWarning: Boolean
        get() = isFlagged || isRemovedByModeration

    val plainModerationTitle: String
        get() {
            val hasVideo = items.any { it.mediaKind == "VIDEO" }
            return when {
                isRemovedByModeration -> if (hasVideo) "Video removed" else "Story removed"
                else -> "Content warning"
            }
        }

    val plainModerationNotice: String
        get() {
            val hasVideo = items.any { it.mediaKind == "VIDEO" }
            return moderationReason?.takeIf { it.isNotBlank() } ?: when {
                isRemovedByModeration -> if (hasVideo) "Video removed because of violations" else "Story removed because of violations"
                else -> if (hasVideo) "Video flagged for possible violations" else "Story flagged for possible violations"
            }
        }
}

@JsonClass(generateAdapter = true)
data class StoryAudienceMember(
    val userId: String,
    val displayName: String,
    val username: String,
    val avatarUrl: String? = null,
    val isMutualFriend: Boolean,
    val timestampEpochMs: Long
)

data class StoryUploadProgress(
    val workId: String,
    val state: StoryUploadState,
    val progress: Float = 0f,
    val coverUri: String? = null,
    val error: String? = null
)

object StoryFeedRanker {
    /**
     * Owner card always first (unless absent), then unseen prioritized by
     * mutual friends -> following -> public, then newest first.
     * Fully viewed non-owner stories are moved behind/excluded from primary home rail.
     */
    fun rankForHome(groups: List<StoryGroupModel>, includeSeen: Boolean = false): List<StoryGroupModel> {
        val filtered = if (includeSeen) groups else groups.filter { it.isOwner || it.hasUnseen }
        return filtered.sortedWith(
            compareByDescending<StoryGroupModel> { it.isOwner }
                .thenByDescending { it.hasUnseen }
                .thenByDescending { it.isMutualFriend }
                .thenByDescending { it.isFollowing }
                .thenByDescending { it.createdAtEpochMs }
        )
    }
}
