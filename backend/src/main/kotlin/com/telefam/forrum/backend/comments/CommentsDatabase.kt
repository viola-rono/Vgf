package com.telefam.forrum.backend.comments

import com.telefam.forrum.backend.auth.AuthDatabase
import com.telefam.forrum.backend.posts.PostProfanityFilter
import java.sql.Connection
import java.sql.ResultSet
import java.sql.Timestamp
import java.sql.Types
import java.time.Instant
import java.util.Base64
import java.util.UUID

data class CommentRecord(
    val id: UUID,
    val postId: UUID,
    val authorUserId: UUID,
    val authorDisplayName: String,
    val authorUsername: String,
    val authorAvatarKey: String?,
    val authorIsVerified: Boolean,
    val isFollowingAuthor: Boolean,
    val isPostOwner: Boolean,
    val isCommentOwner: Boolean,
    val parentCommentId: UUID?,
    val rootCommentId: UUID?,
    val depth: Int,
    val body: String,
    val mediaKind: String?,
    val mediaStorageKey: String?,
    val mediaExternalUrl: String?,
    val mediaPreviewUrl: String?,
    val mediaWidth: Int?,
    val mediaHeight: Int?,
    val isPinned: Boolean,
    val likesCount: Long,
    val repliesCount: Long,
    val isLiked: Boolean,
    val isEdited: Boolean,
    val createdAtEpochMs: Long,
    val previewReplies: List<CommentRecord> = emptyList(),
    val hasMoreReplies: Boolean = false,
    val remainingRepliesCount: Long = 0L
)

data class CommentsPageRecord(
    val postId: UUID,
    val postOwnerUserId: UUID,
    val allowComments: Boolean,
    val totalCommentsCount: Long,
    val sortMode: String,
    val items: List<CommentRecord>,
    val nextCursor: String?,
    val hasMore: Boolean
)

data class RepliesPageRecord(
    val rootCommentId: UUID,
    val items: List<CommentRecord>,
    val nextCursor: String?,
    val hasMore: Boolean
)

sealed class CreateCommentResult {
    data class Created(
        val comment: CommentRecord,
        val totalCommentsCount: Long,
        val wasFirstComment: Boolean,
        val duplicateIdempotent: Boolean = false
    ) : CreateCommentResult()

    data object PostNotFoundOrClosed : CreateCommentResult()
    data object ParentNotFound : CreateCommentResult()
    data object Blocked : CreateCommentResult()
    data class SpamRejected(val code: String, val message: String) : CreateCommentResult()
}

data class DeleteCommentResult(
    val deletedCommentId: UUID,
    val postId: UUID,
    val rootCommentId: UUID?,
    val totalDeletedCount: Long,
    val totalCommentsCount: Long
)

sealed class PinCommentResult {
    data class Updated(
        val commentId: UUID,
        val postId: UUID,
        val isPinned: Boolean,
        val unpinnedCommentId: UUID?
    ) : PinCommentResult()

    data class ConflictRequiresConfirmation(
        val existingCommentId: UUID,
        val existingAuthorUsername: String,
        val existingSnippet: String
    ) : PinCommentResult()

    data object Forbidden : PinCommentResult()
    data object NotFound : PinCommentResult()
}

data class CommentLikeResult(
    val commentId: UUID,
    val postId: UUID,
    val isLiked: Boolean,
    val likesCount: Long
)

data class CommentMediaInput(
    val kind: String,
    val storageKey: String? = null,
    val externalUrl: String? = null,
    val previewUrl: String? = null,
    val width: Int? = null,
    val height: Int? = null,
    val safetyReviewStatus: String = "CLEAR",
    val safetyRiskScore: Double = 0.0,
    val safetySignal: String = "ok"
)

class CommentsDatabase(
    private val authDb: AuthDatabase
) {
    private fun setRls(conn: Connection, userId: UUID, authService: Boolean = false) {
        conn.prepareStatement(
            "SELECT set_config('app.auth_service', ?, true), set_config('app.current_user_id', ?, true)"
        ).use { ps ->
            ps.setString(1, if (authService) "true" else "false")
            ps.setString(2, userId.toString())
            ps.execute()
        }
    }

    suspend fun listRootComments(
        viewerId: UUID,
        postId: UUID,
        sortMode: String,
        cursor: String?,
        limit: Int
    ): CommentsPageRecord? = authDb.borrowConnection { conn ->
        setRls(conn, viewerId, authService = true)
        val postMeta = conn.prepareStatement(
            """
            SELECT owner_user_id, allow_comments, comments_count, visibility, publish_state, deleted_at
            FROM posts
            WHERE id = ?
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, postId)
            ps.executeQuery().use { rs ->
                if (!rs.next()) return@use null
                if (rs.getTimestamp("deleted_at") != null || rs.getString("publish_state") != "PUBLISHED") return@use null
                val ownerId = rs.getObject("owner_user_id") as UUID
                if (ownerId != viewerId && isBlockedBetween(conn, viewerId, ownerId)) return@use null
                Triple(ownerId, rs.getBoolean("allow_comments"), rs.getLong("comments_count"))
            }
        } ?: return@borrowConnection null

        val (postOwnerId, allowComments, totalCount) = postMeta
        val clampedLimit = limit.coerceIn(1, CommentsCatalog.MAX_PAGE_SIZE)
        val offset = decodeOffsetCursor(cursor)
        val safeSort = CommentsCatalog.normalizeSortMode(sortMode)

        val orderClause = when (safeSort) {
            "NEWEST" -> "c.is_pinned DESC, c.created_at DESC, c.id DESC"
            "MOST_REPLIES" -> "c.is_pinned DESC, c.replies_count DESC, c.likes_count DESC, c.created_at DESC"
            else -> "c.is_pinned DESC, c.likes_count DESC, c.replies_count DESC, c.created_at DESC"
        }

        val roots = conn.prepareStatement(
            """
            SELECT c.id, c.post_id, c.author_user_id, c.parent_comment_id, c.root_comment_id, c.depth,
                   c.body, c.media_kind, c.media_storage_key, c.media_external_url, c.media_preview_url,
                   c.media_width, c.media_height, c.is_pinned, c.likes_count, c.replies_count,
                   c.is_edited, c.created_at,
                   u.display_name, u.username, u.avatar_key, u.is_verified,
                   EXISTS (
                       SELECT 1 FROM user_follows uf
                       WHERE uf.follower_id = ? AND uf.followee_id = c.author_user_id
                   ) AS is_following,
                   EXISTS (
                       SELECT 1 FROM comment_likes cl
                       WHERE cl.comment_id = c.id AND cl.user_id = ?
                   ) AS is_liked
            FROM post_comments c
            JOIN users u ON u.id = c.author_user_id
            WHERE c.post_id = ?
              AND c.parent_comment_id IS NULL
              AND NOT EXISTS (
                  SELECT 1 FROM user_blocks ub
                  WHERE (ub.blocker_id = ? AND ub.blocked_id = c.author_user_id)
                     OR (ub.blocker_id = c.author_user_id AND ub.blocked_id = ?)
              )
            ORDER BY $orderClause
            LIMIT ? OFFSET ?
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, viewerId)
            ps.setObject(2, viewerId)
            ps.setObject(3, postId)
            ps.setObject(4, viewerId)
            ps.setObject(5, viewerId)
            ps.setInt(6, clampedLimit + 1)
            ps.setInt(7, offset)
            ps.executeQuery().use { rs ->
                val list = mutableListOf<CommentRecord>()
                while (rs.next()) {
                    list.add(readCommentRow(rs, viewerId, postOwnerId))
                }
                list
            }
        }

        val hasMore = roots.size > clampedLimit
        val pageRoots = if (hasMore) roots.take(clampedLimit) else roots

        // Attach 1 preview reply per root comment (matching reference thread UI).
        val enriched = pageRoots.map { root ->
            if (root.repliesCount <= 0L) {
                root
            } else {
                val preview = fetchPreviewReply(conn, viewerId, postOwnerId, root.id)
                val previewList = listOfNotNull(preview)
                val remaining = (root.repliesCount - previewList.size).coerceAtLeast(0L)
                root.copy(
                    previewReplies = previewList,
                    hasMoreReplies = remaining > 0L,
                    remainingRepliesCount = remaining
                )
            }
        }

        val nextCursor = if (hasMore) encodeOffsetCursor(offset + clampedLimit) else null
        CommentsPageRecord(
            postId = postId,
            postOwnerUserId = postOwnerId,
            allowComments = allowComments,
            totalCommentsCount = totalCount,
            sortMode = safeSort,
            items = enriched,
            nextCursor = nextCursor,
            hasMore = hasMore
        )
    }

    suspend fun listReplies(
        viewerId: UUID,
        postId: UUID,
        rootCommentId: UUID,
        cursor: String?,
        limit: Int
    ): RepliesPageRecord? = authDb.borrowConnection { conn ->
        setRls(conn, viewerId, authService = true)
        val postOwnerId = conn.prepareStatement(
            "SELECT owner_user_id FROM posts WHERE id = ? AND deleted_at IS NULL"
        ).use { ps ->
            ps.setObject(1, postId)
            ps.executeQuery().use { rs -> if (rs.next()) rs.getObject("owner_user_id") as UUID else null }
        } ?: return@borrowConnection null

        val clampedLimit = limit.coerceIn(1, CommentsCatalog.MAX_PAGE_SIZE)
        val offset = decodeOffsetCursor(cursor)

        val rows = conn.prepareStatement(
            """
            SELECT c.id, c.post_id, c.author_user_id, c.parent_comment_id, c.root_comment_id, c.depth,
                   c.body, c.media_kind, c.media_storage_key, c.media_external_url, c.media_preview_url,
                   c.media_width, c.media_height, c.is_pinned, c.likes_count, c.replies_count,
                   c.is_edited, c.created_at,
                   u.display_name, u.username, u.avatar_key, u.is_verified,
                   EXISTS (
                       SELECT 1 FROM user_follows uf
                       WHERE uf.follower_id = ? AND uf.followee_id = c.author_user_id
                   ) AS is_following,
                   EXISTS (
                       SELECT 1 FROM comment_likes cl
                       WHERE cl.comment_id = c.id AND cl.user_id = ?
                   ) AS is_liked
            FROM post_comments c
            JOIN users u ON u.id = c.author_user_id
            WHERE c.post_id = ?
              AND c.root_comment_id = ?
              AND NOT EXISTS (
                  SELECT 1 FROM user_blocks ub
                  WHERE (ub.blocker_id = ? AND ub.blocked_id = c.author_user_id)
                     OR (ub.blocker_id = c.author_user_id AND ub.blocked_id = ?)
              )
            ORDER BY c.created_at ASC, c.id ASC
            LIMIT ? OFFSET ?
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, viewerId)
            ps.setObject(2, viewerId)
            ps.setObject(3, postId)
            ps.setObject(4, rootCommentId)
            ps.setObject(5, viewerId)
            ps.setObject(6, viewerId)
            ps.setInt(7, clampedLimit + 1)
            ps.setInt(8, offset)
            ps.executeQuery().use { rs ->
                val list = mutableListOf<CommentRecord>()
                while (rs.next()) list.add(readCommentRow(rs, viewerId, postOwnerId))
                list
            }
        }

        val hasMore = rows.size > clampedLimit
        val pageItems = if (hasMore) rows.take(clampedLimit) else rows
        RepliesPageRecord(
            rootCommentId = rootCommentId,
            items = pageItems,
            nextCursor = if (hasMore) encodeOffsetCursor(offset + clampedLimit) else null,
            hasMore = hasMore
        )
    }

    suspend fun createComment(
        authorId: UUID,
        postId: UUID,
        parentCommentId: UUID?,
        rawBody: String,
        media: CommentMediaInput?,
        clientMutationId: UUID?
    ): CreateCommentResult = authDb.borrowConnection { conn ->
        setRls(conn, authorId, authService = true)

        // Idempotency check so retries return the existing comment instead of duplicating.
        if (clientMutationId != null) {
            val existing = findByClientMutationId(conn, authorId, clientMutationId, postId)
            if (existing != null) {
                val count = fetchPostCommentsCount(conn, postId)
                return@borrowConnection CreateCommentResult.Created(
                    comment = existing,
                    totalCommentsCount = count,
                    wasFirstComment = false,
                    duplicateIdempotent = true
                )
            }
        }

        val postMeta = conn.prepareStatement(
            "SELECT owner_user_id, allow_comments, comments_count, publish_state, deleted_at FROM posts WHERE id = ? FOR UPDATE"
        ).use { ps ->
            ps.setObject(1, postId)
            ps.executeQuery().use { rs ->
                if (!rs.next()) return@use null
                if (rs.getTimestamp("deleted_at") != null || rs.getString("publish_state") != "PUBLISHED") return@use null
                Triple(rs.getObject("owner_user_id") as UUID, rs.getBoolean("allow_comments"), rs.getLong("comments_count"))
            }
        } ?: return@borrowConnection CreateCommentResult.PostNotFoundOrClosed

        val (postOwnerId, allowComments, previousCount) = postMeta
        if (!allowComments && postOwnerId != authorId) {
            return@borrowConnection CreateCommentResult.PostNotFoundOrClosed
        }
        if (postOwnerId != authorId && isBlockedBetween(conn, authorId, postOwnerId)) {
            return@borrowConnection CreateCommentResult.Blocked
        }

        var resolvedRootId: UUID? = null
        var resolvedDepth = 0
        if (parentCommentId != null) {
            val parentRow = conn.prepareStatement(
                "SELECT id, root_comment_id, depth, author_user_id FROM post_comments WHERE id = ? AND post_id = ?"
            ).use { ps ->
                ps.setObject(1, parentCommentId)
                ps.setObject(2, postId)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) return@use null
                    val pRoot = rs.getObject("root_comment_id") as UUID?
                    val pDepth = rs.getInt("depth")
                    val pAuthor = rs.getObject("author_user_id") as UUID
                    Triple(pRoot ?: parentCommentId, pDepth, pAuthor)
                }
            } ?: return@borrowConnection CreateCommentResult.ParentNotFound

            val (rootId, parentDepth, parentAuthor) = parentRow
            if (parentAuthor != authorId && isBlockedBetween(conn, authorId, parentAuthor)) {
                return@borrowConnection CreateCommentResult.Blocked
            }
            resolvedRootId = rootId
            resolvedDepth = (parentDepth + 1).coerceAtMost(CommentsCatalog.MAX_THREAD_DEPTH)
        }

        // Apply profanity/obfuscation filter to all comments and replies.
        val profanity = PostProfanityFilter.filter(rawBody.trim().take(CommentsCatalog.MAX_BODY_LENGTH))
        val sanitizedBody = profanity.sanitizedText
        val normalizedForDedup = CommentsCatalog.normalizeBodyForDedup(sanitizedBody)

        // Anti-spam & bot velocity checks.
        val velocity = conn.prepareStatement(
            """
            SELECT
                COUNT(*) FILTER (WHERE created_at >= NOW() - INTERVAL '10 seconds') AS cnt_10s,
                COUNT(*) FILTER (WHERE created_at >= NOW() - INTERVAL '60 seconds') AS cnt_60s,
                COUNT(*) FILTER (WHERE created_at >= NOW() - INTERVAL '90 seconds' AND lower(btrim(body)) = ?) AS cnt_dup
            FROM post_comments
            WHERE author_user_id = ?
            """.trimIndent()
        ).use { ps ->
            ps.setString(1, normalizedForDedup)
            ps.setObject(2, authorId)
            ps.executeQuery().use { rs ->
                rs.next()
                Triple(rs.getInt("cnt_10s"), rs.getInt("cnt_60s"), rs.getInt("cnt_dup"))
            }
        }

        val spam = CommentsAntiSpamEngine.assess(
            normalizedBody = normalizedForDedup,
            recentAuthorCount10s = velocity.first,
            recentAuthorCount60s = velocity.second,
            recentSameBodyCount90s = velocity.third,
            profanityHitsCount = profanity.matchedTerms.size
        )
        if (!spam.allowPost) {
            recordModerationEvent(
                conn = conn,
                commentId = null,
                postId = postId,
                actorUserId = authorId,
                eventKind = spam.flagKind ?: "SPAM_BURST",
                reviewStatus = "LOGGED",
                riskScore = spam.riskScore,
                metadataJson = """{"reason":"${spam.reasonTag}"}"""
            )
            return@borrowConnection CreateCommentResult.SpamRejected(
                code = spam.rejectCode ?: "SPAM_DETECTED",
                message = if (spam.rejectCode == "DUPLICATE_COMMENT") "Duplicate comment detected." else "Slow down before commenting again."
            )
        }

        val newId = UUID.randomUUID()
        val nowTs = Timestamp.from(Instant.now())
        conn.prepareStatement(
            """
            INSERT INTO post_comments (
                id, post_id, author_user_id, parent_comment_id, root_comment_id, depth,
                body, media_kind, media_storage_key, media_external_url, media_preview_url,
                media_width, media_height, client_mutation_id, created_at, updated_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, newId)
            ps.setObject(2, postId)
            ps.setObject(3, authorId)
            if (parentCommentId != null) ps.setObject(4, parentCommentId) else ps.setNull(4, Types.OTHER)
            if (resolvedRootId != null) ps.setObject(5, resolvedRootId) else ps.setNull(5, Types.OTHER)
            ps.setShort(6, resolvedDepth.toShort())
            ps.setString(7, sanitizedBody)
            if (media != null) {
                ps.setString(8, media.kind)
                if (media.storageKey != null) ps.setString(9, media.storageKey) else ps.setNull(9, Types.VARCHAR)
                if (media.externalUrl != null) ps.setString(10, media.externalUrl) else ps.setNull(10, Types.VARCHAR)
                if (media.previewUrl != null) ps.setString(11, media.previewUrl) else ps.setNull(11, Types.VARCHAR)
                if (media.width != null) ps.setInt(12, media.width) else ps.setNull(12, Types.INTEGER)
                if (media.height != null) ps.setInt(13, media.height) else ps.setNull(13, Types.INTEGER)
            } else {
                ps.setNull(8, Types.VARCHAR)
                ps.setNull(9, Types.VARCHAR)
                ps.setNull(10, Types.VARCHAR)
                ps.setNull(11, Types.VARCHAR)
                ps.setNull(12, Types.INTEGER)
                ps.setNull(13, Types.INTEGER)
            }
            if (clientMutationId != null) ps.setObject(14, clientMutationId) else ps.setNull(14, Types.OTHER)
            ps.setTimestamp(15, nowTs)
            ps.setTimestamp(16, nowTs)
            ps.executeUpdate()
        }

        // Atomic counters update.
        val newTotal = conn.prepareStatement(
            "UPDATE posts SET comments_count = comments_count + 1 WHERE id = ? RETURNING comments_count"
        ).use { ps ->
            ps.setObject(1, postId)
            ps.executeQuery().use { rs -> if (rs.next()) rs.getLong(1) else previousCount + 1L }
        }
        if (resolvedRootId != null) {
            conn.prepareStatement(
                "UPDATE post_comments SET replies_count = replies_count + 1 WHERE id = ?"
            ).use { ps ->
                ps.setObject(1, resolvedRootId)
                ps.executeUpdate()
            }
        }
        if (parentCommentId != null && parentCommentId != resolvedRootId) {
            conn.prepareStatement(
                "UPDATE post_comments SET replies_count = replies_count + 1 WHERE id = ?"
            ).use { ps ->
                ps.setObject(1, parentCommentId)
                ps.executeUpdate()
            }
        }

        // Silent internal logging for profanity hits, bot signals, and photo review holds.
        if (profanity.matchedTerms.isNotEmpty()) {
            recordModerationEvent(
                conn, newId, postId, authorId, "PROFANITY_FILTERED", "LOGGED",
                riskScore = (profanity.matchedTerms.size * 15.0).coerceAtMost(50.0),
                metadataJson = """{"hits":${profanity.matchedTerms.size}}"""
            )
        }
        if (spam.flagKind != null && spam.riskScore >= 20.0) {
            recordModerationEvent(
                conn, newId, postId, authorId, spam.flagKind, "LOGGED",
                riskScore = spam.riskScore,
                metadataJson = """{"reason":"${spam.reasonTag}"}"""
            )
        }
        if (media != null && media.safetyReviewStatus == "PENDING_REVIEW") {
            recordModerationEvent(
                conn, newId, postId, authorId, "PHOTO_REVIEW_HOLD", "PENDING_REVIEW",
                riskScore = media.safetyRiskScore,
                metadataJson = """{"signal":"${media.safetySignal}"}"""
            )
        }

        val record = fetchSingleComment(conn, authorId, postOwnerId, newId)
            ?: return@borrowConnection CreateCommentResult.PostNotFoundOrClosed
        CreateCommentResult.Created(
            comment = record,
            totalCommentsCount = newTotal,
            wasFirstComment = previousCount == 0L
        )
    }

    suspend fun editComment(authorId: UUID, commentId: UUID, rawNewBody: String): CommentRecord? =
        authDb.borrowConnection { conn ->
            setRls(conn, authorId, authService = true)
            val meta = conn.prepareStatement(
                """
                SELECT c.post_id, c.author_user_id, c.media_storage_key, c.media_external_url, p.owner_user_id
                FROM post_comments c
                JOIN posts p ON p.id = c.post_id
                WHERE c.id = ?
                """.trimIndent()
            ).use { ps ->
                ps.setObject(1, commentId)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) return@use null
                    val owner = rs.getObject("author_user_id") as UUID
                    if (owner != authorId) return@use null
                    val hasMedia = rs.getString("media_storage_key") != null || rs.getString("media_external_url") != null
                    Triple(rs.getObject("post_id") as UUID, rs.getObject("owner_user_id") as UUID, hasMedia)
                }
            } ?: return@borrowConnection null

            val (postId, postOwnerId, hasMedia) = meta
            val profanity = PostProfanityFilter.filter(rawNewBody.trim().take(CommentsCatalog.MAX_BODY_LENGTH))
            if (profanity.sanitizedText.isBlank() && !hasMedia) return@borrowConnection null

            conn.prepareStatement(
                """
                UPDATE post_comments
                SET body = ?, is_edited = TRUE, edited_at = NOW(), updated_at = NOW()
                WHERE id = ? AND author_user_id = ?
                """.trimIndent()
            ).use { ps ->
                ps.setString(1, profanity.sanitizedText)
                ps.setObject(2, commentId)
                ps.setObject(3, authorId)
                ps.executeUpdate()
            }
            if (profanity.matchedTerms.isNotEmpty()) {
                recordModerationEvent(
                    conn, commentId, postId, authorId, "PROFANITY_FILTERED", "LOGGED",
                    riskScore = (profanity.matchedTerms.size * 15.0).coerceAtMost(50.0),
                    metadataJson = """{"source":"edit","hits":${profanity.matchedTerms.size}}"""
                )
            }
            fetchSingleComment(conn, authorId, postOwnerId, commentId)
        }

    /**
     * Cascade-deletes the comment and all its descendant replies (via FK ON DELETE CASCADE),
     * decrementing posts.comments_count and ancestor replies_count atomically.
     */
    suspend fun deleteComment(authorId: UUID, commentId: UUID): DeleteCommentResult? =
        authDb.borrowConnection { conn ->
            setRls(conn, authorId, authService = true)
            val meta = conn.prepareStatement(
                "SELECT post_id, author_user_id, parent_comment_id, root_comment_id FROM post_comments WHERE id = ? FOR UPDATE"
            ).use { ps ->
                ps.setObject(1, commentId)
                ps.executeQuery().use { rs ->
                    if (!rs.next()) return@use null
                    val owner = rs.getObject("author_user_id") as UUID
                    if (owner != authorId) return@use null
                    Triple(
                        rs.getObject("post_id") as UUID,
                        rs.getObject("parent_comment_id") as UUID?,
                        rs.getObject("root_comment_id") as UUID?
                    )
                }
            } ?: return@borrowConnection null

            val (postId, parentId, rootId) = meta
            val deletedCount = conn.prepareStatement(
                """
                WITH RECURSIVE subtree AS (
                    SELECT id FROM post_comments WHERE id = ?
                    UNION ALL
                    SELECT c.id FROM post_comments c JOIN subtree s ON c.parent_comment_id = s.id
                )
                SELECT COUNT(*) FROM subtree
                """.trimIndent()
            ).use { ps ->
                ps.setObject(1, commentId)
                ps.executeQuery().use { rs -> if (rs.next()) rs.getLong(1) else 1L }
            }

            conn.prepareStatement("DELETE FROM post_comments WHERE id = ? AND author_user_id = ?").use { ps ->
                ps.setObject(1, commentId)
                ps.setObject(2, authorId)
                if (ps.executeUpdate() == 0) return@borrowConnection null
            }

            val newTotal = conn.prepareStatement(
                "UPDATE posts SET comments_count = GREATEST(0, comments_count - ?) WHERE id = ? RETURNING comments_count"
            ).use { ps ->
                ps.setLong(1, deletedCount)
                ps.setObject(2, postId)
                ps.executeQuery().use { rs -> if (rs.next()) rs.getLong(1) else 0L }
            }

            if (rootId != null) {
                conn.prepareStatement(
                    "UPDATE post_comments SET replies_count = GREATEST(0, replies_count - ?) WHERE id = ?"
                ).use { ps ->
                    ps.setLong(1, deletedCount)
                    ps.setObject(2, rootId)
                    ps.executeUpdate()
                }
            }
            if (parentId != null && parentId != rootId) {
                conn.prepareStatement(
                    "UPDATE post_comments SET replies_count = GREATEST(0, replies_count - ?) WHERE id = ?"
                ).use { ps ->
                    ps.setLong(1, deletedCount)
                    ps.setObject(2, parentId)
                    ps.executeUpdate()
                }
            }

            DeleteCommentResult(
                deletedCommentId = commentId,
                postId = postId,
                rootCommentId = rootId,
                totalDeletedCount = deletedCount,
                totalCommentsCount = newTotal
            )
        }

    /**
     * Post-owner-only pin toggle enforcing strictly 1 pinned top-level comment per post.
     * Requires explicit replaceExisting = true when another comment is already pinned.
     */
    suspend fun pinComment(
        actorId: UUID,
        postId: UUID,
        commentId: UUID,
        pin: Boolean,
        replaceExisting: Boolean
    ): PinCommentResult = authDb.borrowConnection { conn ->
        setRls(conn, actorId, authService = true)
        val postOwner = conn.prepareStatement(
            "SELECT owner_user_id FROM posts WHERE id = ? AND deleted_at IS NULL FOR UPDATE"
        ).use { ps ->
            ps.setObject(1, postId)
            ps.executeQuery().use { rs -> if (rs.next()) rs.getObject(1) as UUID else null }
        } ?: return@borrowConnection PinCommentResult.NotFound

        if (postOwner != actorId) return@borrowConnection PinCommentResult.Forbidden

        val targetExists = conn.prepareStatement(
            "SELECT id, parent_comment_id FROM post_comments WHERE id = ? AND post_id = ?"
        ).use { ps ->
            ps.setObject(1, commentId)
            ps.setObject(2, postId)
            ps.executeQuery().use { rs ->
                if (!rs.next()) return@use null
                rs.getObject("parent_comment_id") == null
            }
        } ?: return@borrowConnection PinCommentResult.NotFound
        if (!targetExists) return@borrowConnection PinCommentResult.NotFound // Only top-level comments can be pinned.

        if (!pin) {
            conn.prepareStatement(
                "UPDATE post_comments SET is_pinned = FALSE, pinned_at = NULL WHERE id = ? AND post_id = ?"
            ).use { ps ->
                ps.setObject(1, commentId)
                ps.setObject(2, postId)
                ps.executeUpdate()
            }
            return@borrowConnection PinCommentResult.Updated(commentId, postId, isPinned = false, unpinnedCommentId = commentId)
        }

        val existingPin = conn.prepareStatement(
            """
            SELECT c.id, c.body, u.username
            FROM post_comments c
            JOIN users u ON u.id = c.author_user_id
            WHERE c.post_id = ? AND c.is_pinned = TRUE AND c.id <> ?
            LIMIT 1
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, postId)
            ps.setObject(2, commentId)
            ps.executeQuery().use { rs ->
                if (!rs.next()) null
                else Triple(rs.getObject("id") as UUID, rs.getString("username"), rs.getString("body").take(80))
            }
        }

        if (existingPin != null && !replaceExisting) {
            return@borrowConnection PinCommentResult.ConflictRequiresConfirmation(
                existingCommentId = existingPin.first,
                existingAuthorUsername = existingPin.second,
                existingSnippet = existingPin.third
            )
        }

        if (existingPin != null) {
            conn.prepareStatement(
                "UPDATE post_comments SET is_pinned = FALSE, pinned_at = NULL WHERE id = ?"
            ).use { ps ->
                ps.setObject(1, existingPin.first)
                ps.executeUpdate()
            }
        }

        conn.prepareStatement(
            "UPDATE post_comments SET is_pinned = TRUE, pinned_at = NOW() WHERE id = ? AND post_id = ?"
        ).use { ps ->
            ps.setObject(1, commentId)
            ps.setObject(2, postId)
            ps.executeUpdate()
        }

        PinCommentResult.Updated(
            commentId = commentId,
            postId = postId,
            isPinned = true,
            unpinnedCommentId = existingPin?.first
        )
    }

    suspend fun toggleLike(userId: UUID, commentId: UUID): CommentLikeResult? =
        authDb.borrowConnection { conn ->
            setRls(conn, userId, authService = true)
            val postId = conn.prepareStatement(
                "SELECT post_id FROM post_comments WHERE id = ?"
            ).use { ps ->
                ps.setObject(1, commentId)
                ps.executeQuery().use { rs -> if (rs.next()) rs.getObject(1) as UUID else null }
            } ?: return@borrowConnection null

            val alreadyLiked = conn.prepareStatement(
                "DELETE FROM comment_likes WHERE comment_id = ? AND user_id = ?"
            ).use { ps ->
                ps.setObject(1, commentId)
                ps.setObject(2, userId)
                ps.executeUpdate() > 0
            }

            val nowLiked = !alreadyLiked
            if (nowLiked) {
                conn.prepareStatement(
                    "INSERT INTO comment_likes (comment_id, user_id) VALUES (?, ?) ON CONFLICT DO NOTHING"
                ).use { ps ->
                    ps.setObject(1, commentId)
                    ps.setObject(2, userId)
                    ps.executeUpdate()
                }
            }

            val newLikes = conn.prepareStatement(
                """
                UPDATE post_comments
                SET likes_count = GREATEST(0, (SELECT COUNT(*) FROM comment_likes WHERE comment_id = ?))
                WHERE id = ?
                RETURNING likes_count
                """.trimIndent()
            ).use { ps ->
                ps.setObject(1, commentId)
                ps.setObject(2, commentId)
                ps.executeQuery().use { rs -> if (rs.next()) rs.getLong(1) else 0L }
            }

            CommentLikeResult(commentId = commentId, postId = postId, isLiked = nowLiked, likesCount = newLikes)
        }

    suspend fun submitReport(
        reporterId: UUID,
        commentId: UUID,
        reasonCode: String,
        details: String
    ): Boolean = authDb.borrowConnection { conn ->
        setRls(conn, reporterId, authService = true)
        val exists = conn.prepareStatement("SELECT 1 FROM post_comments WHERE id = ?").use { ps ->
            ps.setObject(1, commentId)
            ps.executeQuery().use { it.next() }
        }
        if (!exists) return@borrowConnection false

        val safeReason = reasonCode.uppercase().takeIf { it in CommentsCatalog.ALLOWED_REPORT_REASONS } ?: "OTHER"
        conn.prepareStatement(
            """
            INSERT INTO comment_reports (id, comment_id, reporter_user_id, reason_code, details)
            VALUES (?, ?, ?, ?, ?)
            ON CONFLICT (comment_id, reporter_user_id)
            DO UPDATE SET reason_code = EXCLUDED.reason_code, details = EXCLUDED.details
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, UUID.randomUUID())
            ps.setObject(2, commentId)
            ps.setObject(3, reporterId)
            ps.setString(4, safeReason)
            ps.setString(5, details.trim().take(CommentsCatalog.MAX_REPORT_DETAILS_LENGTH))
            ps.executeUpdate()
        }
        true
    }

    private fun fetchPreviewReply(
        conn: Connection,
        viewerId: UUID,
        postOwnerId: UUID,
        rootCommentId: UUID
    ): CommentRecord? = conn.prepareStatement(
        """
        SELECT c.id, c.post_id, c.author_user_id, c.parent_comment_id, c.root_comment_id, c.depth,
               c.body, c.media_kind, c.media_storage_key, c.media_external_url, c.media_preview_url,
               c.media_width, c.media_height, c.is_pinned, c.likes_count, c.replies_count,
               c.is_edited, c.created_at,
               u.display_name, u.username, u.avatar_key, u.is_verified,
               EXISTS (
                   SELECT 1 FROM user_follows uf
                   WHERE uf.follower_id = ? AND uf.followee_id = c.author_user_id
               ) AS is_following,
               EXISTS (
                   SELECT 1 FROM comment_likes cl
                   WHERE cl.comment_id = c.id AND cl.user_id = ?
               ) AS is_liked
        FROM post_comments c
        JOIN users u ON u.id = c.author_user_id
        WHERE c.root_comment_id = ?
          AND NOT EXISTS (
              SELECT 1 FROM user_blocks ub
              WHERE (ub.blocker_id = ? AND ub.blocked_id = c.author_user_id)
                 OR (ub.blocker_id = c.author_user_id AND ub.blocked_id = ?)
          )
        ORDER BY c.likes_count DESC, c.created_at ASC
        LIMIT 1
        """.trimIndent()
    ).use { ps ->
        ps.setObject(1, viewerId)
        ps.setObject(2, viewerId)
        ps.setObject(3, rootCommentId)
        ps.setObject(4, viewerId)
        ps.setObject(5, viewerId)
        ps.executeQuery().use { rs ->
            if (rs.next()) readCommentRow(rs, viewerId, postOwnerId) else null
        }
    }

    private fun fetchSingleComment(
        conn: Connection,
        viewerId: UUID,
        postOwnerId: UUID,
        commentId: UUID
    ): CommentRecord? = conn.prepareStatement(
        """
        SELECT c.id, c.post_id, c.author_user_id, c.parent_comment_id, c.root_comment_id, c.depth,
               c.body, c.media_kind, c.media_storage_key, c.media_external_url, c.media_preview_url,
               c.media_width, c.media_height, c.is_pinned, c.likes_count, c.replies_count,
               c.is_edited, c.created_at,
               u.display_name, u.username, u.avatar_key, u.is_verified,
               EXISTS (
                   SELECT 1 FROM user_follows uf
                   WHERE uf.follower_id = ? AND uf.followee_id = c.author_user_id
               ) AS is_following,
               EXISTS (
                   SELECT 1 FROM comment_likes cl
                   WHERE cl.comment_id = c.id AND cl.user_id = ?
               ) AS is_liked
        FROM post_comments c
        JOIN users u ON u.id = c.author_user_id
        WHERE c.id = ?
        """.trimIndent()
    ).use { ps ->
        ps.setObject(1, viewerId)
        ps.setObject(2, viewerId)
        ps.setObject(3, commentId)
        ps.executeQuery().use { rs -> if (rs.next()) readCommentRow(rs, viewerId, postOwnerId) else null }
    }

    private fun findByClientMutationId(
        conn: Connection,
        authorId: UUID,
        mutationId: UUID,
        postId: UUID
    ): CommentRecord? = conn.prepareStatement(
        """
        SELECT c.id, p.owner_user_id
        FROM post_comments c
        JOIN posts p ON p.id = c.post_id
        WHERE c.author_user_id = ? AND c.client_mutation_id = ? AND c.post_id = ?
        """.trimIndent()
    ).use { ps ->
        ps.setObject(1, authorId)
        ps.setObject(2, mutationId)
        ps.setObject(3, postId)
        ps.executeQuery().use { rs ->
            if (!rs.next()) null
            else fetchSingleComment(conn, authorId, rs.getObject(2) as UUID, rs.getObject(1) as UUID)
        }
    }

    private fun fetchPostCommentsCount(conn: Connection, postId: UUID): Long =
        conn.prepareStatement("SELECT comments_count FROM posts WHERE id = ?").use { ps ->
            ps.setObject(1, postId)
            ps.executeQuery().use { rs -> if (rs.next()) rs.getLong(1) else 0L }
        }

    private fun isBlockedBetween(conn: Connection, a: UUID, b: UUID): Boolean =
        conn.prepareStatement(
            "SELECT 1 FROM user_blocks WHERE (blocker_id = ? AND blocked_id = ?) OR (blocker_id = ? AND blocked_id = ?) LIMIT 1"
        ).use { ps ->
            ps.setObject(1, a)
            ps.setObject(2, b)
            ps.setObject(3, b)
            ps.setObject(4, a)
            ps.executeQuery().use { it.next() }
        }

    private fun recordModerationEvent(
        conn: Connection,
        commentId: UUID?,
        postId: UUID,
        actorUserId: UUID,
        eventKind: String,
        reviewStatus: String,
        riskScore: Double,
        metadataJson: String
    ) {
        conn.prepareStatement(
            """
            INSERT INTO comment_moderation_events (
                id, comment_id, post_id, actor_user_id, event_kind, review_status, risk_score, metadata_json
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?::jsonb)
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, UUID.randomUUID())
            if (commentId != null) ps.setObject(2, commentId) else ps.setNull(2, Types.OTHER)
            ps.setObject(3, postId)
            ps.setObject(4, actorUserId)
            ps.setString(5, eventKind)
            ps.setString(6, reviewStatus)
            ps.setBigDecimal(7, riskScore.coerceIn(0.0, 100.0).toBigDecimal())
            ps.setString(8, metadataJson)
            ps.executeUpdate()
        }
    }

    private fun readCommentRow(rs: ResultSet, viewerId: UUID, postOwnerId: UUID): CommentRecord {
        val authorId = rs.getObject("author_user_id") as UUID
        return CommentRecord(
            id = rs.getObject("id") as UUID,
            postId = rs.getObject("post_id") as UUID,
            authorUserId = authorId,
            authorDisplayName = rs.getString("display_name"),
            authorUsername = rs.getString("username"),
            authorAvatarKey = rs.getString("avatar_key"),
            authorIsVerified = rs.getBoolean("is_verified"),
            isFollowingAuthor = rs.getBoolean("is_following"),
            isPostOwner = authorId == postOwnerId,
            isCommentOwner = authorId == viewerId,
            parentCommentId = rs.getObject("parent_comment_id") as UUID?,
            rootCommentId = rs.getObject("root_comment_id") as UUID?,
            depth = rs.getInt("depth"),
            body = rs.getString("body"),
            mediaKind = rs.getString("media_kind"),
            mediaStorageKey = rs.getString("media_storage_key"),
            mediaExternalUrl = rs.getString("media_external_url"),
            mediaPreviewUrl = rs.getString("media_preview_url"),
            mediaWidth = rs.getObject("media_width")?.let { rs.getInt("media_width") },
            mediaHeight = rs.getObject("media_height")?.let { rs.getInt("media_height") },
            isPinned = rs.getBoolean("is_pinned"),
            likesCount = rs.getLong("likes_count"),
            repliesCount = rs.getLong("replies_count"),
            isLiked = rs.getBoolean("is_liked"),
            isEdited = rs.getBoolean("is_edited"),
            createdAtEpochMs = rs.getTimestamp("created_at").toInstant().toEpochMilli()
        )
    }

    private fun encodeOffsetCursor(offset: Int): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString("off:$offset".toByteArray())

    private fun decodeOffsetCursor(cursor: String?): Int {
        if (cursor.isNullOrBlank()) return 0
        return runCatching {
            val raw = String(Base64.getUrlDecoder().decode(cursor.trim()))
            if (raw.startsWith("off:")) raw.removePrefix("off:").toInt().coerceAtLeast(0) else 0
        }.getOrDefault(0)
    }
}
