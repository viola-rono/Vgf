package com.telefam.forrum.backend.stories

import com.telefam.forrum.backend.auth.AuthDatabase
import java.sql.Connection
import java.sql.Timestamp
import java.sql.Types
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

data class StoryItemRecord(
    val id: UUID,
    val storyId: UUID,
    val ownerId: UUID,
    val sortOrder: Int,
    val mediaKind: String,
    val mimeType: String?,
    val fileSizeBytes: Long,
    val naturalWidth: Int,
    val naturalHeight: Int,
    val durationMs: Long,
    val trimStartMs: Long,
    val trimEndMs: Long,
    val originalStorageKey: String?,
    val processedMediaKey: String?,
    val hlsPlaylistKey: String?,
    val thumbnailKey: String?,
    val captionVttKey: String?,
    val textBody: String?,
    val textBgId: String?,
    val textColorHex: String?,
    val textFontId: String?,
    val overlaysJson: String,
    val processingState: String,
    val processingError: String?,
    val createdAtEpochMs: Long,
    val isViewedByViewer: Boolean = false,
    val isLikedByViewer: Boolean = false,
    val viewsCount: Long = 0L,
    val likesCount: Long = 0L
)

data class StoryGroupRecord(
    val storyId: UUID,
    val ownerId: UUID,
    val ownerDisplayName: String,
    val ownerUsername: String,
    val ownerAvatarKey: String?,
    val ownerLastActiveAtEpochMs: Long,
    val isOwner: Boolean,
    val isMutualFriend: Boolean,
    val isFollowing: Boolean,
    val visibility: String,
    val expiresHours: Int,
    val status: String,
    val aiLabeledByOwner: Boolean,
    val aiDetected: Boolean,
    val aiDetectionSource: String?,
    val moderationStatus: String,
    val moderationRiskScore: Double = 0.0,
    val moderationConfidenceLevel: String = "LOW",
    val moderationReason: String? = null,
    val moderationCategoriesJson: String = "[]",
    val appealStatus: String? = null,
    val locationLabel: String?,
    val linkUrl: String?,
    val linkLabel: String?,
    val musicTrackId: String?,
    val musicTitle: String?,
    val musicArtist: String?,
    val musicPreviewUrl: String?,
    val musicArtworkUrl: String?,
    val createdAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val customAudienceIds: List<UUID> = emptyList(),
    val items: List<StoryItemRecord> = emptyList()
) {
    val allItemsViewed: Boolean get() = items.isNotEmpty() && items.all { it.isViewedByViewer }
    val firstUnseenIndex: Int
        get() = items.indexOfFirst { !it.isViewedByViewer }.takeIf { it >= 0 } ?: 0
}

data class StoryAudienceMemberRecord(
    val userId: UUID,
    val displayName: String,
    val username: String,
    val avatarKey: String?,
    val isMutualFriend: Boolean,
    val timestampEpochMs: Long
)

data class StoryJobRecord(
    val id: UUID,
    val idempotencyKey: String,
    val storyId: UUID,
    val storyItemId: UUID,
    val status: String,
    val stage: String,
    val attempts: Int,
    val maxAttempts: Int,
    val lastError: String?,
    val processingDurationMs: Long
)

data class StoryWorkerMetricsRecord(
    val queuedCount: Long,
    val runningCount: Long,
    val completedCount: Long,
    val failedCount: Long,
    val deadLetterCount: Long,
    val avgDurationMs: Long
)

data class CreateStoryItemInput(
    val mediaKind: String,
    val mimeType: String?,
    val fileSizeBytes: Long,
    val naturalWidth: Int,
    val naturalHeight: Int,
    val durationMs: Long,
    val trimStartMs: Long,
    val trimEndMs: Long,
    val originalStorageKey: String?,
    val textBody: String?,
    val textBgId: String?,
    val textColorHex: String?,
    val textFontId: String?,
    val overlaysJson: String
)

/**
 * Pure ranking helper: Owner card first, then unseen before seen,
 * then mutual friends > following > public, then newest first.
 */
object StoryFeedRanker {
    fun rank(groups: List<StoryGroupRecord>): List<StoryGroupRecord> =
        groups.sortedWith(
            compareByDescending<StoryGroupRecord> { it.isOwner }
                .thenBy { if (it.isOwner) 0 else if (!it.allItemsViewed) 0 else 1 }
                .thenByDescending { if (it.isMutualFriend) 2 else if (it.isFollowing) 1 else 0 }
                .thenByDescending { it.createdAtEpochMs }
        )

    fun normalizeExpiresHours(hours: Int): Int = when (hours) {
        6, 12, 24 -> hours
        else -> 24
    }

    fun normalizeVisibility(raw: String?): String = when (raw?.uppercase()) {
        "FRIENDS" -> "FRIENDS"
        "CUSTOM" -> "CUSTOM"
        else -> "PUBLIC"
    }
}

class StoryDatabase(private val authDb: AuthDatabase) {

    private fun <T> withUserRls(userId: UUID, block: (Connection) -> T): T =
        authDb.borrowConnection { conn ->
            conn.prepareStatement("SELECT set_config('app.auth_service', 'false', true)").use { it.execute() }
            conn.prepareStatement("SELECT set_config('app.current_user_id', ?, true)").use {
                it.setString(1, userId.toString())
                it.execute()
            }
            block(conn)
        }

    private fun <T> withServiceTx(block: (Connection) -> T): T =
        authDb.borrowConnection { conn ->
            conn.prepareStatement("SELECT set_config('app.auth_service', 'true', true)").use { it.execute() }
            block(conn)
        }

    fun createStory(
        ownerId: UUID,
        visibility: String,
        expiresHours: Int,
        aiLabeledByOwner: Boolean,
        locationLabel: String?,
        linkUrl: String?,
        linkLabel: String?,
        musicTrackId: String?,
        musicTitle: String?,
        musicArtist: String?,
        musicPreviewUrl: String?,
        musicArtworkUrl: String?,
        customAudienceIds: List<UUID>,
        items: List<CreateStoryItemInput>
    ): StoryGroupRecord = withServiceTx { conn ->
        val safeVisibility = StoryFeedRanker.normalizeVisibility(visibility)
        val safeHours = StoryFeedRanker.normalizeExpiresHours(expiresHours)
        val storyId = UUID.randomUUID()
        val now = Instant.now()
        val expiresAt = now.plus(safeHours.toLong(), ChronoUnit.HOURS)
        val allTextOnly = items.all { it.mediaKind == "TEXT" }
        val initialStatus = if (allTextOnly) "READY" else "UPLOADED"

        conn.prepareStatement(
            """
            INSERT INTO stories (
                id, owner_id, visibility, expires_hours, status,
                ai_labeled_by_owner, moderation_status,
                location_label, link_url, link_label,
                music_track_id, music_title, music_artist, music_preview_url, music_artwork_url,
                created_at, expires_at
            )
            VALUES (?, ?, ?, ?, ?, ?, 'PENDING', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, storyId)
            stmt.setObject(2, ownerId)
            stmt.setString(3, safeVisibility)
            stmt.setInt(4, safeHours)
            stmt.setString(5, initialStatus)
            stmt.setBoolean(6, aiLabeledByOwner)
            stmt.setStringOrNull(7, locationLabel?.trim()?.take(120)?.ifBlank { null })
            stmt.setStringOrNull(8, linkUrl?.trim()?.take(1000)?.ifBlank { null })
            stmt.setStringOrNull(9, linkLabel?.trim()?.take(48)?.ifBlank { null })
            stmt.setStringOrNull(10, musicTrackId?.trim()?.take(64)?.ifBlank { null })
            stmt.setStringOrNull(11, musicTitle?.trim()?.take(120)?.ifBlank { null })
            stmt.setStringOrNull(12, musicArtist?.trim()?.take(120)?.ifBlank { null })
            stmt.setStringOrNull(13, musicPreviewUrl?.trim()?.take(1000)?.ifBlank { null })
            stmt.setStringOrNull(14, musicArtworkUrl?.trim()?.take(1000)?.ifBlank { null })
            stmt.setTimestamp(15, Timestamp.from(now))
            stmt.setTimestamp(16, Timestamp.from(expiresAt))
            stmt.executeUpdate()
        }

        // Validate custom audience strictly against mutual followers.
        if (safeVisibility == "CUSTOM" && customAudienceIds.isNotEmpty()) {
            val mutualIds = fetchMutualFriendIds(conn, ownerId)
            val validIds = customAudienceIds.distinct().filter { it in mutualIds && it != ownerId }
            conn.prepareStatement(
                """
                INSERT INTO story_custom_audience (story_id, owner_id, allowed_user_id)
                VALUES (?, ?, ?)
                ON CONFLICT DO NOTHING
                """.trimIndent()
            ).use { stmt ->
                for (uid in validIds) {
                    stmt.setObject(1, storyId)
                    stmt.setObject(2, ownerId)
                    stmt.setObject(3, uid)
                    stmt.addBatch()
                }
                stmt.executeBatch()
            }
        }

        val itemRecords = mutableListOf<StoryItemRecord>()
        items.take(StoryMediaInspector.MAX_PHOTOS_PER_STORY).forEachIndexed { idx, input ->
            val itemId = UUID.randomUUID()
            val clampedTrimEnd = if (input.mediaKind == "VIDEO") {
                val rawEnd = if (input.trimEndMs > 0L) input.trimEndMs else input.durationMs
                minOf(rawEnd, input.trimStartMs + StoryMediaInspector.MAX_VIDEO_DURATION_MS)
            } else {
                0L
            }
            val itemState = if (input.mediaKind == "TEXT") "READY" else "UPLOADED"
            conn.prepareStatement(
                """
                INSERT INTO story_items (
                    id, story_id, owner_id, sort_order, media_kind, mime_type,
                    file_size_bytes, natural_width, natural_height, duration_ms,
                    trim_start_ms, trim_end_ms, original_storage_key,
                    text_body, text_bg_id, text_color_hex, text_font_id,
                    overlays_json, processing_state, created_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, itemId)
                stmt.setObject(2, storyId)
                stmt.setObject(3, ownerId)
                stmt.setInt(4, idx)
                stmt.setString(5, input.mediaKind)
                stmt.setStringOrNull(6, input.mimeType)
                stmt.setLong(7, input.fileSizeBytes.coerceAtLeast(0L))
                stmt.setInt(8, input.naturalWidth.coerceAtLeast(0))
                stmt.setInt(9, input.naturalHeight.coerceAtLeast(0))
                stmt.setLong(10, input.durationMs.coerceAtLeast(0L))
                stmt.setLong(11, input.trimStartMs.coerceAtLeast(0L))
                stmt.setLong(12, clampedTrimEnd.coerceAtLeast(0L))
                stmt.setStringOrNull(13, input.originalStorageKey)
                stmt.setStringOrNull(14, input.textBody?.take(800))
                stmt.setStringOrNull(15, input.textBgId?.take(48))
                stmt.setStringOrNull(16, input.textColorHex?.take(16))
                stmt.setStringOrNull(17, input.textFontId?.take(48))
                stmt.setString(18, input.overlaysJson.take(24_000).ifBlank { "[]" })
                stmt.setString(19, itemState)
                stmt.setTimestamp(20, Timestamp.from(now))
                stmt.executeUpdate()
            }

            // Enqueue async background processing job (idempotent; never blocks HTTP thread).
            if (input.mediaKind != "TEXT" || !input.textBody.isNullOrBlank()) {
                enqueueJob(conn, storyId, itemId, "story_item:$itemId:v1")
            }

            itemRecords.add(
                StoryItemRecord(
                    id = itemId,
                    storyId = storyId,
                    ownerId = ownerId,
                    sortOrder = idx,
                    mediaKind = input.mediaKind,
                    mimeType = input.mimeType,
                    fileSizeBytes = input.fileSizeBytes,
                    naturalWidth = input.naturalWidth,
                    naturalHeight = input.naturalHeight,
                    durationMs = input.durationMs,
                    trimStartMs = input.trimStartMs,
                    trimEndMs = clampedTrimEnd,
                    originalStorageKey = input.originalStorageKey,
                    processedMediaKey = null,
                    hlsPlaylistKey = null,
                    thumbnailKey = null,
                    captionVttKey = null,
                    textBody = input.textBody,
                    textBgId = input.textBgId,
                    textColorHex = input.textColorHex,
                    textFontId = input.textFontId,
                    overlaysJson = input.overlaysJson,
                    processingState = itemState,
                    processingError = null,
                    createdAtEpochMs = now.toEpochMilli()
                )
            )
        }

        val ownerMeta = fetchUserMeta(conn, ownerId)
        StoryGroupRecord(
            storyId = storyId,
            ownerId = ownerId,
            ownerDisplayName = ownerMeta.first,
            ownerUsername = ownerMeta.second,
            ownerAvatarKey = ownerMeta.third,
            ownerLastActiveAtEpochMs = now.toEpochMilli(),
            isOwner = true,
            isMutualFriend = false,
            isFollowing = false,
            visibility = safeVisibility,
            expiresHours = safeHours,
            status = initialStatus,
            aiLabeledByOwner = aiLabeledByOwner,
            aiDetected = false,
            aiDetectionSource = null,
            moderationStatus = "PENDING",
            locationLabel = locationLabel,
            linkUrl = linkUrl,
            linkLabel = linkLabel,
            musicTrackId = musicTrackId,
            musicTitle = musicTitle,
            musicArtist = musicArtist,
            musicPreviewUrl = musicPreviewUrl,
            musicArtworkUrl = musicArtworkUrl,
            createdAtEpochMs = now.toEpochMilli(),
            expiresAtEpochMs = expiresAt.toEpochMilli(),
            items = itemRecords
        )
    }

    fun getRankedFeed(viewerId: UUID, includeSeen: Boolean = true): List<StoryGroupRecord> = withServiceTx { conn ->
        val rows = conn.prepareStatement(
            """
            SELECT
                s.id, s.owner_id, s.visibility, s.expires_hours, s.status,
                s.ai_labeled_by_owner, s.ai_detected, s.ai_detection_source, s.moderation_status,
                s.moderation_risk_score, s.moderation_confidence_level, s.moderation_reason, s.moderation_categories_json,
                (SELECT a.status FROM story_moderation_appeals a WHERE a.story_id = s.id AND a.owner_id = s.owner_id LIMIT 1) AS appeal_status,
                s.location_label, s.link_url, s.link_label,
                s.music_track_id, s.music_title, s.music_artist, s.music_preview_url, s.music_artwork_url,
                s.created_at, s.expires_at,
                u.display_name, u.username, u.avatar_key, u.last_active_at,
                EXISTS (
                    SELECT 1 FROM user_follows f1
                    WHERE f1.follower_id = ? AND f1.followee_id = s.owner_id
                ) AS is_following,
                EXISTS (
                    SELECT 1 FROM user_follows f2
                    WHERE f2.follower_id = s.owner_id AND f2.followee_id = ?
                ) AS follows_viewer
            FROM stories s
            JOIN users u ON u.id = s.owner_id
            WHERE s.deleted_at IS NULL
              AND s.expires_at > NOW()
              AND s.status IN ('UPLOADED', 'PROCESSING', 'READY')
              AND (s.moderation_status <> 'REJECTED' OR s.owner_id = ?)
              AND NOT EXISTS (
                  SELECT 1 FROM user_blocks b
                  WHERE (b.blocker_id = ? AND b.blocked_id = s.owner_id)
                     OR (b.blocker_id = s.owner_id AND b.blocked_id = ?)
              )
              AND (
                  s.owner_id = ?
                  OR NOT EXISTS (
                      SELECT 1 FROM story_mutes m
                      WHERE m.user_id = ? AND m.muted_user_id = s.owner_id
                  )
              )
              AND (
                  s.owner_id = ?
                  OR s.visibility = 'PUBLIC'
                  OR (
                      s.visibility = 'FRIENDS'
                      AND EXISTS (
                          SELECT 1 FROM user_follows f1
                          JOIN user_follows f2
                            ON f1.follower_id = f2.followee_id
                           AND f1.followee_id = f2.follower_id
                          WHERE f1.follower_id = ? AND f1.followee_id = s.owner_id
                      )
                  )
                  OR (
                      s.visibility = 'CUSTOM'
                      AND EXISTS (
                          SELECT 1 FROM story_custom_audience sca
                          WHERE sca.story_id = s.id AND sca.allowed_user_id = ?
                      )
                  )
              )
            ORDER BY s.created_at DESC
            LIMIT 80
            """.trimIndent()
        ).use { stmt ->
            for (i in 1..10) stmt.setObject(i, viewerId)
            stmt.executeQuery().use { rs ->
                val list = mutableListOf<StoryGroupRecord>()
                while (rs.next()) {
                    val ownerId = rs.getObject("owner_id", UUID::class.java)
                    val isOwner = ownerId == viewerId
                    val isFollowing = rs.getBoolean("is_following")
                    val followsViewer = rs.getBoolean("follows_viewer")
                    list.add(
                        StoryGroupRecord(
                            storyId = rs.getObject("id", UUID::class.java),
                            ownerId = ownerId,
                            ownerDisplayName = rs.getString("display_name") ?: "",
                            ownerUsername = rs.getString("username") ?: "",
                            ownerAvatarKey = rs.getString("avatar_key"),
                            ownerLastActiveAtEpochMs = rs.getTimestamp("last_active_at")?.toInstant()?.toEpochMilli() ?: 0L,
                            isOwner = isOwner,
                            isMutualFriend = isFollowing && followsViewer,
                            isFollowing = isFollowing,
                            visibility = rs.getString("visibility"),
                            expiresHours = rs.getInt("expires_hours"),
                            status = rs.getString("status"),
                            aiLabeledByOwner = rs.getBoolean("ai_labeled_by_owner"),
                            aiDetected = rs.getBoolean("ai_detected"),
                            aiDetectionSource = rs.getString("ai_detection_source"),
                            moderationStatus = rs.getString("moderation_status"),
                            moderationRiskScore = if (isOwner) rs.getDouble("moderation_risk_score") else 0.0,
                            moderationConfidenceLevel = if (isOwner) (rs.getString("moderation_confidence_level") ?: "LOW") else "LOW",
                            moderationReason = if (isOwner) rs.getString("moderation_reason") else null,
                            moderationCategoriesJson = if (isOwner) (rs.getString("moderation_categories_json") ?: "[]") else "[]",
                            appealStatus = if (isOwner) rs.getString("appeal_status") else null,
                            locationLabel = rs.getString("location_label"),
                            linkUrl = rs.getString("link_url"),
                            linkLabel = rs.getString("link_label"),
                            musicTrackId = rs.getString("music_track_id"),
                            musicTitle = rs.getString("music_title"),
                            musicArtist = rs.getString("music_artist"),
                            musicPreviewUrl = rs.getString("music_preview_url"),
                            musicArtworkUrl = rs.getString("music_artwork_url"),
                            createdAtEpochMs = rs.getTimestamp("created_at").toInstant().toEpochMilli(),
                            expiresAtEpochMs = rs.getTimestamp("expires_at").toInstant().toEpochMilli()
                        )
                    )
                }
                list
            }
        }

        val hydrated = rows.map { g ->
            val items = loadItemsForStory(conn, g.storyId, viewerId, g.isOwner)
            val customIds = if (g.isOwner && g.visibility == "CUSTOM") loadCustomAudienceIds(conn, g.storyId) else emptyList()
            g.copy(items = items, customAudienceIds = customIds)
        }.filter { it.items.isNotEmpty() }

        val filtered = if (includeSeen) hydrated else hydrated.filter { it.isOwner || !it.allItemsViewed }
        StoryFeedRanker.rank(filtered)
    }

    fun getStoryForViewer(viewerId: UUID, storyId: UUID): StoryGroupRecord? =
        getRankedFeed(viewerId, includeSeen = true).firstOrNull { it.storyId == storyId }

    fun canUserAccessStorageKey(userId: UUID, storageKey: String): Boolean = withServiceTx { conn ->
        conn.prepareStatement(
            """
            SELECT s.owner_id, s.visibility, s.id, s.deleted_at, s.expires_at, s.moderation_status
            FROM story_items si
            JOIN stories s ON s.id = si.story_id
            WHERE si.original_storage_key = ?
               OR si.processed_media_key = ?
               OR si.hls_playlist_key = ?
               OR si.thumbnail_key = ?
               OR si.caption_vtt_key = ?
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            for (i in 1..5) stmt.setString(i, storageKey)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) return@withServiceTx false
                val ownerId = rs.getObject("owner_id", UUID::class.java)
                if (ownerId == userId) return@withServiceTx true
                if (rs.getTimestamp("deleted_at") != null) return@withServiceTx false
                if (rs.getTimestamp("expires_at").toInstant().isBefore(Instant.now())) return@withServiceTx false
                if (rs.getString("moderation_status") == "REJECTED") return@withServiceTx false
                val vis = rs.getString("visibility")
                val storyId = rs.getObject("id", UUID::class.java)
                when (vis) {
                    "PUBLIC" -> !isBlockedBetween(conn, userId, ownerId)
                    "FRIENDS" -> !isBlockedBetween(conn, userId, ownerId) && isMutualFriend(conn, userId, ownerId)
                    "CUSTOM" -> !isBlockedBetween(conn, userId, ownerId) && isInCustomAudience(conn, storyId, userId)
                    else -> false
                }
            }
        }
    }

    fun updateStoryPrivacy(
        ownerId: UUID,
        storyId: UUID,
        visibility: String,
        customAudienceIds: List<UUID>
    ): Boolean = withServiceTx { conn ->
        val safeVis = StoryFeedRanker.normalizeVisibility(visibility)
        val updated = conn.prepareStatement(
            "UPDATE stories SET visibility = ? WHERE id = ? AND owner_id = ? AND deleted_at IS NULL"
        ).use { stmt ->
            stmt.setString(1, safeVis)
            stmt.setObject(2, storyId)
            stmt.setObject(3, ownerId)
            stmt.executeUpdate()
        }
        if (updated == 0) return@withServiceTx false
        conn.prepareStatement("DELETE FROM story_custom_audience WHERE story_id = ? AND owner_id = ?").use { stmt ->
            stmt.setObject(1, storyId)
            stmt.setObject(2, ownerId)
            stmt.executeUpdate()
        }
        if (safeVis == "CUSTOM" && customAudienceIds.isNotEmpty()) {
            val mutualIds = fetchMutualFriendIds(conn, ownerId)
            conn.prepareStatement(
                "INSERT INTO story_custom_audience (story_id, owner_id, allowed_user_id) VALUES (?, ?, ?) ON CONFLICT DO NOTHING"
            ).use { stmt ->
                for (uid in customAudienceIds.distinct().filter { it in mutualIds && it != ownerId }) {
                    stmt.setObject(1, storyId)
                    stmt.setObject(2, ownerId)
                    stmt.setObject(3, uid)
                    stmt.addBatch()
                }
                stmt.executeBatch()
            }
        }
        true
    }

    fun softDeleteStory(ownerId: UUID, storyId: UUID): Boolean = withServiceTx { conn ->
        conn.prepareStatement(
            "UPDATE stories SET deleted_at = NOW(), status = 'DELETED' WHERE id = ? AND owner_id = ? AND deleted_at IS NULL"
        ).use { stmt ->
            stmt.setObject(1, storyId)
            stmt.setObject(2, ownerId)
            stmt.executeUpdate() > 0
        }
    }

    fun recordView(viewerId: UUID, storyItemId: UUID): Boolean = withServiceTx { conn ->
        val meta = fetchItemOwnerAndStory(conn, storyItemId) ?: return@withServiceTx false
        if (meta.ownerId == viewerId) return@withServiceTx true // Owner viewing own story doesn't inflate views
        if (!canViewStory(conn, viewerId, meta.storyId, meta.ownerId)) return@withServiceTx false
        conn.prepareStatement(
            """
            INSERT INTO story_views (story_item_id, story_id, owner_id, viewer_id, viewed_at)
            VALUES (?, ?, ?, ?, NOW())
            ON CONFLICT (story_item_id, viewer_id) DO NOTHING
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, storyItemId)
            stmt.setObject(2, meta.storyId)
            stmt.setObject(3, meta.ownerId)
            stmt.setObject(4, viewerId)
            stmt.executeUpdate()
        }
        true
    }

    fun toggleLike(viewerId: UUID, storyItemId: UUID): Pair<Boolean, Long>? = withServiceTx { conn ->
        val meta = fetchItemOwnerAndStory(conn, storyItemId) ?: return@withServiceTx null
        if (!canViewStory(conn, viewerId, meta.storyId, meta.ownerId)) return@withServiceTx null
        val exists = conn.prepareStatement(
            "SELECT 1 FROM story_likes WHERE story_item_id = ? AND liker_id = ?"
        ).use { stmt ->
            stmt.setObject(1, storyItemId)
            stmt.setObject(2, viewerId)
            stmt.executeQuery().use { it.next() }
        }
        val likedNow = if (exists) {
            conn.prepareStatement("DELETE FROM story_likes WHERE story_item_id = ? AND liker_id = ?").use { stmt ->
                stmt.setObject(1, storyItemId)
                stmt.setObject(2, viewerId)
                stmt.executeUpdate()
            }
            false
        } else {
            conn.prepareStatement(
                "INSERT INTO story_likes (story_item_id, story_id, owner_id, liker_id, liked_at) VALUES (?, ?, ?, ?, NOW())"
            ).use { stmt ->
                stmt.setObject(1, storyItemId)
                stmt.setObject(2, meta.storyId)
                stmt.setObject(3, meta.ownerId)
                stmt.setObject(4, viewerId)
                stmt.executeUpdate()
            }
            true
        }
        val count = conn.prepareStatement("SELECT COUNT(*) FROM story_likes WHERE story_item_id = ?").use { stmt ->
            stmt.setObject(1, storyItemId)
            stmt.executeQuery().use { if (it.next()) it.getLong(1) else 0L }
        }
        likedNow to count
    }

    fun listViewers(ownerId: UUID, storyItemId: UUID): List<StoryAudienceMemberRecord>? = withUserRls(ownerId) { conn ->
        val owns = conn.prepareStatement(
            "SELECT 1 FROM story_items WHERE id = ? AND owner_id = ?"
        ).use { stmt ->
            stmt.setObject(1, storyItemId)
            stmt.setObject(2, ownerId)
            stmt.executeQuery().use { it.next() }
        }
        if (!owns) return@withUserRls null
        conn.prepareStatement(
            """
            SELECT u.id, u.display_name, u.username, u.avatar_key, v.viewed_at,
                   EXISTS (
                       SELECT 1 FROM user_follows f1
                       JOIN user_follows f2
                         ON f1.follower_id = f2.followee_id AND f1.followee_id = f2.follower_id
                       WHERE f1.follower_id = ? AND f1.followee_id = u.id
                   ) AS is_mutual
            FROM story_views v
            JOIN users u ON u.id = v.viewer_id
            WHERE v.story_item_id = ? AND v.owner_id = ?
            ORDER BY v.viewed_at DESC
            LIMIT 200
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, ownerId)
            stmt.setObject(2, storyItemId)
            stmt.setObject(3, ownerId)
            stmt.executeQuery().use { rs ->
                val out = mutableListOf<StoryAudienceMemberRecord>()
                while (rs.next()) {
                    out.add(
                        StoryAudienceMemberRecord(
                            userId = rs.getObject("id", UUID::class.java),
                            displayName = rs.getString("display_name") ?: "",
                            username = rs.getString("username") ?: "",
                            avatarKey = rs.getString("avatar_key"),
                            isMutualFriend = rs.getBoolean("is_mutual"),
                            timestampEpochMs = rs.getTimestamp("viewed_at").toInstant().toEpochMilli()
                        )
                    )
                }
                out
            }
        }
    }

    fun listLikers(ownerId: UUID, storyItemId: UUID): List<StoryAudienceMemberRecord>? = withUserRls(ownerId) { conn ->
        val owns = conn.prepareStatement(
            "SELECT 1 FROM story_items WHERE id = ? AND owner_id = ?"
        ).use { stmt ->
            stmt.setObject(1, storyItemId)
            stmt.setObject(2, ownerId)
            stmt.executeQuery().use { it.next() }
        }
        if (!owns) return@withUserRls null
        conn.prepareStatement(
            """
            SELECT u.id, u.display_name, u.username, u.avatar_key, l.liked_at,
                   EXISTS (
                       SELECT 1 FROM user_follows f1
                       JOIN user_follows f2
                         ON f1.follower_id = f2.followee_id AND f1.followee_id = f2.follower_id
                       WHERE f1.follower_id = ? AND f1.followee_id = u.id
                   ) AS is_mutual
            FROM story_likes l
            JOIN users u ON u.id = l.liker_id
            WHERE l.story_item_id = ? AND l.owner_id = ?
            ORDER BY l.liked_at DESC
            LIMIT 200
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, ownerId)
            stmt.setObject(2, storyItemId)
            stmt.setObject(3, ownerId)
            stmt.executeQuery().use { rs ->
                val out = mutableListOf<StoryAudienceMemberRecord>()
                while (rs.next()) {
                    out.add(
                        StoryAudienceMemberRecord(
                            userId = rs.getObject("id", UUID::class.java),
                            displayName = rs.getString("display_name") ?: "",
                            username = rs.getString("username") ?: "",
                            avatarKey = rs.getString("avatar_key"),
                            isMutualFriend = rs.getBoolean("is_mutual"),
                            timestampEpochMs = rs.getTimestamp("liked_at").toInstant().toEpochMilli()
                        )
                    )
                }
                out
            }
        }
    }

    fun setMuted(viewerId: UUID, targetUserId: UUID, muted: Boolean): Boolean = withUserRls(viewerId) { conn ->
        if (viewerId == targetUserId) return@withUserRls false
        if (muted) {
            conn.prepareStatement(
                "INSERT INTO story_mutes (user_id, muted_user_id) VALUES (?, ?) ON CONFLICT DO NOTHING"
            ).use { stmt ->
                stmt.setObject(1, viewerId)
                stmt.setObject(2, targetUserId)
                stmt.executeUpdate()
            }
        } else {
            conn.prepareStatement(
                "DELETE FROM story_mutes WHERE user_id = ? AND muted_user_id = ?"
            ).use { stmt ->
                stmt.setObject(1, viewerId)
                stmt.setObject(2, targetUserId)
                stmt.executeUpdate()
            }
        }
        true
    }

    fun submitReport(reporterId: UUID, storyItemId: UUID, reason: String, details: String): UUID? = withServiceTx { conn ->
        val meta = fetchItemOwnerAndStory(conn, storyItemId) ?: return@withServiceTx null
        if (meta.ownerId == reporterId) return@withServiceTx null
        val id = UUID.randomUUID()
        conn.prepareStatement(
            """
            INSERT INTO story_reports (id, story_item_id, story_id, reporter_id, reason, details, status)
            VALUES (?, ?, ?, ?, ?, ?, 'OPEN')
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, id)
            stmt.setObject(2, storyItemId)
            stmt.setObject(3, meta.storyId)
            stmt.setObject(4, reporterId)
            stmt.setString(5, reason.take(64).ifBlank { "OTHER" })
            stmt.setString(6, details.take(600))
            stmt.executeUpdate()
        }
        id
    }

    fun getItemSnapshotForReply(viewerId: UUID, storyItemId: UUID): Triple<UUID, String, String>? = withServiceTx { conn ->
        val meta = fetchItemOwnerAndStory(conn, storyItemId) ?: return@withServiceTx null
        if (meta.ownerId == viewerId) return@withServiceTx null
        if (!canViewStory(conn, viewerId, meta.storyId, meta.ownerId)) return@withServiceTx null
        conn.prepareStatement("SELECT media_kind, COALESCE(text_body, '') FROM story_items WHERE id = ?").use { stmt ->
            stmt.setObject(1, storyItemId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) null
                else Triple(meta.ownerId, rs.getString(1), rs.getString(2).take(120))
            }
        }
    }

    // ---- Background Job Queue (FOR UPDATE SKIP LOCKED, idempotent, retryable) ----

    fun claimNextJob(workerId: String): StoryJobRecord? = withServiceTx { conn ->
        val row = conn.prepareStatement(
            """
            SELECT id, idempotency_key, story_id, story_item_id, status, stage,
                   attempts, max_attempts, last_error, processing_duration_ms
            FROM story_processing_jobs
            WHERE status IN ('QUEUED', 'FAILED')
              AND attempts < max_attempts
              AND run_after <= NOW()
            ORDER BY run_after ASC, created_at ASC
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """.trimIndent()
        ).use { stmt ->
            stmt.executeQuery().use { rs ->
                if (!rs.next()) null
                else StoryJobRecord(
                    id = rs.getObject("id", UUID::class.java),
                    idempotencyKey = rs.getString("idempotency_key"),
                    storyId = rs.getObject("story_id", UUID::class.java),
                    storyItemId = rs.getObject("story_item_id", UUID::class.java),
                    status = rs.getString("status"),
                    stage = rs.getString("stage"),
                    attempts = rs.getInt("attempts"),
                    maxAttempts = rs.getInt("max_attempts"),
                    lastError = rs.getString("last_error"),
                    processingDurationMs = rs.getLong("processing_duration_ms")
                )
            }
        } ?: return@withServiceTx null

        conn.prepareStatement(
            """
            UPDATE story_processing_jobs
            SET status = 'RUNNING', attempts = attempts + 1, locked_by = ?, locked_at = NOW(), updated_at = NOW()
            WHERE id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setString(1, workerId)
            stmt.setObject(2, row.id)
            stmt.executeUpdate()
        }
        conn.prepareStatement("UPDATE story_items SET processing_state = 'PROCESSING' WHERE id = ?").use { stmt ->
            stmt.setObject(1, row.storyItemId)
            stmt.executeUpdate()
        }
        row.copy(status = "RUNNING", attempts = row.attempts + 1)
    }

    fun getItemForWorker(storyItemId: UUID): StoryItemRecord? = withServiceTx { conn ->
        conn.prepareStatement(
            """
            SELECT id, story_id, owner_id, sort_order, media_kind, mime_type,
                   file_size_bytes, natural_width, natural_height, duration_ms,
                   trim_start_ms, trim_end_ms, original_storage_key, processed_media_key,
                   hls_playlist_key, thumbnail_key, caption_vtt_key, text_body, text_bg_id,
                   text_color_hex, text_font_id, overlays_json, processing_state, processing_error,
                   created_at
            FROM story_items WHERE id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, storyItemId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) null
                else readStoryItem(rs)
            }
        }
    }

    fun markJobStage(jobId: UUID, stage: String) = withServiceTx { conn ->
        conn.prepareStatement("UPDATE story_processing_jobs SET stage = ?, updated_at = NOW() WHERE id = ?").use { stmt ->
            stmt.setString(1, stage)
            stmt.setObject(2, jobId)
            stmt.executeUpdate()
        }
    }

    fun updateItemThumbnail(storyItemId: UUID, thumbKey: String) = withServiceTx { conn ->
        conn.prepareStatement(
            "UPDATE story_items SET thumbnail_key = ? WHERE id = ?"
        ).use { stmt ->
            stmt.setString(1, thumbKey)
            stmt.setObject(2, storyItemId)
            stmt.executeUpdate()
        }
    }

    fun completeJob(
        jobId: UUID,
        storyId: UUID,
        storyItemId: UUID,
        processedKey: String?,
        hlsKey: String?,
        thumbKey: String?,
        captionKey: String?,
        width: Int,
        height: Int,
        aiDetected: Boolean,
        aiSource: String?,
        moderationStatus: String,
        moderationRiskScore: Double = 0.0,
        moderationConfidenceLevel: String = "LOW",
        moderationReason: String? = null,
        moderationCategoriesJson: String = "[]",
        durationMs: Long
    ) = withServiceTx { conn ->
        conn.prepareStatement(
            """
            UPDATE story_items
            SET processed_media_key = COALESCE(?, processed_media_key),
                hls_playlist_key = COALESCE(?, hls_playlist_key),
                thumbnail_key = COALESCE(?, thumbnail_key),
                caption_vtt_key = COALESCE(?, caption_vtt_key),
                natural_width = CASE WHEN ? > 0 THEN ? ELSE natural_width END,
                natural_height = CASE WHEN ? > 0 THEN ? ELSE natural_height END,
                processing_state = 'READY',
                processing_error = NULL
            WHERE id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setStringOrNull(1, processedKey)
            stmt.setStringOrNull(2, hlsKey)
            stmt.setStringOrNull(3, thumbKey)
            stmt.setStringOrNull(4, captionKey)
            stmt.setInt(5, width); stmt.setInt(6, width)
            stmt.setInt(7, height); stmt.setInt(8, height)
            stmt.setObject(9, storyItemId)
            stmt.executeUpdate()
        }
        conn.prepareStatement(
            """
            UPDATE stories
            SET status = CASE WHEN status = 'DELETED' THEN 'DELETED' ELSE 'READY' END,
                ai_detected = ai_detected OR ?,
                ai_detection_source = COALESCE(?, ai_detection_source),
                moderation_status = ?,
                moderation_risk_score = ?,
                moderation_confidence_level = ?,
                moderation_reason = ?,
                moderation_categories_json = ?
            WHERE id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setBoolean(1, aiDetected)
            stmt.setStringOrNull(2, aiSource)
            stmt.setString(3, moderationStatus)
            stmt.setDouble(4, moderationRiskScore.coerceIn(0.0, 1.0))
            stmt.setString(5, moderationConfidenceLevel)
            stmt.setStringOrNull(6, moderationReason?.take(240))
            stmt.setString(7, moderationCategoriesJson.take(1000))
            stmt.setObject(8, storyId)
            stmt.executeUpdate()
        }
        conn.prepareStatement(
            """
            UPDATE story_processing_jobs
            SET status = 'COMPLETED', stage = 'DONE', processing_duration_ms = ?,
                last_error = NULL, locked_by = NULL, locked_at = NULL, updated_at = NOW()
            WHERE id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setLong(1, durationMs.coerceAtLeast(0L))
            stmt.setObject(2, jobId)
            stmt.executeUpdate()
        }
    }

    fun failJob(job: StoryJobRecord, error: String, durationMs: Long) = withServiceTx { conn ->
        val deadLetter = job.attempts >= job.maxAttempts
        val backoffSec = (15L shl job.attempts.coerceIn(0, 6)).coerceAtMost(900L)
        conn.prepareStatement(
            """
            UPDATE story_processing_jobs
            SET status = ?, last_error = ?, processing_duration_ms = ?,
                run_after = NOW() + make_interval(secs => ?),
                locked_by = NULL, locked_at = NULL, updated_at = NOW()
            WHERE id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setString(1, if (deadLetter) "DEAD_LETTER" else "FAILED")
            stmt.setString(2, error.take(500))
            stmt.setLong(3, durationMs.coerceAtLeast(0L))
            stmt.setLong(4, backoffSec)
            stmt.setObject(5, job.id)
            stmt.executeUpdate()
        }
        if (deadLetter) {
            conn.prepareStatement("UPDATE story_items SET processing_state = 'FAILED', processing_error = ? WHERE id = ?").use { stmt ->
                stmt.setString(1, error.take(300))
                stmt.setObject(2, job.storyItemId)
                stmt.executeUpdate()
            }
            conn.prepareStatement("UPDATE stories SET status = 'FAILED' WHERE id = ? AND status <> 'DELETED'").use { stmt ->
                stmt.setObject(1, job.storyId)
                stmt.executeUpdate()
            }
        }
    }

    fun recordFingerprint(storyItemId: UUID, frameIndex: Int, frameTsMs: Long, sha256Hex: String?, dhashHex: String) =
        withServiceTx { conn ->
            conn.prepareStatement(
                """
                INSERT INTO story_media_fingerprints (id, story_item_id, frame_index, frame_ts_ms, sha256_hex, dhash_hex)
                VALUES (?, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, UUID.randomUUID())
                stmt.setObject(2, storyItemId)
                stmt.setInt(3, frameIndex)
                stmt.setLong(4, frameTsMs)
                stmt.setStringOrNull(5, sha256Hex)
                stmt.setString(6, dhashHex)
                stmt.executeUpdate()
            }
        }

    fun recordModerationEvent(
        storyItemId: UUID,
        provider: String,
        model: String?,
        flagged: Boolean,
        aiSourceDetected: Boolean,
        status: String,
        detailsJson: String,
        riskScore: Double = 0.0,
        confidenceLevel: String = "LOW",
        reason: String? = null,
        categoriesJson: String = "[]"
    ) = withServiceTx { conn ->
        conn.prepareStatement(
            """
            INSERT INTO story_moderation_events (
                id, story_item_id, provider, model, flagged, ai_source_detected,
                status, details_json, risk_score, confidence_level, reason, categories_json
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, UUID.randomUUID())
            stmt.setObject(2, storyItemId)
            stmt.setString(3, provider)
            stmt.setStringOrNull(4, model)
            stmt.setBoolean(5, flagged)
            stmt.setBoolean(6, aiSourceDetected)
            stmt.setString(7, status)
            stmt.setString(8, detailsJson.take(8000))
            stmt.setDouble(9, riskScore.coerceIn(0.0, 1.0))
            stmt.setString(10, confidenceLevel)
            stmt.setStringOrNull(11, reason?.take(240))
            stmt.setString(12, categoriesJson.take(1000))
            stmt.executeUpdate()
        }
    }

    fun submitModerationAppeal(ownerId: UUID, storyId: UUID, note: String): String? = withUserRls(ownerId) { conn ->
        val modStatus = conn.prepareStatement(
            "SELECT moderation_status FROM stories WHERE id = ? AND owner_id = ? AND deleted_at IS NULL"
        ).use { stmt ->
            stmt.setObject(1, storyId)
            stmt.setObject(2, ownerId)
            stmt.executeQuery().use { if (it.next()) it.getString(1) else null }
        } ?: return@withUserRls null
        if (modStatus != "FLAGGED" && modStatus != "REJECTED") {
            return@withUserRls "NOT_FLAGGED"
        }
        val inserted = conn.prepareStatement(
            """
            INSERT INTO story_moderation_appeals (id, story_id, owner_id, note, status)
            VALUES (?, ?, ?, ?, 'PENDING')
            ON CONFLICT (story_id, owner_id) DO NOTHING
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, UUID.randomUUID())
            stmt.setObject(2, storyId)
            stmt.setObject(3, ownerId)
            stmt.setString(4, note.trim().take(500))
            stmt.executeUpdate()
        }
        if (inserted > 0) "PENDING" else "ALREADY_SUBMITTED"
    }

    fun getJobForOwner(ownerId: UUID, jobId: UUID): StoryJobRecord? = withUserRls(ownerId) { conn ->
        conn.prepareStatement(
            """
            SELECT j.id, j.idempotency_key, j.story_id, j.story_item_id, j.status,
                   j.stage, j.attempts, j.max_attempts, j.last_error, j.processing_duration_ms
            FROM story_processing_jobs j
            JOIN stories s ON s.id = j.story_id
            WHERE j.id = ? AND s.owner_id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, jobId)
            stmt.setObject(2, ownerId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) null
                else StoryJobRecord(
                    id = rs.getObject("id", UUID::class.java),
                    idempotencyKey = rs.getString("idempotency_key"),
                    storyId = rs.getObject("story_id", UUID::class.java),
                    storyItemId = rs.getObject("story_item_id", UUID::class.java),
                    status = rs.getString("status"),
                    stage = rs.getString("stage"),
                    attempts = rs.getInt("attempts"),
                    maxAttempts = rs.getInt("max_attempts"),
                    lastError = rs.getString("last_error"),
                    processingDurationMs = rs.getLong("processing_duration_ms")
                )
            }
        }
    }

    fun getWorkerMetrics(): StoryWorkerMetricsRecord = withServiceTx { conn ->
        conn.prepareStatement(
            """
            SELECT
                COUNT(*) FILTER (WHERE status = 'QUEUED') AS queued_cnt,
                COUNT(*) FILTER (WHERE status = 'RUNNING') AS running_cnt,
                COUNT(*) FILTER (WHERE status = 'COMPLETED') AS completed_cnt,
                COUNT(*) FILTER (WHERE status = 'FAILED') AS failed_cnt,
                COUNT(*) FILTER (WHERE status = 'DEAD_LETTER') AS dead_cnt,
                COALESCE(AVG(processing_duration_ms) FILTER (WHERE status = 'COMPLETED'), 0)::bigint AS avg_ms
            FROM story_processing_jobs
            """.trimIndent()
        ).use { stmt ->
            stmt.executeQuery().use { rs ->
                rs.next()
                StoryWorkerMetricsRecord(
                    queuedCount = rs.getLong("queued_cnt"),
                    runningCount = rs.getLong("running_cnt"),
                    completedCount = rs.getLong("completed_cnt"),
                    failedCount = rs.getLong("failed_cnt"),
                    deadLetterCount = rs.getLong("dead_cnt"),
                    avgDurationMs = rs.getLong("avg_ms")
                )
            }
        }
    }

    fun listMutualFriends(ownerId: UUID): List<StoryAudienceMemberRecord> = withServiceTx { conn ->
        conn.prepareStatement(
            """
            SELECT u.id, u.display_name, u.username, u.avatar_key, u.last_active_at
            FROM user_follows f1
            JOIN user_follows f2
              ON f1.follower_id = f2.followee_id AND f1.followee_id = f2.follower_id
            JOIN users u ON u.id = f1.followee_id
            WHERE f1.follower_id = ?
              AND NOT EXISTS (
                  SELECT 1 FROM user_blocks b
                  WHERE (b.blocker_id = ? AND b.blocked_id = u.id)
                     OR (b.blocker_id = u.id AND b.blocked_id = ?)
              )
            ORDER BY u.display_name ASC
            LIMIT 200
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, ownerId)
            stmt.setObject(2, ownerId)
            stmt.setObject(3, ownerId)
            stmt.executeQuery().use { rs ->
                val out = mutableListOf<StoryAudienceMemberRecord>()
                while (rs.next()) {
                    out.add(
                        StoryAudienceMemberRecord(
                            userId = rs.getObject("id", UUID::class.java),
                            displayName = rs.getString("display_name") ?: "",
                            username = rs.getString("username") ?: "",
                            avatarKey = rs.getString("avatar_key"),
                            isMutualFriend = true,
                            timestampEpochMs = rs.getTimestamp("last_active_at")?.toInstant()?.toEpochMilli() ?: 0L
                        )
                    )
                }
                out
            }
        }
    }

    private fun enqueueJob(conn: Connection, storyId: UUID, storyItemId: UUID, idempotencyKey: String) {
        conn.prepareStatement(
            """
            INSERT INTO story_processing_jobs (id, idempotency_key, story_id, story_item_id, status, stage)
            VALUES (?, ?, ?, ?, 'QUEUED', 'VALIDATE')
            ON CONFLICT (idempotency_key) DO NOTHING
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, UUID.randomUUID())
            stmt.setString(2, idempotencyKey)
            stmt.setObject(3, storyId)
            stmt.setObject(4, storyItemId)
            stmt.executeUpdate()
        }
    }

    private fun loadItemsForStory(
        conn: Connection,
        storyId: UUID,
        viewerId: UUID,
        isOwner: Boolean
    ): List<StoryItemRecord> = conn.prepareStatement(
        """
        SELECT si.id, si.story_id, si.owner_id, si.sort_order, si.media_kind, si.mime_type,
               si.file_size_bytes, si.natural_width, si.natural_height, si.duration_ms,
               si.trim_start_ms, si.trim_end_ms, si.original_storage_key, si.processed_media_key,
               si.hls_playlist_key, si.thumbnail_key, si.caption_vtt_key, si.text_body, si.text_bg_id,
               si.text_color_hex, si.text_font_id, si.overlays_json, si.processing_state, si.processing_error,
               si.created_at,
               EXISTS (SELECT 1 FROM story_views v WHERE v.story_item_id = si.id AND v.viewer_id = ?) AS viewed,
               EXISTS (SELECT 1 FROM story_likes l WHERE l.story_item_id = si.id AND l.liker_id = ?) AS liked,
               CASE WHEN ? THEN (SELECT COUNT(*) FROM story_views v WHERE v.story_item_id = si.id) ELSE 0 END AS views_cnt,
               CASE WHEN ? THEN (SELECT COUNT(*) FROM story_likes l WHERE l.story_item_id = si.id) ELSE 0 END AS likes_cnt
        FROM story_items si
        WHERE si.story_id = ?
        ORDER BY si.sort_order ASC
        """.trimIndent()
    ).use { stmt ->
        stmt.setObject(1, viewerId)
        stmt.setObject(2, viewerId)
        stmt.setBoolean(3, isOwner)
        stmt.setBoolean(4, isOwner)
        stmt.setObject(5, storyId)
        stmt.executeQuery().use { rs ->
            val list = mutableListOf<StoryItemRecord>()
            while (rs.next()) {
                list.add(
                    readStoryItem(rs).copy(
                        isViewedByViewer = rs.getBoolean("viewed"),
                        isLikedByViewer = rs.getBoolean("liked"),
                        viewsCount = rs.getLong("views_cnt"),
                        likesCount = rs.getLong("likes_cnt")
                    )
                )
            }
            list
        }
    }

    private fun readStoryItem(rs: java.sql.ResultSet) = StoryItemRecord(
        id = rs.getObject("id", UUID::class.java),
        storyId = rs.getObject("story_id", UUID::class.java),
        ownerId = rs.getObject("owner_id", UUID::class.java),
        sortOrder = rs.getInt("sort_order"),
        mediaKind = rs.getString("media_kind"),
        mimeType = rs.getString("mime_type"),
        fileSizeBytes = rs.getLong("file_size_bytes"),
        naturalWidth = rs.getInt("natural_width"),
        naturalHeight = rs.getInt("natural_height"),
        durationMs = rs.getLong("duration_ms"),
        trimStartMs = rs.getLong("trim_start_ms"),
        trimEndMs = rs.getLong("trim_end_ms"),
        originalStorageKey = rs.getString("original_storage_key"),
        processedMediaKey = rs.getString("processed_media_key"),
        hlsPlaylistKey = rs.getString("hls_playlist_key"),
        thumbnailKey = rs.getString("thumbnail_key"),
        captionVttKey = rs.getString("caption_vtt_key"),
        textBody = rs.getString("text_body"),
        textBgId = rs.getString("text_bg_id"),
        textColorHex = rs.getString("text_color_hex"),
        textFontId = rs.getString("text_font_id"),
        overlaysJson = rs.getString("overlays_json") ?: "[]",
        processingState = rs.getString("processing_state"),
        processingError = rs.getString("processing_error"),
        createdAtEpochMs = rs.getTimestamp("created_at").toInstant().toEpochMilli()
    )

    private fun loadCustomAudienceIds(conn: Connection, storyId: UUID): List<UUID> =
        conn.prepareStatement("SELECT allowed_user_id FROM story_custom_audience WHERE story_id = ?").use { stmt ->
            stmt.setObject(1, storyId)
            stmt.executeQuery().use { rs ->
                val list = mutableListOf<UUID>()
                while (rs.next()) list.add(rs.getObject(1, UUID::class.java))
                list
            }
        }

    private fun fetchMutualFriendIds(conn: Connection, userId: UUID): Set<UUID> =
        conn.prepareStatement(
            """
            SELECT f1.followee_id
            FROM user_follows f1
            JOIN user_follows f2
              ON f1.follower_id = f2.followee_id AND f1.followee_id = f2.follower_id
            WHERE f1.follower_id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { rs ->
                val out = mutableSetOf<UUID>()
                while (rs.next()) out.add(rs.getObject(1, UUID::class.java))
                out
            }
        }

    private fun fetchUserMeta(conn: Connection, userId: UUID): Triple<String, String, String?> =
        conn.prepareStatement("SELECT display_name, username, avatar_key FROM users WHERE id = ?").use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) Triple("", "", null)
                else Triple(rs.getString(1) ?: "", rs.getString(2) ?: "", rs.getString(3))
            }
        }

    private data class ItemOwnerMeta(val storyId: UUID, val ownerId: UUID)

    private fun fetchItemOwnerAndStory(conn: Connection, itemId: UUID): ItemOwnerMeta? =
        conn.prepareStatement("SELECT story_id, owner_id FROM story_items WHERE id = ?").use { stmt ->
            stmt.setObject(1, itemId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) null
                else ItemOwnerMeta(rs.getObject(1, UUID::class.java), rs.getObject(2, UUID::class.java))
            }
        }

    private fun canViewStory(conn: Connection, viewerId: UUID, storyId: UUID, ownerId: UUID): Boolean {
        if (viewerId == ownerId) return true
        if (isBlockedBetween(conn, viewerId, ownerId)) return false
        return conn.prepareStatement(
            "SELECT visibility FROM stories WHERE id = ? AND deleted_at IS NULL AND expires_at > NOW() AND moderation_status <> 'REJECTED'"
        ).use { stmt ->
            stmt.setObject(1, storyId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) false
                else when (rs.getString(1)) {
                    "PUBLIC" -> true
                    "FRIENDS" -> isMutualFriend(conn, viewerId, ownerId)
                    "CUSTOM" -> isInCustomAudience(conn, storyId, viewerId)
                    else -> false
                }
            }
        }
    }

    private fun isMutualFriend(conn: Connection, a: UUID, b: UUID): Boolean =
        conn.prepareStatement(
            """
            SELECT 1 FROM user_follows f1
            JOIN user_follows f2
              ON f1.follower_id = f2.followee_id AND f1.followee_id = f2.follower_id
            WHERE f1.follower_id = ? AND f1.followee_id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, a)
            stmt.setObject(2, b)
            stmt.executeQuery().use { it.next() }
        }

    private fun isInCustomAudience(conn: Connection, storyId: UUID, userId: UUID): Boolean =
        conn.prepareStatement("SELECT 1 FROM story_custom_audience WHERE story_id = ? AND allowed_user_id = ?").use { stmt ->
            stmt.setObject(1, storyId)
            stmt.setObject(2, userId)
            stmt.executeQuery().use { it.next() }
        }

    private fun isBlockedBetween(conn: Connection, a: UUID, b: UUID): Boolean =
        conn.prepareStatement(
            "SELECT 1 FROM user_blocks WHERE (blocker_id = ? AND blocked_id = ?) OR (blocker_id = ? AND blocked_id = ?) LIMIT 1"
        ).use { stmt ->
            stmt.setObject(1, a); stmt.setObject(2, b)
            stmt.setObject(3, b); stmt.setObject(4, a)
            stmt.executeQuery().use { it.next() }
        }

    private fun java.sql.PreparedStatement.setStringOrNull(index: Int, value: String?) {
        if (value == null) setNull(index, Types.VARCHAR) else setString(index, value)
    }
}
