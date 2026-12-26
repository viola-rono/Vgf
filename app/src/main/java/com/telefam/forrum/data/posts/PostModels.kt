package com.telefam.forrum.data.posts

import androidx.compose.ui.graphics.Color
import com.example.R

enum class PostVisibility(val wireValue: String, val label: String) {
    PUBLIC("PUBLIC", "Public"),
    FRIENDS("FRIENDS", "Friends"),
    PRIVATE("PRIVATE", "Private"),
    SUBSCRIBERS("SUBSCRIBERS", "Subscribers")
}

enum class CommentAudience(val wireValue: String, val label: String) {
    EVERYONE("EVERYONE", "Everyone"),
    FRIENDS("FRIENDS", "Friends"),
    SUBSCRIBERS("SUBSCRIBERS", "Subscribers"),
    NONE("NONE", "No one")
}

data class PostBackgroundSpec(
    val id: String,
    val label: String,
    val colors: List<Color>,
    val textColor: Color = Color.White,
    val isNone: Boolean = false
)

data class PostFontSpec(
    val id: String,
    val label: String,
    val fontResId: Int
)

object PostCatalog {
    const val MAX_UPLOAD_BYTES: Long = 200L * 1024L * 1024L // 200 MB
    const val CHUNK_SIZE_BYTES: Int = 4 * 1024 * 1024 // 4 MB
    const val MAX_PHOTOS: Int = 20
    const val MAX_CAPTION_LENGTH: Int = 5000
    const val MAX_BG_CAPTION_LENGTH: Int = 280

    val BACKGROUNDS: List<PostBackgroundSpec> = listOf(
        PostBackgroundSpec("none", "None", emptyList(), isNone = true),
        PostBackgroundSpec(
            "crimson_glow",
            "Crimson",
            listOf(Color(0xFF4A070F), Color(0xFF8C0E1E), Color(0xFF1D0407))
        ),
        PostBackgroundSpec(
            "aurora_blue",
            "Aurora",
            listOf(Color(0xFF1727A8), Color(0xFF8042FF), Color(0xFF288EFF))
        ),
        PostBackgroundSpec(
            "sunset_bay",
            "Sunset",
            listOf(Color(0xFF286AA8), Color(0xFFEA8A3C), Color(0xFFF6C244), Color(0xFF193C5F))
        ),
        PostBackgroundSpec(
            "obsidian_stripe",
            "Obsidian",
            listOf(Color(0xFF101014), Color(0xFF2A2A32), Color(0xFF0A0A0C))
        ),
        PostBackgroundSpec(
            "frost_silver",
            "Silver",
            listOf(Color(0xFFE7ECF2), Color(0xFFD2DAE4), Color(0xFFF7F9FC)),
            textColor = Color(0xFF111116)
        )
    )

    val FONTS: List<PostFontSpec> = listOf(
        PostFontSpec("inter", "Inter", R.font.inter),
        PostFontSpec("space_grotesk", "Grotesk", R.font.space_grotesk),
        PostFontSpec("playfair_display", "Serif", R.font.playfair_display),
        PostFontSpec("montserrat", "Bold", R.font.montserrat),
        PostFontSpec("pacifico", "Script", R.font.pacifico)
    )

    val AUTO_TYPING_PROMPTS: List<String> = listOf(
        "What's on your mind?",
        "Share a story with #Telefam...",
        "Tag friends with @username...",
        "Post a vibe or drop a song..."
    )

    fun backgroundById(id: String?): PostBackgroundSpec =
        BACKGROUNDS.firstOrNull { it.id == id } ?: BACKGROUNDS.first()

    fun fontById(id: String?): PostFontSpec =
        FONTS.firstOrNull { it.id == id } ?: FONTS.first()
}

data class ActiveMentionQuery(
    val query: String,
    val startIndex: Int,
    val endIndex: Int
)

/**
 * Pure client-side composer rules mirrored cleanly on backend.
 */
object PostComposerLogic {
    fun resolveEffectiveBackgroundId(
        selectedBgId: String?,
        caption: String,
        hasMedia: Boolean
    ): String? {
        if (hasMedia) return null
        if (selectedBgId.isNullOrBlank() || selectedBgId == "none") return null
        if (caption.length > PostCatalog.MAX_BG_CAPTION_LENGTH) return null
        return selectedBgId
    }

    /**
     * Computes the maximum trim end timestamp (ms) so an oversized video (> 200 MB)
     * auto-trims trailing seconds directly on device before upload begins.
     */
    fun computeAutoTrimEndMs(
        fileSizeBytes: Long,
        durationMs: Long,
        maxBytes: Long = PostCatalog.MAX_UPLOAD_BYTES
    ): Pair<Long, Boolean> {
        if (fileSizeBytes <= maxBytes || durationMs <= 1_000L) return durationMs to false
        val targetBytes = (maxBytes * 0.96).toLong()
        val ratio = (targetBytes.toDouble() / fileSizeBytes.toDouble()).coerceIn(0.05, 0.98)
        val trimmedMs = (durationMs * ratio).toLong().coerceAtLeast(1_000L)
        return trimmedMs to true
    }

    fun calculateChunkCount(totalBytes: Long, chunkSizeBytes: Int = PostCatalog.CHUNK_SIZE_BYTES): Int {
        if (totalBytes <= 0L) return 0
        return ((totalBytes + chunkSizeBytes - 1) / chunkSizeBytes).toInt()
    }

    /**
     * Detects active @mention token immediately preceding the cursor.
     */
    fun detectActiveMention(text: String, cursorIndex: Int): ActiveMentionQuery? {
        val safeCursor = cursorIndex.coerceIn(0, text.length)
        var start = safeCursor
        while (start > 0 && !text[start - 1].isWhitespace()) start--
        val token = text.substring(start, safeCursor)
        if (!token.startsWith("@")) return null
        val q = token.removePrefix("@")
        if (q.length > 24 || q.any { !it.isLetterOrDigit() && it != '.' && it != '_' }) return null
        return ActiveMentionQuery(query = q, startIndex = start, endIndex = safeCursor)
    }

    fun replaceMention(text: String, active: ActiveMentionQuery, username: String): Pair<String, Int> {
        val insert = "@$username "
        val updated = text.substring(0, active.startIndex) + insert + text.substring(active.endIndex)
        return updated to (active.startIndex + insert.length)
    }
}

data class PostUploadStageState(
    val workId: String? = null,
    val postId: String? = null,
    val isActive: Boolean = false,
    val overallProgress: Float = 0f, // 0..1
    val uploadDone: Boolean = false,
    val uploadSubtitle: String = "Preparing media...",
    val processingActive: Boolean = false,
    val processingDone: Boolean = false,
    val processingSubtitle: String = "Adding details...",
    val publishingActive: Boolean = false,
    val publishingDone: Boolean = false,
    val publishingSubtitle: String = "Almost done...",
    val chipLabel: String = "This may take a few seconds",
    val errorMessage: String? = null,
    val publishState: String? = null,
    val duplicateMatch: DuplicateMatchDto? = null
)

data class AttachedPhotoItem(
    val uriString: String,
    val mimeType: String = "image/jpeg",
    val sizeBytes: Long = 0L,
    val width: Int = 0,
    val height: Int = 0
)

data class AttachedVideoItem(
    val uriString: String,
    val mimeType: String = "video/mp4",
    val sizeBytes: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val autoTrimmed: Boolean = false,
    val coverFrameMs: Long = 0L,
    val manualThumbnailUri: String? = null
)

data class SelectedSongTrack(
    val trackId: String,
    val title: String,
    val artist: String,
    val previewUrl: String,
    val artworkUrl: String? = null,
    val durationMs: Long = 30_000L,
    val source: String = "API_CATALOG"
)
