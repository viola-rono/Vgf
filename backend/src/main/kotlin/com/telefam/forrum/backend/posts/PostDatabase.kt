package com.telefam.forrum.backend.posts

import com.telefam.forrum.backend.auth.AuthDatabase
import java.sql.Connection
import java.sql.Timestamp
import java.sql.Types
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

data class PostUploadSessionRecord(
    val id: UUID,
    val ownerUserId: UUID,
    val mediaKind: String,
    val mimeType: String,
    val totalSizeBytes: Long,
    val chunkSizeBytes: Int,
    val totalChunks: Int,
    val expectedSha256: String?,
    val storageKey: String?,
    val status: String,
    val uploadedChunkIndices: List<Int> = emptyList(),
    val chunkKeysInOrder: List<String> = emptyList()
)

data class PostMediaInput(
    val mediaKind: String,
    val mimeType: String?,
    val fileSizeBytes: Long,
    val naturalWidth: Int,
    val naturalHeight: Int,
    val durationMs: Long,
    val trimStartMs: Long,
    val trimEndMs: Long,
    val autoTrimmed: Boolean,
    val originalStorageKey: String,
    val manualThumbnailKey: String?,
    val coverFrameMs: Long
)

data class PostMediaRecord(
    val id: UUID,
    val postId: UUID,
    val ownerUserId: UUID,
    val sortOrder: Int,
    val mediaKind: String,
    val mimeType: String?,
    val fileSizeBytes: Long,
    val naturalWidth: Int,
    val naturalHeight: Int,
    val durationMs: Long,
    val trimStartMs: Long,
    val trimEndMs: Long,
    val autoTrimmed: Boolean,
    val originalStorageKey: String?,
    val processedMediaKey: String?,
    val hlsPlaylistKey: String?,
    val qualitiesJson: String,
    val thumbnailKey: String?,
    val manualThumbnailKey: String?,
    val coverFrameMs: Long,
    val extractedAudioTrackId: UUID?,
    val captionVttKey: String?,
    val transcriptText: String,
    val sha256Hex: String?,
    val processingState: String
)

data class DuplicateMatchView(
    val matchId: UUID,
    val originalPostId: UUID,
    val originalOwnerUserId: UUID,
    val originalOwnerDisplayName: String,
    val originalOwnerUsername: String,
    val originalOwnerAvatarKey: String?,
    val originalPreviewThumbKey: String?,
    val originalPreviewVideoKey: String?,
    val originalMediaKind: String,
    val matchType: String,
    val matchedFrames: Int,
    val similarityRatio: Double,
    val resolution: String
)

data class PostOwnerStatusRecord(
    val postId: UUID,
    val ownerUserId: UUID,
    val postKind: String,
    val caption: String,
    val backgroundId: String?,
    val fontId: String,
    val visibility: String,
    val allowComments: Boolean,
    val commentAudience: String,
    val allowDownloads: Boolean,
    val aiLabeledByOwner: Boolean,
    val aiDetected: Boolean,
    val publishState: String,
    val processingStage: String,
    val processingProgress: Int,
    val attributedToPostId: UUID?,
    val attributedToUserId: UUID?,
    val attributedOwnerName: String?,
    val attributedOwnerUsername: String?,
    val attributedOwnerAvatarKey: String?,
    val musicTrackId: String?,
    val musicTitle: String?,
    val musicArtist: String?,
    val musicPreviewUrl: String?,
    val musicArtworkUrl: String?,
    val media: List<PostMediaRecord>,
    val duplicateMatch: DuplicateMatchView?,
    val createdAtEpochMs: Long
)

data class AudioTrackRecord(
    val id: UUID,
    val ownerUserId: UUID?,
    val sourcePostId: UUID?,
    val title: String,
    val artist: String,
    val storageKey: String?,
    val previewUrl: String?,
    val artworkUrl: String?,
    val durationMs: Long,
    val isOriginalSound: Boolean,
    val usageCount: Long
)

data class FriendMentionRecord(
    val userId: UUID,
    val displayName: String,
    val username: String,
    val avatarKey: String?,
    val isVerified: Boolean
)

data class PostJobRecord(
    val id: UUID,
    val postId: UUID,
    val stage: String,
    val attempts: Int,
    val maxAttempts: Int
)

class PostDatabase(private val authDb: AuthDatabase) {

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

    // --- Chunked Upload Sessions ---

    fun createUploadSession(
        ownerId: UUID,
        mediaKind: String,
        mimeType: String,
        totalSizeBytes: Long,
        chunkSizeBytes: Int,
        totalChunks: Int,
        expectedSha256: String?
    ): PostUploadSessionRecord = withUserRls(ownerId) { conn ->
        val id = UUID.randomUUID()
        val expiresAt = Timestamp.from(Instant.now().plus(6, ChronoUnit.HOURS))
        conn.prepareStatement(
            """
            INSERT INTO post_upload_sessions (
                id, owner_user_id, media_kind, mime_type, total_size_bytes,
                chunk_size_bytes, total_chunks, expected_sha256, status, expires_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'UPLOADING', ?)
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, id)
            ps.setObject(2, ownerId)
            ps.setString(3, mediaKind)
            ps.setString(4, mimeType)
            ps.setLong(5, totalSizeBytes)
            ps.setInt(6, chunkSizeBytes)
            ps.setInt(7, totalChunks)
            if (expectedSha256.isNullOrBlank()) ps.setNull(8, Types.CHAR) else ps.setString(8, expectedSha256.lowercase(Locale.US))
            ps.setTimestamp(9, expiresAt)
            ps.executeUpdate()
        }
        PostUploadSessionRecord(id, ownerId, mediaKind, mimeType, totalSizeBytes, chunkSizeBytes, totalChunks, expectedSha256, null, "UPLOADING")
    }

    fun getUploadSessionForOwner(ownerId: UUID, uploadId: UUID): PostUploadSessionRecord? = withUserRls(ownerId) { conn ->
        val session = conn.prepareStatement(
            """
            SELECT id, owner_user_id, media_kind, mime_type, total_size_bytes, chunk_size_bytes,
                   total_chunks, expected_sha256, storage_key, status
            FROM post_upload_sessions
            WHERE id = ? AND owner_user_id = ?
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, uploadId)
            ps.setObject(2, ownerId)
            ps.executeQuery().use { rs ->
                if (!rs.next()) return@withUserRls null
                PostUploadSessionRecord(
                    id = rs.getObject("id", UUID::class.java),
                    ownerUserId = rs.getObject("owner_user_id", UUID::class.java),
                    mediaKind = rs.getString("media_kind"),
                    mimeType = rs.getString("mime_type"),
                    totalSizeBytes = rs.getLong("total_size_bytes"),
                    chunkSizeBytes = rs.getInt("chunk_size_bytes"),
                    totalChunks = rs.getInt("total_chunks"),
                    expectedSha256 = rs.getString("expected_sha256")?.trim(),
                    storageKey = rs.getString("storage_key"),
                    status = rs.getString("status")
                )
            }
        }
        val indices = mutableListOf<Int>()
        val keys = mutableListOf<String>()
        conn.prepareStatement(
            "SELECT chunk_index, temp_key FROM post_upload_chunks WHERE upload_id = ? ORDER BY chunk_index ASC"
        ).use { ps ->
            ps.setObject(1, uploadId)
            ps.executeQuery().use { rs ->
                while (rs.next()) {
                    indices.add(rs.getInt("chunk_index"))
                    keys.add(rs.getString("temp_key"))
                }
            }
        }
        session.copy(uploadedChunkIndices = indices, chunkKeysInOrder = keys)
    }

    fun recordUploadChunk(
        ownerId: UUID,
        uploadId: UUID,
        chunkIndex: Int,
        sizeBytes: Int,
        sha256Hex: String,
        tempKey: String
    ) = withUserRls(ownerId) { conn ->
        conn.prepareStatement(
            """
            INSERT INTO post_upload_chunks (upload_id, chunk_index, size_bytes, sha256_hex, temp_key)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT (upload_id, chunk_index) DO UPDATE
            SET size_bytes = EXCLUDED.size_bytes,
                sha256_hex = EXCLUDED.sha256_hex,
                temp_key = EXCLUDED.temp_key,
                uploaded_at = NOW()
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, uploadId)
            ps.setInt(2, chunkIndex)
            ps.setInt(3, sizeBytes)
            ps.setString(4, sha256Hex.lowercase(Locale.US))
            ps.setString(5, tempKey)
            ps.executeUpdate()
        }
    }

    fun markUploadCompleted(ownerId: UUID, uploadId: UUID, storageKey: String) = withUserRls(ownerId) { conn ->
        conn.prepareStatement(
            """
            UPDATE post_upload_sessions
            SET status = 'COMPLETED', storage_key = ?, completed_at = NOW()
            WHERE id = ? AND owner_user_id = ?
            """.trimIndent()
        ).use { ps ->
            ps.setString(1, storageKey)
            ps.setObject(2, uploadId)
            ps.setObject(3, ownerId)
            ps.executeUpdate()
        }
    }

    // --- Post Creation & Status ---

    fun createPost(
        ownerId: UUID,
        postKind: String,
        caption: String,
        backgroundId: String?,
        fontId: String,
        visibility: String,
        allowComments: Boolean,
        commentAudience: String,
        allowDownloads: Boolean,
        aiLabeledByOwner: Boolean,
        musicTrackId: String?,
        musicTitle: String?,
        musicArtist: String?,
        musicPreviewUrl: String?,
        musicArtworkUrl: String?,
        musicSource: String?,
        mediaInputs: List<PostMediaInput>,
        initialProfanityHits: List<String>,
        mentionUsernames: List<String>
    ): UUID = withServiceTx { conn ->
        val postId = UUID.randomUUID()
        conn.prepareStatement(
            """
            INSERT INTO posts (
                id, owner_user_id, post_kind, caption, background_id, font_id,
                visibility, allow_comments, comment_audience, allow_downloads,
                ai_labeled_by_owner, music_track_id, music_title, music_artist,
                music_preview_url, music_artwork_url, music_source,
                publish_state, moderation_state, processing_stage, processing_progress
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PROCESSING', 'PENDING', 'QUEUED', 10)
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, postId)
            ps.setObject(2, ownerId)
            ps.setString(3, postKind)
            ps.setString(4, caption)
            if (backgroundId == null) ps.setNull(5, Types.VARCHAR) else ps.setString(5, backgroundId)
            ps.setString(6, fontId)
            ps.setString(7, visibility)
            ps.setBoolean(8, allowComments)
            ps.setString(9, commentAudience)
            ps.setBoolean(10, allowDownloads)
            ps.setBoolean(11, aiLabeledByOwner)
            if (musicTrackId == null) ps.setNull(12, Types.VARCHAR) else ps.setString(12, musicTrackId)
            if (musicTitle == null) ps.setNull(13, Types.VARCHAR) else ps.setString(13, musicTitle.take(120))
            if (musicArtist == null) ps.setNull(14, Types.VARCHAR) else ps.setString(14, musicArtist.take(120))
            if (musicPreviewUrl == null) ps.setNull(15, Types.VARCHAR) else ps.setString(15, musicPreviewUrl.take(1000))
            if (musicArtworkUrl == null) ps.setNull(16, Types.VARCHAR) else ps.setString(16, musicArtworkUrl.take(1000))
            if (musicSource == null) ps.setNull(17, Types.VARCHAR) else ps.setString(17, musicSource)
            ps.executeUpdate()
        }

        mediaInputs.forEachIndexed { idx, m ->
            conn.prepareStatement(
                """
                INSERT INTO post_media (
                    id, post_id, owner_user_id, sort_order, media_kind, mime_type,
                    file_size_bytes, natural_width, natural_height, duration_ms,
                    trim_start_ms, trim_end_ms, auto_trimmed, original_storage_key,
                    manual_thumbnail_key, thumbnail_key, cover_frame_ms, processing_state
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'QUEUED')
                """.trimIndent()
            ).use { ps ->
                ps.setObject(1, UUID.randomUUID())
                ps.setObject(2, postId)
                ps.setObject(3, ownerId)
                ps.setInt(4, idx)
                ps.setString(5, m.mediaKind)
                if (m.mimeType == null) ps.setNull(6, Types.VARCHAR) else ps.setString(6, m.mimeType)
                ps.setLong(7, m.fileSizeBytes)
                ps.setInt(8, m.naturalWidth)
                ps.setInt(9, m.naturalHeight)
                ps.setLong(10, m.durationMs)
                ps.setLong(11, m.trimStartMs)
                ps.setLong(12, m.trimEndMs)
                ps.setBoolean(13, m.autoTrimmed)
                ps.setString(14, m.originalStorageKey)
                if (m.manualThumbnailKey == null) ps.setNull(15, Types.VARCHAR) else ps.setString(15, m.manualThumbnailKey)
                if (m.manualThumbnailKey == null) ps.setNull(16, Types.VARCHAR) else ps.setString(16, m.manualThumbnailKey)
                ps.setLong(17, m.coverFrameMs)
                ps.executeUpdate()
            }
        }

        // Increment usage count for reused Telefam extracted audio tracks.
        if (musicSource == "TELEFAM_AUDIO" && !musicTrackId.isNullOrBlank()) {
            runCatching { UUID.fromString(musicTrackId) }.getOrNull()?.let { trackUuid ->
                conn.prepareStatement(
                    "UPDATE post_audio_tracks SET usage_count = usage_count + 1 WHERE id = ?"
                ).use { ps ->
                    ps.setObject(1, trackUuid)
                    ps.executeUpdate()
                }
            }
        }

        // Resolve & record @mentions.
        if (mentionUsernames.isNotEmpty()) {
            conn.prepareStatement(
                """
                INSERT INTO post_mentions (post_id, mentioned_user_id)
                SELECT ?, u.id FROM users u
                WHERE LOWER(u.username) = ANY(?)
                  AND u.id <> ?
                ON CONFLICT DO NOTHING
                """.trimIndent()
            ).use { ps ->
                ps.setObject(1, postId)
                ps.setArray(2, conn.createArrayOf("varchar", mentionUsernames.toTypedArray()))
                ps.setObject(3, ownerId)
                ps.executeUpdate()
            }
        }

        // Initial hashtag/caption topics (worker enriches with transcript & audio later).
        val initialTopics = PostContentExtractor.extractTopics(caption, musicTitle = musicTitle, musicArtist = musicArtist)
        upsertTopics(conn, postId, initialTopics)

        if (initialProfanityHits.isNotEmpty()) {
            val hitsJson = initialProfanityHits.joinToString(",", "[", "]") { "\"$it\"" }
            conn.prepareStatement(
                """
                INSERT INTO post_moderation_events (id, post_id, provider, status, flagged, profanity_hits_json, details_json)
                VALUES (?, ?, 'profanity_filter', 'FILTERED', true, ?, '{"source":"create_post"}')
                """.trimIndent()
            ).use { ps ->
                ps.setObject(1, UUID.randomUUID())
                ps.setObject(2, postId)
                ps.setString(3, hitsJson)
                ps.executeUpdate()
            }
        }

        // Enqueue durable background processing job.
        conn.prepareStatement(
            """
            INSERT INTO post_processing_jobs (id, idempotency_key, post_id, status, stage)
            VALUES (?, ?, ?, 'QUEUED', 'QUEUED')
            ON CONFLICT (idempotency_key) DO NOTHING
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, UUID.randomUUID())
            ps.setString(2, "post:$postId:v1")
            ps.setObject(3, postId)
            ps.executeUpdate()
        }

        postId
    }

    fun getPostStatusForOwner(ownerId: UUID, postId: UUID): PostOwnerStatusRecord? = withServiceTx { conn ->
        val row = conn.prepareStatement(
            """
            SELECT p.id, p.owner_user_id, p.post_kind, p.caption, p.background_id, p.font_id,
                   p.visibility, p.allow_comments, p.comment_audience, p.allow_downloads,
                   p.ai_labeled_by_owner, p.ai_detected, p.publish_state, p.processing_stage,
                   p.processing_progress, p.attributed_to_post_id, p.attributed_to_user_id,
                   au.display_name AS attr_name, au.username AS attr_username, au.avatar_key AS attr_avatar,
                   p.music_track_id, p.music_title, p.music_artist, p.music_preview_url, p.music_artwork_url,
                   p.created_at
            FROM posts p
            LEFT JOIN users au ON au.id = p.attributed_to_user_id
            WHERE p.id = ? AND p.owner_user_id = ? AND p.deleted_at IS NULL
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, postId)
            ps.setObject(2, ownerId)
            ps.executeQuery().use { rs ->
                if (!rs.next()) return@withServiceTx null
                PostOwnerStatusRecord(
                    postId = rs.getObject("id", UUID::class.java),
                    ownerUserId = rs.getObject("owner_user_id", UUID::class.java),
                    postKind = rs.getString("post_kind"),
                    caption = rs.getString("caption"),
                    backgroundId = rs.getString("background_id"),
                    fontId = rs.getString("font_id"),
                    visibility = rs.getString("visibility"),
                    allowComments = rs.getBoolean("allow_comments"),
                    commentAudience = rs.getString("comment_audience"),
                    allowDownloads = rs.getBoolean("allow_downloads"),
                    aiLabeledByOwner = rs.getBoolean("ai_labeled_by_owner"),
                    aiDetected = rs.getBoolean("ai_detected"),
                    publishState = rs.getString("publish_state"),
                    processingStage = rs.getString("processing_stage"),
                    processingProgress = rs.getInt("processing_progress"),
                    attributedToPostId = rs.getObject("attributed_to_post_id", UUID::class.java),
                    attributedToUserId = rs.getObject("attributed_to_user_id", UUID::class.java),
                    attributedOwnerName = rs.getString("attr_name"),
                    attributedOwnerUsername = rs.getString("attr_username"),
                    attributedOwnerAvatarKey = rs.getString("attr_avatar"),
                    musicTrackId = rs.getString("music_track_id"),
                    musicTitle = rs.getString("music_title"),
                    musicArtist = rs.getString("music_artist"),
                    musicPreviewUrl = rs.getString("music_preview_url"),
                    musicArtworkUrl = rs.getString("music_artwork_url"),
                    media = emptyList(),
                    duplicateMatch = null,
                    createdAtEpochMs = rs.getTimestamp("created_at").time
                )
            }
        }
        val media = loadMediaForPost(conn, postId)
        val dup = loadPendingDuplicate(conn, postId)
        row.copy(media = media, duplicateMatch = dup)
    }

    fun resolveDuplicateMatch(
        ownerId: UUID,
        postId: UUID,
        action: String, // REMOVE, APPEAL, POST_ANYWAY
        appealReason: String
    ): PostOwnerStatusRecord? {
        withServiceTx { conn ->
            val match = loadPendingDuplicate(conn, postId) ?: return@withServiceTx
            // Ensure caller owns the post.
            val isOwner = conn.prepareStatement(
                "SELECT 1 FROM posts WHERE id = ? AND owner_user_id = ? AND deleted_at IS NULL"
            ).use { ps ->
                ps.setObject(1, postId)
                ps.setObject(2, ownerId)
                ps.executeQuery().use { it.next() }
            }
            if (!isOwner) return@withServiceTx

            when (action.uppercase(Locale.US)) {
                "REMOVE" -> {
                    conn.prepareStatement(
                        "UPDATE post_duplicate_matches SET resolution = 'REMOVED', resolved_at = NOW() WHERE id = ?"
                    ).use { it.setObject(1, match.matchId); it.executeUpdate() }
                    conn.prepareStatement(
                        "UPDATE posts SET publish_state = 'REMOVED', deleted_at = NOW(), updated_at = NOW() WHERE id = ?"
                    ).use { it.setObject(1, postId); it.executeUpdate() }
                }
                "APPEAL" -> {
                    conn.prepareStatement(
                        "UPDATE post_duplicate_matches SET resolution = 'APPEALED', resolved_at = NOW() WHERE id = ?"
                    ).use { it.setObject(1, match.matchId); it.executeUpdate() }
                    conn.prepareStatement(
                        """
                        INSERT INTO post_duplicate_appeals (id, post_id, match_id, appellant_user_id, reason, status)
                        VALUES (?, ?, ?, ?, ?, 'PENDING')
                        """.trimIndent()
                    ).use { ps ->
                        ps.setObject(1, UUID.randomUUID())
                        ps.setObject(2, postId)
                        ps.setObject(3, match.matchId)
                        ps.setObject(4, ownerId)
                        ps.setString(5, appealReason.take(500))
                        ps.executeUpdate()
                    }
                    // Publish with attribution pending dispute outcome so user is never blocked.
                    conn.prepareStatement(
                        """
                        UPDATE posts
                        SET publish_state = 'PUBLISHED',
                            processing_stage = 'PUBLISHED',
                            processing_progress = 100,
                            attributed_to_post_id = ?,
                            attributed_to_user_id = ?,
                            updated_at = NOW()
                        WHERE id = ?
                        """.trimIndent()
                    ).use { ps ->
                        ps.setObject(1, match.originalPostId)
                        ps.setObject(2, match.originalOwnerUserId)
                        ps.setObject(3, postId)
                        ps.executeUpdate()
                    }
                }
                "POST_ANYWAY" -> {
                    conn.prepareStatement(
                        "UPDATE post_duplicate_matches SET resolution = 'POST_ANYWAY', resolved_at = NOW() WHERE id = ?"
                    ).use { it.setObject(1, match.matchId); it.executeUpdate() }
                    conn.prepareStatement(
                        """
                        UPDATE posts
                        SET publish_state = 'PUBLISHED',
                            processing_stage = 'PUBLISHED',
                            processing_progress = 100,
                            attributed_to_post_id = ?,
                            attributed_to_user_id = ?,
                            updated_at = NOW()
                        WHERE id = ?
                        """.trimIndent()
                    ).use { ps ->
                        ps.setObject(1, match.originalPostId)
                        ps.setObject(2, match.originalOwnerUserId)
                        ps.setObject(3, postId)
                        ps.executeUpdate()
                    }
                }
            }
        }
        return getPostStatusForOwner(ownerId, postId)
    }

    // --- Audio Library, Friends Mention Search & Topics ---

    fun searchAudioTracks(query: String, limit: Int = 20): List<AudioTrackRecord> = withServiceTx { conn ->
        val pattern = "%${query.trim().lowercase(Locale.US)}%"
        conn.prepareStatement(
            """
            SELECT id, owner_user_id, source_post_id, title, artist, storage_key,
                   preview_url, artwork_url, duration_ms, is_original_sound, usage_count
            FROM post_audio_tracks
            WHERE (? = '%%' OR LOWER(title) LIKE ? OR LOWER(artist) LIKE ?)
            ORDER BY usage_count DESC, created_at DESC
            LIMIT ?
            """.trimIndent()
        ).use { ps ->
            ps.setString(1, pattern)
            ps.setString(2, pattern)
            ps.setString(3, pattern)
            ps.setInt(4, limit.coerceIn(1, 40))
            ps.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) {
                        add(
                            AudioTrackRecord(
                                id = rs.getObject("id", UUID::class.java),
                                ownerUserId = rs.getObject("owner_user_id", UUID::class.java),
                                sourcePostId = rs.getObject("source_post_id", UUID::class.java),
                                title = rs.getString("title"),
                                artist = rs.getString("artist"),
                                storageKey = rs.getString("storage_key"),
                                previewUrl = rs.getString("preview_url"),
                                artworkUrl = rs.getString("artwork_url"),
                                durationMs = rs.getLong("duration_ms"),
                                isOriginalSound = rs.getBoolean("is_original_sound"),
                                usageCount = rs.getLong("usage_count")
                            )
                        )
                    }
                }
            }
        }
    }

    fun searchFriendsForMention(viewerId: UUID, query: String, limit: Int = 20): List<FriendMentionRecord> = withServiceTx { conn ->
        val pattern = "%${query.trim().lowercase(Locale.US).removePrefix("@")}%"
        conn.prepareStatement(
            """
            SELECT u.id, u.display_name, u.username, u.avatar_key, u.is_verified
            FROM users u
            JOIN user_follows f1 ON f1.follower_id = ? AND f1.followee_id = u.id
            JOIN user_follows f2 ON f2.follower_id = u.id AND f2.followee_id = ?
            WHERE u.id <> ?
              AND (? = '%%' OR LOWER(u.username) LIKE ? OR LOWER(u.display_name) LIKE ?)
            ORDER BY u.display_name ASC
            LIMIT ?
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, viewerId)
            ps.setObject(2, viewerId)
            ps.setObject(3, viewerId)
            ps.setString(4, pattern)
            ps.setString(5, pattern)
            ps.setString(6, pattern)
            ps.setInt(7, limit.coerceIn(1, 30))
            ps.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) {
                        add(
                            FriendMentionRecord(
                                userId = rs.getObject("id", UUID::class.java),
                                displayName = rs.getString("display_name").orEmpty(),
                                username = rs.getString("username").orEmpty(),
                                avatarKey = rs.getString("avatar_key"),
                                isVerified = rs.getBoolean("is_verified")
                            )
                        )
                    }
                }
            }
        }
    }

    fun getTrendingTopics(limit: Int = 20): List<Pair<String, Long>> = withServiceTx { conn ->
        conn.prepareStatement(
            """
            SELECT pt.topic, COUNT(*)::bigint AS cnt
            FROM post_topics pt
            JOIN posts p ON p.id = pt.post_id
            WHERE p.deleted_at IS NULL AND p.publish_state = 'PUBLISHED' AND p.visibility = 'PUBLIC'
              AND pt.created_at >= NOW() - INTERVAL '14 days'
            GROUP BY pt.topic
            ORDER BY cnt DESC, pt.topic ASC
            LIMIT ?
            """.trimIndent()
        ).use { ps ->
            ps.setInt(1, limit.coerceIn(1, 50))
            ps.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) add(rs.getString("topic") to rs.getLong("cnt"))
                }
            }
        }
    }

    // --- Durable Worker Operations ---

    fun claimNextJob(workerId: String): PostJobRecord? = withServiceTx { conn ->
        val claimed = conn.prepareStatement(
            """
            SELECT id, post_id, stage, attempts, max_attempts
            FROM post_processing_jobs
            WHERE status = 'QUEUED' AND next_run_at <= NOW()
            ORDER BY created_at ASC
            LIMIT 1
            FOR UPDATE SKIP LOCKED
            """.trimIndent()
        ).use { ps ->
            ps.executeQuery().use { rs ->
                if (!rs.next()) return@withServiceTx null
                PostJobRecord(
                    id = rs.getObject("id", UUID::class.java),
                    postId = rs.getObject("post_id", UUID::class.java),
                    stage = rs.getString("stage"),
                    attempts = rs.getInt("attempts") + 1,
                    maxAttempts = rs.getInt("max_attempts")
                )
            }
        }
        conn.prepareStatement(
            """
            UPDATE post_processing_jobs
            SET status = 'RUNNING', attempts = ?, worker_id = ?, updated_at = NOW()
            WHERE id = ?
            """.trimIndent()
        ).use { ps ->
            ps.setInt(1, claimed.attempts)
            ps.setString(2, workerId)
            ps.setObject(3, claimed.id)
            ps.executeUpdate()
        }
        claimed
    }

    fun getPostForWorker(postId: UUID): PostOwnerStatusRecord? = withServiceTx { conn ->
        val row = conn.prepareStatement(
            """
            SELECT p.id, p.owner_user_id, p.post_kind, p.caption, p.background_id, p.font_id,
                   p.visibility, p.allow_comments, p.comment_audience, p.allow_downloads,
                   p.ai_labeled_by_owner, p.ai_detected, p.publish_state, p.processing_stage,
                   p.processing_progress, p.attributed_to_post_id, p.attributed_to_user_id,
                   p.music_track_id, p.music_title, p.music_artist, p.music_preview_url, p.music_artwork_url,
                   p.created_at
            FROM posts p
            WHERE p.id = ? AND p.deleted_at IS NULL
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, postId)
            ps.executeQuery().use { rs ->
                if (!rs.next()) return@withServiceTx null
                PostOwnerStatusRecord(
                    postId = rs.getObject("id", UUID::class.java),
                    ownerUserId = rs.getObject("owner_user_id", UUID::class.java),
                    postKind = rs.getString("post_kind"),
                    caption = rs.getString("caption"),
                    backgroundId = rs.getString("background_id"),
                    fontId = rs.getString("font_id"),
                    visibility = rs.getString("visibility"),
                    allowComments = rs.getBoolean("allow_comments"),
                    commentAudience = rs.getString("comment_audience"),
                    allowDownloads = rs.getBoolean("allow_downloads"),
                    aiLabeledByOwner = rs.getBoolean("ai_labeled_by_owner"),
                    aiDetected = rs.getBoolean("ai_detected"),
                    publishState = rs.getString("publish_state"),
                    processingStage = rs.getString("processing_stage"),
                    processingProgress = rs.getInt("processing_progress"),
                    attributedToPostId = rs.getObject("attributed_to_post_id", UUID::class.java),
                    attributedToUserId = rs.getObject("attributed_to_user_id", UUID::class.java),
                    attributedOwnerName = null,
                    attributedOwnerUsername = null,
                    attributedOwnerAvatarKey = null,
                    musicTrackId = rs.getString("music_track_id"),
                    musicTitle = rs.getString("music_title"),
                    musicArtist = rs.getString("music_artist"),
                    musicPreviewUrl = rs.getString("music_preview_url"),
                    musicArtworkUrl = rs.getString("music_artwork_url"),
                    media = emptyList(),
                    duplicateMatch = null,
                    createdAtEpochMs = rs.getTimestamp("created_at").time
                )
            }
        }
        row.copy(media = loadMediaForPost(conn, postId))
    }

    fun markJobStage(jobId: UUID, postId: UUID, stage: String, progress: Int) = withServiceTx { conn ->
        conn.prepareStatement(
            "UPDATE post_processing_jobs SET stage = ?, updated_at = NOW() WHERE id = ?"
        ).use { ps ->
            ps.setString(1, stage)
            ps.setObject(2, jobId)
            ps.executeUpdate()
        }
        conn.prepareStatement(
            "UPDATE posts SET processing_stage = ?, processing_progress = ?, updated_at = NOW() WHERE id = ?"
        ).use { ps ->
            ps.setString(1, stage)
            ps.setInt(2, progress.coerceIn(0, 100))
            ps.setObject(3, postId)
            ps.executeUpdate()
        }
    }

    fun updateMediaOutputs(
        mediaId: UUID,
        processedKey: String?,
        hlsKey: String?,
        qualitiesJson: String,
        thumbKey: String?,
        captionVttKey: String?,
        transcriptText: String,
        extractedAudioTrackId: UUID?,
        sha256Hex: String?,
        width: Int,
        height: Int,
        durationMs: Long,
        state: String
    ) = withServiceTx { conn ->
        conn.prepareStatement(
            """
            UPDATE post_media
            SET processed_media_key = COALESCE(?, processed_media_key),
                hls_playlist_key = COALESCE(?, hls_playlist_key),
                qualities_json = ?,
                thumbnail_key = COALESCE(manual_thumbnail_key, ?, thumbnail_key),
                caption_vtt_key = COALESCE(?, caption_vtt_key),
                transcript_text = ?,
                extracted_audio_track_id = COALESCE(?, extracted_audio_track_id),
                sha256_hex = COALESCE(?, sha256_hex),
                natural_width = CASE WHEN ? > 0 THEN ? ELSE natural_width END,
                natural_height = CASE WHEN ? > 0 THEN ? ELSE natural_height END,
                duration_ms = CASE WHEN ? > 0 THEN ? ELSE duration_ms END,
                processing_state = ?
            WHERE id = ?
            """.trimIndent()
        ).use { ps ->
            if (processedKey == null) ps.setNull(1, Types.VARCHAR) else ps.setString(1, processedKey)
            if (hlsKey == null) ps.setNull(2, Types.VARCHAR) else ps.setString(2, hlsKey)
            ps.setString(3, qualitiesJson)
            if (thumbKey == null) ps.setNull(4, Types.VARCHAR) else ps.setString(4, thumbKey)
            if (captionVttKey == null) ps.setNull(5, Types.VARCHAR) else ps.setString(5, captionVttKey)
            ps.setString(6, transcriptText.take(12_000))
            if (extractedAudioTrackId == null) ps.setNull(7, Types.OTHER) else ps.setObject(7, extractedAudioTrackId)
            if (sha256Hex == null) ps.setNull(8, Types.CHAR) else ps.setString(8, sha256Hex)
            ps.setInt(9, width); ps.setInt(10, width)
            ps.setInt(11, height); ps.setInt(12, height)
            ps.setLong(13, durationMs); ps.setLong(14, durationMs)
            ps.setString(15, state)
            ps.setObject(16, mediaId)
            ps.executeUpdate()
        }
    }

    fun updateMediaThumbnail(mediaId: UUID, thumbKey: String) = withServiceTx { conn ->
        conn.prepareStatement(
            "UPDATE post_media SET thumbnail_key = COALESCE(manual_thumbnail_key, ?) WHERE id = ?"
        ).use { ps ->
            ps.setString(1, thumbKey)
            ps.setObject(2, mediaId)
            ps.executeUpdate()
        }
    }

    fun insertExtractedAudioTrack(
        ownerId: UUID,
        sourcePostId: UUID,
        artistDisplayName: String,
        storageKey: String,
        durationMs: Long
    ): UUID = withServiceTx { conn ->
        val id = UUID.randomUUID()
        conn.prepareStatement(
            """
            INSERT INTO post_audio_tracks (id, owner_user_id, source_post_id, title, artist, storage_key, duration_ms, is_original_sound)
            VALUES (?, ?, ?, ?, ?, ?, ?, true)
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, id)
            ps.setObject(2, ownerId)
            ps.setObject(3, sourcePostId)
            ps.setString(4, "Original sound")
            ps.setString(5, artistDisplayName.ifBlank { "Telefam Creator" }.take(120))
            ps.setString(6, storageKey)
            ps.setLong(7, durationMs.coerceAtLeast(0L))
            ps.executeUpdate()
        }
        id
    }

    fun getUserDisplayName(userId: UUID): String = withServiceTx { conn ->
        conn.prepareStatement("SELECT display_name FROM users WHERE id = ?").use { ps ->
            ps.setObject(1, userId)
            ps.executeQuery().use { rs ->
                if (rs.next()) rs.getString("display_name").orEmpty() else ""
            }
        }
    }

    fun recordFingerprintsAndFindDuplicate(
        postId: UUID,
        mediaId: UUID,
        ownerId: UUID,
        isVideo: Boolean,
        frames: List<Triple<Int, Long, String>>, // (frameIndex, tsMs, dHashHex)
        sha256Hex: String?
    ): DuplicateMatchView? = withServiceTx { conn ->
        // Persist fingerprints first.
        val queryBits = mutableListOf<Long>()
        frames.forEachIndexed { idx, (frameIdx, tsMs, dhashHex) ->
            val bits = PostFingerprintMatcher.dHashHexToLong(dhashHex) ?: return@forEachIndexed
            queryBits.add(bits)
            conn.prepareStatement(
                """
                INSERT INTO post_media_fingerprints (id, post_id, post_media_id, owner_user_id, frame_index, frame_ts_ms, sha256_hex, dhash_hex, dhash_bits)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { ps ->
                ps.setObject(1, UUID.randomUUID())
                ps.setObject(2, postId)
                ps.setObject(3, mediaId)
                ps.setObject(4, ownerId)
                ps.setInt(5, frameIdx)
                ps.setLong(6, tsMs)
                if (idx == 0 && !sha256Hex.isNullOrBlank()) ps.setString(7, sha256Hex) else ps.setNull(7, Types.CHAR)
                ps.setString(8, dhashHex.lowercase(Locale.US))
                ps.setLong(9, bits)
                ps.executeUpdate()
            }
        }

        // Gather candidate posts from OTHER owners:
        // 1) exact SHA-256 match, or
        // 2) recent/matching perceptual dHash candidates.
        val candidatePostIds = linkedSetOf<UUID>()
        if (!sha256Hex.isNullOrBlank()) {
            conn.prepareStatement(
                """
                SELECT DISTINCT f.post_id
                FROM post_media_fingerprints f
                JOIN posts p ON p.id = f.post_id
                WHERE f.sha256_hex = ? AND f.owner_user_id <> ?
                  AND p.deleted_at IS NULL AND p.publish_state = 'PUBLISHED'
                LIMIT 5
                """.trimIndent()
            ).use { ps ->
                ps.setString(1, sha256Hex)
                ps.setObject(2, ownerId)
                ps.executeQuery().use { rs ->
                    while (rs.next()) candidatePostIds.add(rs.getObject("post_id", UUID::class.java))
                }
            }
        }

        if (candidatePostIds.size < 5 && queryBits.isNotEmpty()) {
            conn.prepareStatement(
                """
                SELECT DISTINCT f.post_id
                FROM post_media_fingerprints f
                JOIN posts p ON p.id = f.post_id
                WHERE f.owner_user_id <> ?
                  AND p.deleted_at IS NULL AND p.publish_state = 'PUBLISHED'
                  AND (f.dhash_bits = ANY(?) OR f.created_at >= NOW() - INTERVAL '30 days')
                LIMIT 40
                """.trimIndent()
            ).use { ps ->
                ps.setObject(1, ownerId)
                ps.setArray(2, conn.createArrayOf("int8", queryBits.toTypedArray()))
                ps.executeQuery().use { rs ->
                    while (rs.next()) candidatePostIds.add(rs.getObject("post_id", UUID::class.java))
                }
            }
        }

        var bestCandidate: UUID? = null
        var bestEval: DuplicateEvaluation? = null

        for (candId in candidatePostIds) {
            val candShas = mutableSetOf<String>()
            val candBits = mutableListOf<Long>()
            conn.prepareStatement(
                "SELECT sha256_hex, dhash_bits FROM post_media_fingerprints WHERE post_id = ?"
            ).use { ps ->
                ps.setObject(1, candId)
                ps.executeQuery().use { rs ->
                    while (rs.next()) {
                        rs.getString("sha256_hex")?.trim()?.takeIf { it.isNotEmpty() }?.let { candShas.add(it) }
                        candBits.add(rs.getLong("dhash_bits"))
                    }
                }
            }
            val eval = PostFingerprintMatcher.evaluateCandidate(
                querySha256 = sha256Hex,
                candidateSha256s = candShas,
                queryFrameBits = queryBits,
                candidateFrameBits = candBits,
                isVideo = isVideo
            )
            if (eval.isMatch && (bestEval == null || eval.similarityRatio > bestEval.similarityRatio)) {
                bestEval = eval
                bestCandidate = candId
            }
        }

        if (bestCandidate != null && bestEval != null) {
            val origOwner = conn.prepareStatement(
                "SELECT owner_user_id FROM posts WHERE id = ?"
            ).use { ps ->
                ps.setObject(1, bestCandidate)
                ps.executeQuery().use { if (it.next()) it.getObject("owner_user_id", UUID::class.java) else null }
            } ?: return@withServiceTx null

            val matchId = UUID.randomUUID()
            conn.prepareStatement(
                """
                INSERT INTO post_duplicate_matches (
                    id, post_id, original_post_id, original_owner_user_id,
                    match_type, matched_frames, similarity_ratio, resolution
                ) VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING')
                """.trimIndent()
            ).use { ps ->
                ps.setObject(1, matchId)
                ps.setObject(2, postId)
                ps.setObject(3, bestCandidate)
                ps.setObject(4, origOwner)
                ps.setString(5, bestEval.matchType)
                ps.setInt(6, bestEval.matchedFrames)
                ps.setDouble(7, bestEval.similarityRatio)
                ps.executeUpdate()
            }
            return@withServiceTx loadPendingDuplicate(conn, postId)
        }
        null
    }

    fun replacePostTopics(postId: UUID, topics: List<ExtractedTopic>) = withServiceTx { conn ->
        upsertTopics(conn, postId, topics)
    }

    fun recordModerationEvent(
        postId: UUID,
        provider: String,
        model: String?,
        flagged: Boolean,
        aiDetected: Boolean,
        status: String,
        categoriesJson: String,
        detailsJson: String
    ) = withServiceTx { conn ->
        conn.prepareStatement(
            """
            INSERT INTO post_moderation_events (
                id, post_id, provider, model, flagged, ai_source_detected, status, categories_json, details_json
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, UUID.randomUUID())
            ps.setObject(2, postId)
            ps.setString(3, provider)
            if (model == null) ps.setNull(4, Types.VARCHAR) else ps.setString(4, model)
            ps.setBoolean(5, flagged)
            ps.setBoolean(6, aiDetected)
            ps.setString(7, status)
            ps.setString(8, categoriesJson.take(1000))
            ps.setString(9, detailsJson.take(4000))
            ps.executeUpdate()
        }
    }

    fun completeJob(
        jobId: UUID,
        postId: UUID,
        publishState: String,
        moderationState: String,
        aiDetected: Boolean,
        aiSource: String?,
        durationMs: Long
    ) = withServiceTx { conn ->
        conn.prepareStatement(
            """
            UPDATE post_processing_jobs
            SET status = 'COMPLETED', stage = ?, processing_duration_ms = ?, updated_at = NOW()
            WHERE id = ?
            """.trimIndent()
        ).use { ps ->
            ps.setString(1, publishState)
            ps.setLong(2, durationMs)
            ps.setObject(3, jobId)
            ps.executeUpdate()
        }
        conn.prepareStatement(
            """
            UPDATE posts
            SET publish_state = ?,
                moderation_state = ?,
                ai_detected = ?,
                ai_detection_source = COALESCE(?, ai_detection_source),
                processing_stage = ?,
                processing_progress = CASE WHEN ? = 'PUBLISHED' THEN 100 ELSE 90 END,
                updated_at = NOW()
            WHERE id = ?
            """.trimIndent()
        ).use { ps ->
            ps.setString(1, publishState)
            ps.setString(2, moderationState)
            ps.setBoolean(3, aiDetected)
            if (aiSource == null) ps.setNull(4, Types.VARCHAR) else ps.setString(4, aiSource.take(120))
            ps.setString(5, publishState)
            ps.setString(6, publishState)
            ps.setObject(7, postId)
            ps.executeUpdate()
        }
    }

    fun failJob(job: PostJobRecord, error: String, durationMs: Long) = withServiceTx { conn ->
        val exhausted = job.attempts >= job.maxAttempts
        val backoffSec = (5L * (1L shl job.attempts.coerceAtMost(5))).coerceAtMost(120L)
        conn.prepareStatement(
            """
            UPDATE post_processing_jobs
            SET status = ?, last_error = ?, processing_duration_ms = ?,
                next_run_at = NOW() + (? || ' seconds')::interval,
                updated_at = NOW()
            WHERE id = ?
            """.trimIndent()
        ).use { ps ->
            ps.setString(1, if (exhausted) "DEAD_LETTER" else "QUEUED")
            ps.setString(2, error.take(500))
            ps.setLong(3, durationMs)
            ps.setLong(4, backoffSec)
            ps.setObject(5, job.id)
            ps.executeUpdate()
        }
        // Fail-open guarantee: if retries are exhausted, publish post anyway with silent PENDING_REVIEW.
        if (exhausted) {
            conn.prepareStatement(
                """
                UPDATE posts
                SET publish_state = CASE WHEN publish_state = 'PROCESSING' THEN 'PUBLISHED' ELSE publish_state END,
                    moderation_state = 'PENDING_REVIEW',
                    processing_stage = 'PUBLISHED',
                    processing_progress = 100,
                    updated_at = NOW()
                WHERE id = ?
                """.trimIndent()
            ).use { ps ->
                ps.setObject(1, job.postId)
                ps.executeUpdate()
            }
        }
    }

    private fun upsertTopics(conn: Connection, postId: UUID, topics: List<ExtractedTopic>) {
        for (t in topics) {
            conn.prepareStatement(
                """
                INSERT INTO post_topics (post_id, topic, source, weight)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (post_id, topic) DO UPDATE
                SET weight = GREATEST(post_topics.weight, EXCLUDED.weight)
                """.trimIndent()
            ).use { ps ->
                ps.setObject(1, postId)
                ps.setString(2, t.topic.take(48))
                ps.setString(3, t.source)
                ps.setDouble(4, t.weight)
                ps.executeUpdate()
            }
        }
    }

    private fun loadMediaForPost(conn: Connection, postId: UUID): List<PostMediaRecord> =
        conn.prepareStatement(
            """
            SELECT id, post_id, owner_user_id, sort_order, media_kind, mime_type, file_size_bytes,
                   natural_width, natural_height, duration_ms, trim_start_ms, trim_end_ms, auto_trimmed,
                   original_storage_key, processed_media_key, hls_playlist_key, qualities_json,
                   thumbnail_key, manual_thumbnail_key, cover_frame_ms, extracted_audio_track_id,
                   caption_vtt_key, transcript_text, sha256_hex, processing_state
            FROM post_media
            WHERE post_id = ?
            ORDER BY sort_order ASC
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, postId)
            ps.executeQuery().use { rs ->
                buildList {
                    while (rs.next()) {
                        add(
                            PostMediaRecord(
                                id = rs.getObject("id", UUID::class.java),
                                postId = rs.getObject("post_id", UUID::class.java),
                                ownerUserId = rs.getObject("owner_user_id", UUID::class.java),
                                sortOrder = rs.getInt("sort_order"),
                                mediaKind = rs.getString("media_kind"),
                                mimeType = rs.getString("mime_type"),
                                fileSizeBytes = rs.getLong("file_size_bytes"),
                                naturalWidth = rs.getInt("natural_width"),
                                naturalHeight = rs.getInt("natural_height"),
                                durationMs = rs.getLong("duration_ms"),
                                trimStartMs = rs.getLong("trim_start_ms"),
                                trimEndMs = rs.getLong("trim_end_ms"),
                                autoTrimmed = rs.getBoolean("auto_trimmed"),
                                originalStorageKey = rs.getString("original_storage_key"),
                                processedMediaKey = rs.getString("processed_media_key"),
                                hlsPlaylistKey = rs.getString("hls_playlist_key"),
                                qualitiesJson = rs.getString("qualities_json").orEmpty().ifBlank { "[]" },
                                thumbnailKey = rs.getString("thumbnail_key"),
                                manualThumbnailKey = rs.getString("manual_thumbnail_key"),
                                coverFrameMs = rs.getLong("cover_frame_ms"),
                                extractedAudioTrackId = rs.getObject("extracted_audio_track_id", UUID::class.java),
                                captionVttKey = rs.getString("caption_vtt_key"),
                                transcriptText = rs.getString("transcript_text").orEmpty(),
                                sha256Hex = rs.getString("sha256_hex")?.trim(),
                                processingState = rs.getString("processing_state")
                            )
                        )
                    }
                }
            }
        }

    private fun loadPendingDuplicate(conn: Connection, postId: UUID): DuplicateMatchView? =
        conn.prepareStatement(
            """
            SELECT m.id, m.original_post_id, m.original_owner_user_id, m.match_type,
                   m.matched_frames, m.similarity_ratio, m.resolution,
                   u.display_name, u.username, u.avatar_key,
                   pm.thumbnail_key, pm.processed_media_key, pm.media_kind
            FROM post_duplicate_matches m
            JOIN users u ON u.id = m.original_owner_user_id
            LEFT JOIN LATERAL (
                SELECT thumbnail_key, processed_media_key, media_kind
                FROM post_media WHERE post_id = m.original_post_id ORDER BY sort_order ASC LIMIT 1
            ) pm ON true
            WHERE m.post_id = ? AND m.resolution = 'PENDING'
            ORDER BY m.similarity_ratio DESC
            LIMIT 1
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, postId)
            ps.executeQuery().use { rs ->
                if (!rs.next()) return@use null
                DuplicateMatchView(
                    matchId = rs.getObject("id", UUID::class.java),
                    originalPostId = rs.getObject("original_post_id", UUID::class.java),
                    originalOwnerUserId = rs.getObject("original_owner_user_id", UUID::class.java),
                    originalOwnerDisplayName = rs.getString("display_name").orEmpty(),
                    originalOwnerUsername = rs.getString("username").orEmpty(),
                    originalOwnerAvatarKey = rs.getString("avatar_key"),
                    originalPreviewThumbKey = rs.getString("thumbnail_key"),
                    originalPreviewVideoKey = rs.getString("processed_media_key"),
                    originalMediaKind = rs.getString("media_kind") ?: "PHOTO",
                    matchType = rs.getString("match_type"),
                    matchedFrames = rs.getInt("matched_frames"),
                    similarityRatio = rs.getDouble("similarity_ratio"),
                    resolution = rs.getString("resolution")
                )
            }
        }
}
