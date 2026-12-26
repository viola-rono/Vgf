package com.telefam.forrum.backend.reels

import com.telefam.forrum.backend.auth.AuthDatabase
import java.sql.Connection
import java.sql.Timestamp
import java.time.Duration
import java.time.Instant
import java.util.Locale
import java.util.UUID

data class ReelItemRecord(
    val postId: UUID,
    val ownerUserId: UUID,
    val ownerDisplayName: String,
    val ownerUsername: String,
    val ownerAvatarKey: String?,
    val ownerIsVerified: Boolean,
    val isFollowingCreator: Boolean,
    val hasActivePublicStory: Boolean,
    val hasUnseenPublicStory: Boolean,
    val caption: String,
    val visibility: String,
    val allowComments: Boolean,
    val allowDownloads: Boolean,
    val musicTitle: String?,
    val musicArtist: String?,
    val musicPreviewUrl: String?,
    val mediaKey: String?,
    val hlsPlaylistKey: String?,
    val thumbnailKey: String?,
    val captionVttKey: String?,
    val qualitiesJson: String,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val likesCount: Long,
    val commentsCount: Long,
    val sharesCount: Long,
    val savesCount: Long,
    val viewsCount: Long,
    val isLiked: Boolean,
    val isSaved: Boolean,
    val isPinnedOnProfile: Boolean,
    val topics: List<String>,
    val attributedOwnerName: String?,
    val attributedOwnerUsername: String?,
    val createdAtEpochMs: Long
)

data class ProfileVideoTileRecord(
    val postId: UUID,
    val ownerUserId: UUID,
    val thumbnailKey: String?,
    val mediaKey: String?,
    val hlsPlaylistKey: String?,
    val viewsCount: Long,
    val likesCount: Long,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val isPinnedOnProfile: Boolean,
    val visibility: String,
    val createdAtEpochMs: Long
)

data class ReelSearchSuggestionRecord(
    val text: String,
    val kind: String, // KEYWORD, HASHTAG, CREATOR
    val subtitle: String = "",
    val targetUserId: UUID? = null,
    val avatarKey: String? = null,
    val isVerified: Boolean = false
)

data class LikeMutationResult(
    val postId: UUID,
    val isLiked: Boolean,
    val likesCount: Long
)

data class SaveMutationResult(
    val postId: UUID,
    val isSaved: Boolean,
    val savesCount: Long
)

data class WatchSessionCreated(
    val sessionId: UUID,
    val sessionToken: String,
    val thresholdMs: Long
)

data class WatchHeartbeatResult(
    val postId: UUID,
    val viewsCount: Long,
    val verifiedWatchMs: Long,
    val countedNewView: Boolean,
    val completed: Boolean
)

class ReelsDatabase(private val authDb: AuthDatabase) {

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

    // --- Onboarding & Interests ---

    fun getUserInterests(userId: UUID): Pair<Boolean, List<String>> = withUserRls(userId) { conn ->
        val completed = conn.prepareStatement(
            "SELECT 1 FROM reel_user_onboarding WHERE user_id = ?"
        ).use { ps ->
            ps.setObject(1, userId)
            ps.executeQuery().use { it.next() }
        }
        val topics = mutableListOf<String>()
        conn.prepareStatement(
            "SELECT topic FROM reel_user_interests WHERE user_id = ? AND is_explicit = TRUE ORDER BY weight DESC, topic ASC"
        ).use { ps ->
            ps.setObject(1, userId)
            ps.executeQuery().use { rs ->
                while (rs.next()) topics.add(rs.getString("topic"))
            }
        }
        completed to topics
    }

    fun saveUserInterests(userId: UUID, selectedSlugs: List<String>): List<String> = withUserRls(userId) { conn ->
        val clean = selectedSlugs.map { it.trim().lowercase(Locale.US) }
            .filter { it in ReelsCatalog.VALID_INTEREST_SLUGS }
            .distinct()
        conn.prepareStatement(
            "DELETE FROM reel_user_interests WHERE user_id = ? AND is_explicit = TRUE"
        ).use { ps ->
            ps.setObject(1, userId)
            ps.executeUpdate()
        }
        conn.prepareStatement(
            """
            INSERT INTO reel_user_interests (user_id, topic, weight, is_explicit, updated_at)
            VALUES (?, ?, 3.5, TRUE, NOW())
            ON CONFLICT (user_id, topic)
            DO UPDATE SET weight = GREATEST(reel_user_interests.weight, 3.5), is_explicit = TRUE, updated_at = NOW()
            """.trimIndent()
        ).use { ps ->
            for (slug in clean) {
                ps.setObject(1, userId)
                ps.setString(2, slug)
                ps.addBatch()
            }
            ps.executeBatch()
        }
        if (clean.size >= ReelsCatalog.MIN_ONBOARDING_INTERESTS) {
            conn.prepareStatement(
                """
                INSERT INTO reel_user_onboarding (user_id, interests_completed_at, updated_at)
                VALUES (?, NOW(), NOW())
                ON CONFLICT (user_id) DO UPDATE SET updated_at = NOW()
                """.trimIndent()
            ).use { ps ->
                ps.setObject(1, userId)
                ps.executeUpdate()
            }
        }
        clean
    }

    private fun loadInterestWeights(conn: Connection, userId: UUID): Map<String, Double> {
        val map = mutableMapOf<String, Double>()
        conn.prepareStatement(
            "SELECT topic, weight FROM reel_user_interests WHERE user_id = ?"
        ).use { ps ->
            ps.setObject(1, userId)
            ps.executeQuery().use { rs ->
                while (rs.next()) {
                    map[rs.getString("topic").lowercase(Locale.US)] = rs.getDouble("weight")
                }
            }
        }
        return map
    }

    private fun bumpUserInterest(conn: Connection, userId: UUID, postId: UUID, delta: Double) {
        conn.prepareStatement(
            """
            INSERT INTO reel_user_interests (user_id, topic, weight, is_explicit, updated_at)
            SELECT ?, pt.topic, GREATEST(-4.0, LEAST(8.0, ?)), FALSE, NOW()
            FROM post_topics pt WHERE pt.post_id = ?
            ON CONFLICT (user_id, topic)
            DO UPDATE SET weight = GREATEST(-4.0, LEAST(8.0, reel_user_interests.weight + ?)), updated_at = NOW()
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, userId)
            ps.setDouble(2, delta)
            ps.setObject(3, postId)
            ps.setDouble(4, delta)
            ps.executeUpdate()
        }
    }

    // --- Ranked Reels Feed (For You / Following) ---

    fun fetchReelsFeed(
        viewerUserId: UUID,
        mode: String, // FOR_YOU or FOLLOWING
        limit: Int = ReelsCatalog.MAX_FEED_PAGE_SIZE,
        excludeIds: Set<UUID> = emptySet(),
        startPostId: UUID? = null
    ): List<ReelItemRecord> = withServiceTx { conn ->
        val safeLimit = limit.coerceIn(1, ReelsCatalog.MAX_FEED_PAGE_SIZE)
        val followingOnly = mode.equals("FOLLOWING", ignoreCase = true)
        val interestWeights = loadInterestWeights(conn, viewerUserId)

        val candidates = mutableListOf<Pair<ReelItemRecord, ReelCandidateFeatures>>()
        val sql = """
            SELECT
                p.id, p.owner_user_id, p.caption, p.visibility,
                p.allow_comments, p.allow_downloads,
                p.music_title, p.music_artist, p.music_preview_url,
                p.likes_count, p.comments_count, p.shares_count, p.saves_count, p.views_count,
                p.is_pinned_on_profile, p.created_at,
                u.display_name, u.username, u.avatar_key, u.is_verified,
                au.display_name AS attr_name, au.username AS attr_username,
                pm.processed_media_key, pm.original_storage_key, pm.hls_playlist_key,
                pm.manual_thumbnail_key, pm.thumbnail_key, pm.caption_vtt_key,
                pm.qualities_json, pm.natural_width, pm.natural_height, pm.duration_ms,
                EXISTS (
                    SELECT 1 FROM user_follows uf
                    WHERE uf.follower_id = ? AND uf.followee_id = p.owner_user_id
                ) AS is_following,
                EXISTS (
                    SELECT 1 FROM reel_likes rl
                    WHERE rl.post_id = p.id AND rl.user_id = ?
                ) AS is_liked,
                EXISTS (
                    SELECT 1 FROM reel_saves rs
                    WHERE rs.post_id = p.id AND rs.user_id = ?
                ) AS is_saved,
                EXISTS (
                    SELECT 1 FROM reel_views rv
                    WHERE rv.post_id = p.id AND rv.viewer_user_id = ?
                ) AS already_viewed,
                EXISTS (
                    SELECT 1 FROM reel_feedback rf
                    WHERE rf.post_id = p.id AND rf.user_id = ? AND rf.feedback_type = 'NOT_INTERESTED'
                ) AS not_interested,
                EXISTS (
                    SELECT 1 FROM reel_feedback rf
                    WHERE rf.post_id = p.id AND rf.user_id = ? AND rf.feedback_type = 'LESS_SIMILAR'
                ) AS less_similar,
                EXISTS (
                    SELECT 1 FROM reel_creator_preferences rcp
                    WHERE rcp.user_id = ? AND rcp.creator_user_id = p.owner_user_id
                ) AS creator_hidden,
                EXISTS (
                    SELECT 1 FROM user_blocks ub
                    WHERE (ub.blocker_id = ? AND ub.blocked_id = p.owner_user_id)
                       OR (ub.blocker_id = p.owner_user_id AND ub.blocked_id = ?)
                ) AS is_blocked,
                EXISTS (
                    SELECT 1 FROM stories st
                    WHERE st.owner_id = p.owner_user_id
                      AND st.visibility = 'PUBLIC'
                      AND st.deleted_at IS NULL
                      AND st.status IN ('UPLOADED', 'PROCESSING', 'READY')
                      AND st.expires_at > NOW()
                ) AS has_public_story,
                EXISTS (
                    SELECT 1 FROM stories st
                    JOIN story_items si ON si.story_id = st.id
                    WHERE st.owner_id = p.owner_user_id
                      AND st.visibility = 'PUBLIC'
                      AND st.deleted_at IS NULL
                      AND st.status IN ('UPLOADED', 'PROCESSING', 'READY')
                      AND st.expires_at > NOW()
                      AND NOT EXISTS (
                          SELECT 1 FROM story_views sv
                          WHERE sv.story_item_id = si.id AND sv.viewer_id = ?
                      )
                ) AS has_unseen_story
            FROM posts p
            JOIN users u ON u.id = p.owner_user_id
            LEFT JOIN users au ON au.id = p.attributed_to_user_id
            LEFT JOIN LATERAL (
                SELECT * FROM post_media pm0
                WHERE pm0.post_id = p.id AND pm0.media_kind = 'VIDEO'
                ORDER BY pm0.sort_order ASC LIMIT 1
            ) pm ON TRUE
            WHERE p.post_kind = 'VIDEO'
              AND p.deleted_at IS NULL
              AND p.publish_state = 'PUBLISHED'
              AND p.moderation_state <> 'REJECTED'
              AND (
                  p.owner_user_id = ?
                  OR p.visibility = 'PUBLIC'
                  OR (
                      p.visibility = 'SUBSCRIBERS'
                      AND EXISTS (SELECT 1 FROM user_follows uf WHERE uf.follower_id = ? AND uf.followee_id = p.owner_user_id)
                  )
                  OR (
                      p.visibility = 'FRIENDS'
                      AND EXISTS (
                          SELECT 1 FROM user_follows f1
                          JOIN user_follows f2 ON f1.follower_id = f2.followee_id AND f1.followee_id = f2.follower_id
                          WHERE f1.follower_id = ? AND f1.followee_id = p.owner_user_id
                      )
                  )
              )
              AND (
                  ? = FALSE
                  OR EXISTS (SELECT 1 FROM user_follows uf WHERE uf.follower_id = ? AND uf.followee_id = p.owner_user_id)
              )
            ORDER BY p.created_at DESC
            LIMIT 120
        """.trimIndent()

        conn.prepareStatement(sql).use { ps ->
            var i = 1
            ps.setObject(i++, viewerUserId)
            ps.setObject(i++, viewerUserId)
            ps.setObject(i++, viewerUserId)
            ps.setObject(i++, viewerUserId)
            ps.setObject(i++, viewerUserId)
            ps.setObject(i++, viewerUserId)
            ps.setObject(i++, viewerUserId)
            ps.setObject(i++, viewerUserId)
            ps.setObject(i++, viewerUserId)
            ps.setObject(i++, viewerUserId)
            ps.setObject(i++, viewerUserId)
            ps.setObject(i++, viewerUserId)
            ps.setObject(i++, viewerUserId)
            ps.setBoolean(i++, followingOnly)
            ps.setObject(i, viewerUserId)
            ps.executeQuery().use { rs ->
                while (rs.next()) {
                    val pid = rs.getObject("id") as UUID
                    if (pid in excludeIds && pid != startPostId) continue
                    val blocked = rs.getBoolean("is_blocked")
                    val hidden = rs.getBoolean("creator_hidden")
                    val notInterested = rs.getBoolean("not_interested")
                    if (blocked || hidden || notInterested) continue
                    val createdTs = rs.getTimestamp("created_at").toInstant()
                    val ageHours = Duration.between(createdTs, Instant.now()).toMinutes().coerceAtLeast(0L) / 60.0
                    val item = ReelItemRecord(
                        postId = pid,
                        ownerUserId = rs.getObject("owner_user_id") as UUID,
                        ownerDisplayName = rs.getString("display_name").orEmpty(),
                        ownerUsername = rs.getString("username").orEmpty(),
                        ownerAvatarKey = rs.getString("avatar_key"),
                        ownerIsVerified = rs.getBoolean("is_verified"),
                        isFollowingCreator = rs.getBoolean("is_following"),
                        hasActivePublicStory = rs.getBoolean("has_public_story"),
                        hasUnseenPublicStory = rs.getBoolean("has_unseen_story"),
                        caption = rs.getString("caption").orEmpty(),
                        visibility = rs.getString("visibility"),
                        allowComments = rs.getBoolean("allow_comments"),
                        allowDownloads = rs.getBoolean("allow_downloads"),
                        musicTitle = rs.getString("music_title"),
                        musicArtist = rs.getString("music_artist"),
                        musicPreviewUrl = rs.getString("music_preview_url"),
                        mediaKey = rs.getString("processed_media_key") ?: rs.getString("original_storage_key"),
                        hlsPlaylistKey = rs.getString("hls_playlist_key"),
                        thumbnailKey = rs.getString("manual_thumbnail_key") ?: rs.getString("thumbnail_key"),
                        captionVttKey = rs.getString("caption_vtt_key"),
                        qualitiesJson = rs.getString("qualities_json") ?: "[]",
                        width = rs.getInt("natural_width"),
                        height = rs.getInt("natural_height"),
                        durationMs = rs.getLong("duration_ms"),
                        likesCount = rs.getLong("likes_count"),
                        commentsCount = rs.getLong("comments_count"),
                        sharesCount = rs.getLong("shares_count"),
                        savesCount = rs.getLong("saves_count"),
                        viewsCount = rs.getLong("views_count"),
                        isLiked = rs.getBoolean("is_liked"),
                        isSaved = rs.getBoolean("is_saved"),
                        isPinnedOnProfile = rs.getBoolean("is_pinned_on_profile"),
                        topics = emptyList(),
                        attributedOwnerName = rs.getString("attr_name"),
                        attributedOwnerUsername = rs.getString("attr_username"),
                        createdAtEpochMs = createdTs.toEpochMilli()
                    )
                    val features = ReelCandidateFeatures(
                        postId = pid.toString(),
                        ownerUserId = item.ownerUserId.toString(),
                        topics = emptyList(),
                        isFollowedCreator = item.isFollowingCreator,
                        viewsCount = item.viewsCount,
                        likesCount = item.likesCount,
                        savesCount = item.savesCount,
                        sharesCount = item.sharesCount,
                        ageHours = ageHours,
                        alreadyViewedByUser = rs.getBoolean("already_viewed"),
                        creatorHiddenOrBlocked = false,
                        markedNotInterested = false,
                        lessSimilarPenalty = if (rs.getBoolean("less_similar")) 2.5 else 0.0
                    )
                    candidates.add(item to features)
                }
            }
        }

        if (candidates.isEmpty()) return@withServiceTx emptyList()

        // Batch-load topics for candidate posts.
        val topicMap = loadTopicsForPosts(conn, candidates.map { it.first.postId })
        val byId = mutableMapOf<String, ReelItemRecord>()
        val enrichedFeatures = candidates.map { (item, feat) ->
            val t = topicMap[item.postId].orEmpty()
            val fullItem = item.copy(topics = t)
            byId[item.postId.toString()] = fullItem
            feat.copy(topics = t)
        }

        val ranked = if (followingOnly) {
            enrichedFeatures.sortedByDescending { byId[it.postId]?.createdAtEpochMs ?: 0L }.take(safeLimit)
        } else {
            ReelsRankingEngine.rankAndDiversify(enrichedFeatures, interestWeights, safeLimit)
        }

        val ordered = ranked.mapNotNull { byId[it.postId] }.toMutableList()
        if (startPostId != null) {
            val anchor = ordered.firstOrNull { it.postId == startPostId } ?: loadSingleReel(conn, viewerUserId, startPostId)
            if (anchor != null) {
                ordered.removeAll { it.postId == startPostId }
                ordered.add(0, anchor)
            }
        }
        ordered.take(safeLimit)
    }

    fun getSingleReel(viewerUserId: UUID, postId: UUID): ReelItemRecord? = withServiceTx { conn ->
        loadSingleReel(conn, viewerUserId, postId)
    }

    private fun loadSingleReel(conn: Connection, viewerUserId: UUID, postId: UUID): ReelItemRecord? {
        val sql = """
            SELECT
                p.id, p.owner_user_id, p.caption, p.visibility,
                p.allow_comments, p.allow_downloads,
                p.music_title, p.music_artist, p.music_preview_url,
                p.likes_count, p.comments_count, p.shares_count, p.saves_count, p.views_count,
                p.is_pinned_on_profile, p.created_at,
                u.display_name, u.username, u.avatar_key, u.is_verified,
                au.display_name AS attr_name, au.username AS attr_username,
                pm.processed_media_key, pm.original_storage_key, pm.hls_playlist_key,
                pm.manual_thumbnail_key, pm.thumbnail_key, pm.caption_vtt_key,
                pm.qualities_json, pm.natural_width, pm.natural_height, pm.duration_ms,
                EXISTS (SELECT 1 FROM user_follows uf WHERE uf.follower_id = ? AND uf.followee_id = p.owner_user_id) AS is_following,
                EXISTS (SELECT 1 FROM reel_likes rl WHERE rl.post_id = p.id AND rl.user_id = ?) AS is_liked,
                EXISTS (SELECT 1 FROM reel_saves rs WHERE rs.post_id = p.id AND rs.user_id = ?) AS is_saved,
                EXISTS (
                    SELECT 1 FROM stories st
                    WHERE st.owner_id = p.owner_user_id AND st.visibility = 'PUBLIC'
                      AND st.deleted_at IS NULL AND st.status IN ('UPLOADED', 'PROCESSING', 'READY') AND st.expires_at > NOW()
                ) AS has_public_story,
                EXISTS (
                    SELECT 1 FROM stories st
                    JOIN story_items si ON si.story_id = st.id
                    WHERE st.owner_id = p.owner_user_id AND st.visibility = 'PUBLIC'
                      AND st.deleted_at IS NULL AND st.status IN ('UPLOADED', 'PROCESSING', 'READY') AND st.expires_at > NOW()
                      AND NOT EXISTS (SELECT 1 FROM story_views sv WHERE sv.story_item_id = si.id AND sv.viewer_id = ?)
                ) AS has_unseen_story
            FROM posts p
            JOIN users u ON u.id = p.owner_user_id
            LEFT JOIN users au ON au.id = p.attributed_to_user_id
            LEFT JOIN LATERAL (
                SELECT * FROM post_media pm0 WHERE pm0.post_id = p.id AND pm0.media_kind = 'VIDEO' ORDER BY pm0.sort_order ASC LIMIT 1
            ) pm ON TRUE
            WHERE p.id = ?
              AND p.post_kind = 'VIDEO'
              AND p.deleted_at IS NULL
              AND (p.owner_user_id = ? OR (p.publish_state = 'PUBLISHED' AND p.moderation_state <> 'REJECTED'))
              AND NOT EXISTS (
                  SELECT 1 FROM user_blocks ub
                  WHERE (ub.blocker_id = ? AND ub.blocked_id = p.owner_user_id)
                     OR (ub.blocker_id = p.owner_user_id AND ub.blocked_id = ?)
              )
        """.trimIndent()
        return conn.prepareStatement(sql).use { ps ->
            ps.setObject(1, viewerUserId)
            ps.setObject(2, viewerUserId)
            ps.setObject(3, viewerUserId)
            ps.setObject(4, viewerUserId)
            ps.setObject(5, postId)
            ps.setObject(6, viewerUserId)
            ps.setObject(7, viewerUserId)
            ps.setObject(8, viewerUserId)
            ps.executeQuery().use { rs ->
                if (!rs.next()) return@use null
                val topics = loadTopicsForPosts(conn, listOf(postId))[postId].orEmpty()
                val ownerId = rs.getObject("owner_user_id") as UUID
                val vis = rs.getString("visibility")
                if (ownerId != viewerUserId && vis == "PRIVATE") return@use null
                ReelItemRecord(
                    postId = rs.getObject("id") as UUID,
                    ownerUserId = ownerId,
                    ownerDisplayName = rs.getString("display_name").orEmpty(),
                    ownerUsername = rs.getString("username").orEmpty(),
                    ownerAvatarKey = rs.getString("avatar_key"),
                    ownerIsVerified = rs.getBoolean("is_verified"),
                    isFollowingCreator = rs.getBoolean("is_following"),
                    hasActivePublicStory = rs.getBoolean("has_public_story"),
                    hasUnseenPublicStory = rs.getBoolean("has_unseen_story"),
                    caption = rs.getString("caption").orEmpty(),
                    visibility = vis,
                    allowComments = rs.getBoolean("allow_comments"),
                    allowDownloads = rs.getBoolean("allow_downloads"),
                    musicTitle = rs.getString("music_title"),
                    musicArtist = rs.getString("music_artist"),
                    musicPreviewUrl = rs.getString("music_preview_url"),
                    mediaKey = rs.getString("processed_media_key") ?: rs.getString("original_storage_key"),
                    hlsPlaylistKey = rs.getString("hls_playlist_key"),
                    thumbnailKey = rs.getString("manual_thumbnail_key") ?: rs.getString("thumbnail_key"),
                    captionVttKey = rs.getString("caption_vtt_key"),
                    qualitiesJson = rs.getString("qualities_json") ?: "[]",
                    width = rs.getInt("natural_width"),
                    height = rs.getInt("natural_height"),
                    durationMs = rs.getLong("duration_ms"),
                    likesCount = rs.getLong("likes_count"),
                    commentsCount = rs.getLong("comments_count"),
                    sharesCount = rs.getLong("shares_count"),
                    savesCount = rs.getLong("saves_count"),
                    viewsCount = rs.getLong("views_count"),
                    isLiked = rs.getBoolean("is_liked"),
                    isSaved = rs.getBoolean("is_saved"),
                    isPinnedOnProfile = rs.getBoolean("is_pinned_on_profile"),
                    topics = topics,
                    attributedOwnerName = rs.getString("attr_name"),
                    attributedOwnerUsername = rs.getString("attr_username"),
                    createdAtEpochMs = rs.getTimestamp("created_at").time
                )
            }
        }
    }

    private fun loadTopicsForPosts(conn: Connection, postIds: List<UUID>): Map<UUID, List<String>> {
        if (postIds.isEmpty()) return emptyMap()
        val out = mutableMapOf<UUID, MutableList<String>>()
        val sql = "SELECT post_id, topic FROM post_topics WHERE post_id = ANY(?) ORDER BY weight DESC"
        conn.prepareStatement(sql).use { ps ->
            val arr = conn.createArrayOf("uuid", postIds.toTypedArray())
            ps.setArray(1, arr)
            ps.executeQuery().use { rs ->
                while (rs.next()) {
                    val pid = rs.getObject("post_id") as UUID
                    out.computeIfAbsent(pid) { mutableListOf() }.add(rs.getString("topic"))
                }
            }
        }
        return out
    }

    // --- Search & Live Suggestions ---

    fun searchSuggestions(viewerUserId: UUID, query: String): List<ReelSearchSuggestionRecord> = withServiceTx { conn ->
        val clean = query.trim().lowercase(Locale.US).removePrefix("#").removePrefix("@")
        val like = "%$clean%"
        val out = mutableListOf<ReelSearchSuggestionRecord>()

        // Matching topics & hashtags.
        conn.prepareStatement(
            """
            SELECT pt.topic, COUNT(DISTINCT pt.post_id) AS cnt
            FROM post_topics pt
            JOIN posts p ON p.id = pt.post_id
            WHERE p.post_kind = 'VIDEO' AND p.deleted_at IS NULL AND p.publish_state = 'PUBLISHED' AND p.visibility = 'PUBLIC'
              AND (? = '' OR LOWER(pt.topic) LIKE ?)
            GROUP BY pt.topic
            ORDER BY cnt DESC, pt.topic ASC
            LIMIT 6
            """.trimIndent()
        ).use { ps ->
            ps.setString(1, clean)
            ps.setString(2, like)
            ps.executeQuery().use { rs ->
                while (rs.next()) {
                    val t = rs.getString("topic")
                    val cnt = rs.getLong("cnt")
                    out.add(ReelSearchSuggestionRecord(text = "#$t", kind = "HASHTAG", subtitle = "$cnt videos"))
                }
            }
        }

        // Matching creators.
        conn.prepareStatement(
            """
            SELECT u.id, u.display_name, u.username, u.avatar_key, u.is_verified
            FROM users u
            WHERE (? = '' OR LOWER(u.username) LIKE ? OR LOWER(u.display_name) LIKE ?)
              AND NOT EXISTS (
                  SELECT 1 FROM user_blocks ub
                  WHERE (ub.blocker_id = ? AND ub.blocked_id = u.id) OR (ub.blocker_id = u.id AND ub.blocked_id = ?)
              )
            ORDER BY u.is_verified DESC, u.display_name ASC
            LIMIT 4
            """.trimIndent()
        ).use { ps ->
            ps.setString(1, clean)
            ps.setString(2, like)
            ps.setString(3, like)
            ps.setObject(4, viewerUserId)
            ps.setObject(5, viewerUserId)
            ps.executeQuery().use { rs ->
                while (rs.next()) {
                    val uname = rs.getString("username").orEmpty()
                    out.add(
                        ReelSearchSuggestionRecord(
                            text = rs.getString("display_name").orEmpty().ifBlank { "@$uname" },
                            kind = "CREATOR",
                            subtitle = "@$uname",
                            targetUserId = rs.getObject("id") as UUID,
                            avatarKey = rs.getString("avatar_key"),
                            isVerified = rs.getBoolean("is_verified")
                        )
                    )
                }
            }
        }
        out
    }

    fun searchReels(viewerUserId: UUID, query: String, limit: Int = 24): List<ReelItemRecord> = withServiceTx { conn ->
        val clean = query.trim().lowercase(Locale.US).removePrefix("#").removePrefix("@")
        val like = "%$clean%"
        val ids = mutableListOf<UUID>()
        conn.prepareStatement(
            """
            SELECT p.id
            FROM posts p
            JOIN users u ON u.id = p.owner_user_id
            WHERE p.post_kind = 'VIDEO'
              AND p.deleted_at IS NULL
              AND p.publish_state = 'PUBLISHED'
              AND p.moderation_state <> 'REJECTED'
              AND p.visibility = 'PUBLIC'
              AND NOT EXISTS (
                  SELECT 1 FROM user_blocks ub
                  WHERE (ub.blocker_id = ? AND ub.blocked_id = p.owner_user_id)
                     OR (ub.blocker_id = p.owner_user_id AND ub.blocked_id = ?)
              )
              AND (
                  ? = ''
                  OR LOWER(p.caption) LIKE ?
                  OR LOWER(u.username) LIKE ?
                  OR LOWER(u.display_name) LIKE ?
                  OR EXISTS (SELECT 1 FROM post_topics pt WHERE pt.post_id = p.id AND LOWER(pt.topic) LIKE ?)
                  OR EXISTS (SELECT 1 FROM post_media pm WHERE pm.post_id = p.id AND LOWER(pm.transcript_text) LIKE ?)
              )
            ORDER BY p.views_count DESC, p.likes_count DESC, p.created_at DESC
            LIMIT ?
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, viewerUserId)
            ps.setObject(2, viewerUserId)
            ps.setString(3, clean)
            ps.setString(4, like)
            ps.setString(5, like)
            ps.setString(6, like)
            ps.setString(7, like)
            ps.setString(8, like)
            ps.setInt(9, limit.coerceIn(1, 40))
            ps.executeQuery().use { rs ->
                while (rs.next()) ids.add(rs.getObject("id") as UUID)
            }
        }
        ids.mapNotNull { loadSingleReel(conn, viewerUserId, it) }
    }

    // --- Profile Videos & Saved Grids ---

    fun getUserProfileVideos(
        viewerUserId: UUID,
        targetUserId: UUID,
        savedOnly: Boolean = false
    ): List<ProfileVideoTileRecord> = withServiceTx { conn ->
        val sql = if (savedOnly) {
            """
            SELECT p.id, p.owner_user_id, pm.manual_thumbnail_key, pm.thumbnail_key,
                   pm.processed_media_key, pm.original_storage_key, pm.hls_playlist_key,
                   p.views_count, p.likes_count, pm.duration_ms, pm.natural_width, pm.natural_height,
                   p.is_pinned_on_profile, p.visibility, p.created_at
            FROM reel_saves rs
            JOIN posts p ON p.id = rs.post_id
            LEFT JOIN LATERAL (
                SELECT * FROM post_media pm0 WHERE pm0.post_id = p.id AND pm0.media_kind = 'VIDEO' ORDER BY pm0.sort_order ASC LIMIT 1
            ) pm ON TRUE
            WHERE rs.user_id = ? AND p.deleted_at IS NULL AND p.post_kind = 'VIDEO' AND p.publish_state = 'PUBLISHED'
            ORDER BY rs.created_at DESC
            LIMIT 60
            """.trimIndent()
        } else {
            """
            SELECT p.id, p.owner_user_id, pm.manual_thumbnail_key, pm.thumbnail_key,
                   pm.processed_media_key, pm.original_storage_key, pm.hls_playlist_key,
                   p.views_count, p.likes_count, pm.duration_ms, pm.natural_width, pm.natural_height,
                   p.is_pinned_on_profile, p.visibility, p.created_at
            FROM posts p
            LEFT JOIN LATERAL (
                SELECT * FROM post_media pm0 WHERE pm0.post_id = p.id AND pm0.media_kind = 'VIDEO' ORDER BY pm0.sort_order ASC LIMIT 1
            ) pm ON TRUE
            WHERE p.owner_user_id = ?
              AND p.post_kind = 'VIDEO'
              AND p.deleted_at IS NULL
              AND (p.owner_user_id = ? OR (p.publish_state = 'PUBLISHED' AND p.moderation_state <> 'REJECTED' AND p.visibility <> 'PRIVATE'))
            ORDER BY p.is_pinned_on_profile DESC, p.pinned_at DESC NULLS LAST, p.created_at DESC
            LIMIT 60
            """.trimIndent()
        }
        val out = mutableListOf<ProfileVideoTileRecord>()
        conn.prepareStatement(sql).use { ps ->
            if (savedOnly) {
                if (viewerUserId != targetUserId) return@withServiceTx emptyList()
                ps.setObject(1, viewerUserId)
            } else {
                ps.setObject(1, targetUserId)
                ps.setObject(2, viewerUserId)
            }
            ps.executeQuery().use { rs ->
                while (rs.next()) {
                    out.add(
                        ProfileVideoTileRecord(
                            postId = rs.getObject("id") as UUID,
                            ownerUserId = rs.getObject("owner_user_id") as UUID,
                            thumbnailKey = rs.getString("manual_thumbnail_key") ?: rs.getString("thumbnail_key"),
                            mediaKey = rs.getString("processed_media_key") ?: rs.getString("original_storage_key"),
                            hlsPlaylistKey = rs.getString("hls_playlist_key"),
                            viewsCount = rs.getLong("views_count"),
                            likesCount = rs.getLong("likes_count"),
                            durationMs = rs.getLong("duration_ms"),
                            width = rs.getInt("natural_width"),
                            height = rs.getInt("natural_height"),
                            isPinnedOnProfile = rs.getBoolean("is_pinned_on_profile"),
                            visibility = rs.getString("visibility"),
                            createdAtEpochMs = rs.getTimestamp("created_at").time
                        )
                    )
                }
            }
        }
        out
    }

    // --- Likes, Saves, Shares, Follows (with silent internal anti-bot scoring) ---

    fun toggleLike(
        userId: UUID,
        postId: UUID,
        deviceId: String,
        ipHash: String?
    ): LikeMutationResult = withServiceTx { conn ->
        val exists = conn.prepareStatement("SELECT 1 FROM reel_likes WHERE post_id = ? AND user_id = ?").use { ps ->
            ps.setObject(1, postId)
            ps.setObject(2, userId)
            ps.executeQuery().use { it.next() }
        }

        if (exists) {
            conn.prepareStatement("DELETE FROM reel_likes WHERE post_id = ? AND user_id = ?").use { ps ->
                ps.setObject(1, postId)
                ps.setObject(2, userId)
                ps.executeUpdate()
            }
            val newCount = conn.prepareStatement(
                "UPDATE posts SET likes_count = GREATEST(0, likes_count - 1), updated_at = NOW() WHERE id = ? RETURNING likes_count"
            ).use { ps ->
                ps.setObject(1, postId)
                ps.executeQuery().use { if (it.next()) it.getLong(1) else 0L }
            }
            return@withServiceTx LikeMutationResult(postId = postId, isLiked = false, likesCount = newCount)
        }

        val risk = evaluateRiskInTx(conn, "LIKE", postId, userId, deviceId, ipHash, 0L)
        val eligible = risk.decision == ReelsBotRiskEngine.DECISION_VERIFIED
        recordRiskEvent(conn, "LIKE", postId, userId, deviceId, ipHash, risk)

        conn.prepareStatement(
            "INSERT INTO reel_likes (post_id, user_id, monetization_eligible, created_at) VALUES (?, ?, ?, NOW()) ON CONFLICT DO NOTHING"
        ).use { ps ->
            ps.setObject(1, postId)
            ps.setObject(2, userId)
            ps.setBoolean(3, eligible)
            ps.executeUpdate()
        }
        val newCount = conn.prepareStatement(
            "UPDATE posts SET likes_count = likes_count + 1, updated_at = NOW() WHERE id = ? RETURNING likes_count"
        ).use { ps ->
            ps.setObject(1, postId)
            ps.executeQuery().use { if (it.next()) it.getLong(1) else 1L }
        }
        bumpUserInterest(conn, userId, postId, 1.4)
        LikeMutationResult(postId = postId, isLiked = true, likesCount = newCount)
    }

    fun toggleSave(userId: UUID, postId: UUID): SaveMutationResult = withServiceTx { conn ->
        val exists = conn.prepareStatement("SELECT 1 FROM reel_saves WHERE post_id = ? AND user_id = ?").use { ps ->
            ps.setObject(1, postId)
            ps.setObject(2, userId)
            ps.executeQuery().use { it.next() }
        }
        if (exists) {
            conn.prepareStatement("DELETE FROM reel_saves WHERE post_id = ? AND user_id = ?").use { ps ->
                ps.setObject(1, postId)
                ps.setObject(2, userId)
                ps.executeUpdate()
            }
            val c = conn.prepareStatement(
                "UPDATE posts SET saves_count = GREATEST(0, saves_count - 1), updated_at = NOW() WHERE id = ? RETURNING saves_count"
            ).use { ps ->
                ps.setObject(1, postId)
                ps.executeQuery().use { if (it.next()) it.getLong(1) else 0L }
            }
            return@withServiceTx SaveMutationResult(postId, false, c)
        }
        conn.prepareStatement(
            "INSERT INTO reel_saves (post_id, user_id, created_at) VALUES (?, ?, NOW()) ON CONFLICT DO NOTHING"
        ).use { ps ->
            ps.setObject(1, postId)
            ps.setObject(2, userId)
            ps.executeUpdate()
        }
        val c = conn.prepareStatement(
            "UPDATE posts SET saves_count = saves_count + 1, updated_at = NOW() WHERE id = ? RETURNING saves_count"
        ).use { ps ->
            ps.setObject(1, postId)
            ps.executeQuery().use { if (it.next()) it.getLong(1) else 1L }
        }
        bumpUserInterest(conn, userId, postId, 2.0)
        SaveMutationResult(postId, true, c)
    }

    fun recordShare(userId: UUID, postId: UUID, channel: String): Long = withServiceTx { conn ->
        conn.prepareStatement(
            "INSERT INTO reel_shares (id, post_id, user_id, channel, created_at) VALUES (?, ?, ?, ?, NOW())"
        ).use { ps ->
            ps.setObject(1, UUID.randomUUID())
            ps.setObject(2, postId)
            ps.setObject(3, userId)
            ps.setString(4, channel.take(32).ifBlank { "SYSTEM" })
            ps.executeUpdate()
        }
        val c = conn.prepareStatement(
            "UPDATE posts SET shares_count = shares_count + 1, updated_at = NOW() WHERE id = ? RETURNING shares_count"
        ).use { ps ->
            ps.setObject(1, postId)
            ps.executeQuery().use { if (it.next()) it.getLong(1) else 1L }
        }
        bumpUserInterest(conn, userId, postId, 2.2)
        c
    }

    fun toggleFollow(followerId: UUID, targetUserId: UUID): Boolean = withServiceTx { conn ->
        if (followerId == targetUserId) return@withServiceTx false
        val exists = conn.prepareStatement(
            "SELECT 1 FROM user_follows WHERE follower_id = ? AND followee_id = ?"
        ).use { ps ->
            ps.setObject(1, followerId)
            ps.setObject(2, targetUserId)
            ps.executeQuery().use { it.next() }
        }
        if (exists) {
            conn.prepareStatement("DELETE FROM user_follows WHERE follower_id = ? AND followee_id = ?").use { ps ->
                ps.setObject(1, followerId)
                ps.setObject(2, targetUserId)
                ps.executeUpdate()
            }
            false
        } else {
            conn.prepareStatement(
                "INSERT INTO user_follows (follower_id, followee_id, created_at) VALUES (?, ?, NOW()) ON CONFLICT DO NOTHING"
            ).use { ps ->
                ps.setObject(1, followerId)
                ps.setObject(2, targetUserId)
                ps.executeUpdate()
            }
            true
        }
    }

    // --- Watch Sessions & Verified Monetizable Views ---

    fun startWatchSession(
        viewerUserId: UUID,
        postId: UUID,
        sessionToken: String,
        sessionTokenHash: String,
        deviceId: String,
        ipHash: String?
    ): WatchSessionCreated? = withServiceTx { conn ->
        val durationMs = conn.prepareStatement(
            "SELECT COALESCE(pm.duration_ms, 0) FROM posts p LEFT JOIN post_media pm ON pm.post_id = p.id AND pm.media_kind = 'VIDEO' WHERE p.id = ? AND p.deleted_at IS NULL LIMIT 1"
        ).use { ps ->
            ps.setObject(1, postId)
            ps.executeQuery().use { if (it.next()) it.getLong(1) else return@withServiceTx null }
        }
        val sessionId = UUID.randomUUID()
        conn.prepareStatement(
            """
            INSERT INTO reel_watch_sessions (
                id, post_id, viewer_user_id, session_token_hash, device_id, ip_hash,
                video_duration_ms, last_heartbeat_at, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, NOW(), NOW())
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, sessionId)
            ps.setObject(2, postId)
            ps.setObject(3, viewerUserId)
            ps.setString(4, sessionTokenHash)
            ps.setString(5, deviceId.take(128))
            ps.setString(6, ipHash)
            ps.setLong(7, durationMs)
            ps.executeUpdate()
        }
        WatchSessionCreated(
            sessionId = sessionId,
            sessionToken = sessionToken,
            thresholdMs = ReelsViewVerifier.requiredViewThresholdMs(durationMs)
        )
    }

    fun recordWatchHeartbeat(
        viewerUserId: UUID,
        sessionId: UUID,
        sessionTokenHash: String,
        reportedWatchDeltaMs: Long,
        playbackRate: Double,
        completedHint: Boolean,
        replayed: Boolean
    ): WatchHeartbeatResult? = withServiceTx { conn ->
        val row = conn.prepareStatement(
            """
            SELECT post_id, device_id, ip_hash, video_duration_ms, verified_watch_ms,
                   counted_view, last_heartbeat_at
            FROM reel_watch_sessions
            WHERE id = ? AND viewer_user_id = ? AND session_token_hash = ?
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, sessionId)
            ps.setObject(2, viewerUserId)
            ps.setString(3, sessionTokenHash)
            ps.executeQuery().use {
                if (!it.next()) return@withServiceTx null
                arrayOf(
                    it.getObject("post_id") as UUID,
                    it.getString("device_id").orEmpty(),
                    it.getString("ip_hash"),
                    it.getLong("video_duration_ms"),
                    it.getLong("verified_watch_ms"),
                    it.getBoolean("counted_view"),
                    it.getTimestamp("last_heartbeat_at").toInstant()
                )
            }
        }
        val postId = row[0] as UUID
        val deviceId = row[1] as String
        val ipHash = row[2] as String?
        val durationMs = row[3] as Long
        val prevVerifiedMs = row[4] as Long
        val alreadyCounted = row[5] as Boolean
        val lastBeat = row[6] as Instant
        val elapsedWallMs = Duration.between(lastBeat, Instant.now()).toMillis().coerceAtLeast(0L)

        val eval = ReelsViewVerifier.evaluateHeartbeat(
            videoDurationMs = durationMs,
            previousVerifiedWatchMs = prevVerifiedMs,
            elapsedWallClockMs = elapsedWallMs,
            reportedWatchDeltaMs = reportedWatchDeltaMs,
            playbackRate = playbackRate,
            completedHint = completedHint
        )

        var countedNewView = false
        var monStatus = "PENDING"
        if (eval.qualifiesForUniqueView && !alreadyCounted) {
            val risk = evaluateRiskInTx(conn, "VIEW", postId, viewerUserId, deviceId, ipHash, eval.newVerifiedWatchMs)
            monStatus = risk.decision
            val eligible = risk.decision == ReelsBotRiskEngine.DECISION_VERIFIED
            recordRiskEvent(conn, "VIEW", postId, viewerUserId, deviceId, ipHash, risk)

            val inserted = conn.prepareStatement(
                """
                INSERT INTO reel_views (
                    post_id, viewer_user_id, first_verified_at, total_verified_watch_ms,
                    replay_count, completed_once, monetization_eligible, updated_at
                ) VALUES (?, ?, NOW(), ?, ?, ?, ?, NOW())
                ON CONFLICT (post_id, viewer_user_id) DO NOTHING
                """.trimIndent()
            ).use { ps ->
                ps.setObject(1, postId)
                ps.setObject(2, viewerUserId)
                ps.setLong(3, eval.newVerifiedWatchMs)
                ps.setInt(4, if (replayed) 1 else 0)
                ps.setBoolean(5, eval.completed)
                ps.setBoolean(6, eligible)
                ps.executeUpdate() > 0
            }
            if (inserted) {
                countedNewView = true
                conn.prepareStatement(
                    "UPDATE posts SET views_count = views_count + 1, verified_watch_ms = verified_watch_ms + ?, updated_at = NOW() WHERE id = ?"
                ).use { ps ->
                    ps.setLong(1, eval.newVerifiedWatchMs)
                    ps.setObject(2, postId)
                    ps.executeUpdate()
                }
                bumpUserInterest(conn, viewerUserId, postId, if (eval.completed) 1.5 else 0.7)
            }
        } else if (eval.acceptedWatchDeltaMs > 0L) {
            conn.prepareStatement(
                """
                UPDATE reel_views
                SET total_verified_watch_ms = total_verified_watch_ms + ?,
                    replay_count = replay_count + ?,
                    completed_once = completed_once OR ?,
                    updated_at = NOW()
                WHERE post_id = ? AND viewer_user_id = ?
                """.trimIndent()
            ).use { ps ->
                ps.setLong(1, eval.acceptedWatchDeltaMs)
                ps.setInt(2, if (replayed) 1 else 0)
                ps.setBoolean(3, eval.completed)
                ps.setObject(4, postId)
                ps.setObject(5, viewerUserId)
                ps.executeUpdate()
            }
            conn.prepareStatement(
                "UPDATE posts SET verified_watch_ms = verified_watch_ms + ? WHERE id = ?"
            ).use { ps ->
                ps.setLong(1, eval.acceptedWatchDeltaMs)
                ps.setObject(2, postId)
                ps.executeUpdate()
            }
        }

        conn.prepareStatement(
            """
            UPDATE reel_watch_sessions
            SET reported_watch_ms = reported_watch_ms + ?,
                verified_watch_ms = ?,
                replay_count = replay_count + ?,
                completed = completed OR ?,
                counted_view = counted_view OR ?,
                monetization_status = CASE WHEN monetization_status = 'PENDING' AND ? <> 'PENDING' THEN ? ELSE monetization_status END,
                last_heartbeat_at = NOW()
            WHERE id = ?
            """.trimIndent()
        ).use { ps ->
            ps.setLong(1, reportedWatchDeltaMs.coerceAtLeast(0L))
            ps.setLong(2, eval.newVerifiedWatchMs)
            ps.setInt(3, if (replayed) 1 else 0)
            ps.setBoolean(4, eval.completed)
            ps.setBoolean(5, eval.qualifiesForUniqueView)
            ps.setString(6, monStatus)
            ps.setString(7, monStatus)
            ps.setObject(8, sessionId)
            ps.executeUpdate()
        }

        val currentViews = conn.prepareStatement("SELECT views_count FROM posts WHERE id = ?").use { ps ->
            ps.setObject(1, postId)
            ps.executeQuery().use { if (it.next()) it.getLong(1) else 0L }
        }
        WatchHeartbeatResult(
            postId = postId,
            viewsCount = currentViews,
            verifiedWatchMs = eval.newVerifiedWatchMs,
            countedNewView = countedNewView,
            completed = eval.completed
        )
    }

    private fun evaluateRiskInTx(
        conn: Connection,
        eventType: String,
        postId: UUID,
        actorUserId: UUID,
        deviceId: String,
        ipHash: String?,
        verifiedWatchMs: Long
    ): BotRiskDecision {
        var ageHours = 720L
        var isVerified = false
        conn.prepareStatement("SELECT created_at, is_verified FROM users WHERE id = ?").use { ps ->
            ps.setObject(1, actorUserId)
            ps.executeQuery().use { rs ->
                if (rs.next()) {
                    ageHours = Duration.between(rs.getTimestamp("created_at").toInstant(), Instant.now()).toHours().coerceAtLeast(0L)
                    isVerified = rs.getBoolean("is_verified")
                }
            }
        }
        val actorLastMin = countRecentRisk(conn, eventType, "actor_user_id = ?", actorUserId, "1 minute")
        val deviceLastMin = if (deviceId.isNotBlank()) {
            conn.prepareStatement(
                "SELECT COUNT(*) FROM reel_bot_risk_events WHERE event_type = ? AND device_id = ? AND created_at >= NOW() - INTERVAL '1 minute'"
            ).use { ps ->
                ps.setString(1, eventType)
                ps.setString(2, deviceId)
                ps.executeQuery().use { if (it.next()) it.getInt(1) else 0 }
            }
        } else 0
        val ipLastMin = if (!ipHash.isNullOrBlank()) {
            conn.prepareStatement(
                "SELECT COUNT(*) FROM reel_bot_risk_events WHERE event_type = ? AND ip_hash = ? AND created_at >= NOW() - INTERVAL '1 minute'"
            ).use { ps ->
                ps.setString(1, eventType)
                ps.setString(2, ipHash)
                ps.executeQuery().use { if (it.next()) it.getInt(1) else 0 }
            }
        } else 0
        var totalLastHr = 0
        var uniqueLastHr = 0
        conn.prepareStatement(
            "SELECT COUNT(*), COUNT(DISTINCT actor_user_id) FROM reel_bot_risk_events WHERE event_type = ? AND post_id = ? AND created_at >= NOW() - INTERVAL '1 hour'"
        ).use { ps ->
            ps.setString(1, eventType)
            ps.setObject(2, postId)
            ps.executeQuery().use { rs ->
                if (rs.next()) {
                    totalLastHr = rs.getInt(1)
                    uniqueLastHr = rs.getInt(2)
                }
            }
        }
        return ReelsBotRiskEngine.evaluate(
            BotRiskSignals(
                eventType = eventType,
                accountAgeHours = ageHours,
                isVerifiedAccount = isVerified,
                actorEventsLastMinute = actorLastMin,
                sameIpEventsLastMinute = ipLastMin,
                sameDeviceEventsLastMinute = deviceLastMin,
                uniqueActorsOnPostLastHour = uniqueLastHr,
                totalEventsOnPostLastHour = totalLastHr,
                verifiedWatchMsOnPost = verifiedWatchMs,
                videoDurationMs = 0L
            )
        )
    }

    private fun countRecentRisk(conn: Connection, eventType: String, whereCol: String, id: UUID, interval: String): Int =
        conn.prepareStatement(
            "SELECT COUNT(*) FROM reel_bot_risk_events WHERE event_type = ? AND $whereCol AND created_at >= NOW() - INTERVAL '$interval'"
        ).use { ps ->
            ps.setString(1, eventType)
            ps.setObject(2, id)
            ps.executeQuery().use { if (it.next()) it.getInt(1) else 0 }
        }

    private fun recordRiskEvent(
        conn: Connection,
        eventType: String,
        postId: UUID,
        actorUserId: UUID,
        deviceId: String,
        ipHash: String?,
        decision: BotRiskDecision
    ) {
        val reasonsJson = decision.triggeredReasons.joinToString(",") { "\"${it.replace("\"", "")}\"" }
        conn.prepareStatement(
            """
            INSERT INTO reel_bot_risk_events (
                id, event_type, post_id, actor_user_id, device_id, ip_hash,
                risk_score, confidence_level, viral_burst_detected, decision, signals_json, created_at
            ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW())
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, UUID.randomUUID())
            ps.setString(2, eventType)
            ps.setObject(3, postId)
            ps.setObject(4, actorUserId)
            ps.setString(5, deviceId.take(128).ifBlank { null })
            ps.setString(6, ipHash)
            ps.setDouble(7, decision.riskScore)
            ps.setDouble(8, decision.confidenceLevel)
            ps.setBoolean(9, decision.viralBurstDetected)
            ps.setString(10, decision.decision)
            ps.setString(11, "{\"reasons\":[$reasonsJson]}")
            ps.executeUpdate()
        }
    }

    // --- Viewer Feedback & Creator Controls ---

    fun recordFeedback(userId: UUID, postId: UUID, type: String) = withUserRls(userId) { conn ->
        val safeType = if (type.equals("LESS_SIMILAR", ignoreCase = true)) "LESS_SIMILAR" else "NOT_INTERESTED"
        conn.prepareStatement(
            """
            INSERT INTO reel_feedback (id, user_id, post_id, feedback_type, created_at)
            VALUES (?, ?, ?, ?, NOW())
            ON CONFLICT (user_id, post_id, feedback_type) DO NOTHING
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, UUID.randomUUID())
            ps.setObject(2, userId)
            ps.setObject(3, postId)
            ps.setString(4, safeType)
            ps.executeUpdate()
        }
        bumpUserInterest(conn, userId, postId, if (safeType == "NOT_INTERESTED") -2.2 else -1.2)
    }

    fun hideCreator(userId: UUID, creatorUserId: UUID) = withUserRls(userId) { conn ->
        if (userId == creatorUserId) return@withUserRls
        conn.prepareStatement(
            """
            INSERT INTO reel_creator_preferences (user_id, creator_user_id, preference, created_at)
            VALUES (?, ?, 'HIDDEN', NOW())
            ON CONFLICT (user_id, creator_user_id) DO UPDATE SET preference = 'HIDDEN', created_at = NOW()
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, userId)
            ps.setObject(2, creatorUserId)
            ps.executeUpdate()
        }
    }

    fun blockUserFromReel(userId: UUID, targetUserId: UUID) = withServiceTx { conn ->
        if (userId == targetUserId) return@withServiceTx
        conn.prepareStatement(
            "INSERT INTO user_blocks (blocker_id, blocked_id, created_at) VALUES (?, ?, NOW()) ON CONFLICT DO NOTHING"
        ).use { ps ->
            ps.setObject(1, userId)
            ps.setObject(2, targetUserId)
            ps.executeUpdate()
        }
        conn.prepareStatement(
            "DELETE FROM user_follows WHERE (follower_id = ? AND followee_id = ?) OR (follower_id = ? AND followee_id = ?)"
        ).use { ps ->
            ps.setObject(1, userId); ps.setObject(2, targetUserId)
            ps.setObject(3, targetUserId); ps.setObject(4, userId)
            ps.executeUpdate()
        }
    }

    fun submitReport(userId: UUID, postId: UUID, reason: String, note: String) = withUserRls(userId) { conn ->
        val safeReason = reason.uppercase(Locale.US).takeIf { it in ReelsCatalog.VALID_REPORT_REASONS } ?: "OTHER"
        conn.prepareStatement(
            "INSERT INTO reel_reports (id, post_id, reporter_user_id, reason, note, status, created_at) VALUES (?, ?, ?, ?, ?, 'PENDING', NOW())"
        ).use { ps ->
            ps.setObject(1, UUID.randomUUID())
            ps.setObject(2, postId)
            ps.setObject(3, userId)
            ps.setString(4, safeReason)
            ps.setString(5, note.take(500))
            ps.executeUpdate()
        }
    }

    fun editOwnReel(
        ownerUserId: UUID,
        postId: UUID,
        caption: String?,
        allowComments: Boolean?,
        allowDownloads: Boolean?
    ): Boolean = withUserRls(ownerUserId) { conn ->
        val rows = conn.prepareStatement(
            """
            UPDATE posts
            SET caption = COALESCE(?, caption),
                allow_comments = COALESCE(?, allow_comments),
                allow_downloads = COALESCE(?, allow_downloads),
                updated_at = NOW()
            WHERE id = ? AND owner_user_id = ? AND deleted_at IS NULL
            """.trimIndent()
        ).use { ps ->
            ps.setString(1, caption?.take(5000))
            if (allowComments == null) ps.setNull(2, java.sql.Types.BOOLEAN) else ps.setBoolean(2, allowComments)
            if (allowDownloads == null) ps.setNull(3, java.sql.Types.BOOLEAN) else ps.setBoolean(3, allowDownloads)
            ps.setObject(4, postId)
            ps.setObject(5, ownerUserId)
            ps.executeUpdate()
        }
        rows > 0
    }

    fun changeOwnReelAudience(ownerUserId: UUID, postId: UUID, visibility: String): Boolean = withUserRls(ownerUserId) { conn ->
        val safe = visibility.uppercase(Locale.US).takeIf { it in setOf("PUBLIC", "FRIENDS", "PRIVATE", "SUBSCRIBERS") }
            ?: return@withUserRls false
        conn.prepareStatement(
            "UPDATE posts SET visibility = ?, updated_at = NOW() WHERE id = ? AND owner_user_id = ? AND deleted_at IS NULL"
        ).use { ps ->
            ps.setString(1, safe)
            ps.setObject(2, postId)
            ps.setObject(3, ownerUserId)
            ps.executeUpdate() > 0
        }
    }

    fun togglePinOwnReel(ownerUserId: UUID, postId: UUID): Pair<Boolean, String?> = withUserRls(ownerUserId) { conn ->
        val currentlyPinned = conn.prepareStatement(
            "SELECT is_pinned_on_profile FROM posts WHERE id = ? AND owner_user_id = ? AND deleted_at IS NULL"
        ).use { ps ->
            ps.setObject(1, postId)
            ps.setObject(2, ownerUserId)
            ps.executeQuery().use { if (it.next()) it.getBoolean(1) else return@withUserRls false to "NOT_FOUND" }
        }
        if (currentlyPinned) {
            conn.prepareStatement(
                "UPDATE posts SET is_pinned_on_profile = FALSE, pinned_at = NULL, updated_at = NOW() WHERE id = ? AND owner_user_id = ?"
            ).use { ps ->
                ps.setObject(1, postId); ps.setObject(2, ownerUserId); ps.executeUpdate()
            }
            return@withUserRls false to null
        }
        val pinnedCount = conn.prepareStatement(
            "SELECT COUNT(*) FROM posts WHERE owner_user_id = ? AND is_pinned_on_profile = TRUE AND deleted_at IS NULL"
        ).use { ps ->
            ps.setObject(1, ownerUserId)
            ps.executeQuery().use { if (it.next()) it.getInt(1) else 0 }
        }
        if (pinnedCount >= ReelsCatalog.MAX_PROFILE_PINNED_REELS) {
            return@withUserRls false to "PIN_LIMIT"
        }
        conn.prepareStatement(
            "UPDATE posts SET is_pinned_on_profile = TRUE, pinned_at = NOW(), updated_at = NOW() WHERE id = ? AND owner_user_id = ?"
        ).use { ps ->
            ps.setObject(1, postId); ps.setObject(2, ownerUserId); ps.executeUpdate()
        }
        true to null
    }

    fun deleteOwnReel(ownerUserId: UUID, postId: UUID): Boolean = withUserRls(ownerUserId) { conn ->
        conn.prepareStatement(
            "UPDATE posts SET deleted_at = NOW(), publish_state = 'REMOVED', is_pinned_on_profile = FALSE, updated_at = NOW() WHERE id = ? AND owner_user_id = ? AND deleted_at IS NULL"
        ).use { ps ->
            ps.setObject(1, postId)
            ps.setObject(2, ownerUserId)
            ps.executeUpdate() > 0
        }
    }

    fun getDownloadKeyIfAllowed(viewerUserId: UUID, postId: UUID): Pair<String?, String> = withServiceTx { conn ->
        conn.prepareStatement(
            """
            SELECT p.owner_user_id, p.allow_downloads, p.visibility, pm.processed_media_key, pm.original_storage_key
            FROM posts p
            LEFT JOIN LATERAL (
                SELECT * FROM post_media pm0 WHERE pm0.post_id = p.id AND pm0.media_kind = 'VIDEO' ORDER BY pm0.sort_order ASC LIMIT 1
            ) pm ON TRUE
            WHERE p.id = ? AND p.deleted_at IS NULL AND p.publish_state = 'PUBLISHED'
            """.trimIndent()
        ).use { ps ->
            ps.setObject(1, postId)
            ps.executeQuery().use { rs ->
                if (!rs.next()) return@withServiceTx null to "NOT_FOUND"
                val ownerId = rs.getObject("owner_user_id") as UUID
                val allowDl = rs.getBoolean("allow_downloads")
                if (ownerId != viewerUserId && !allowDl) return@withServiceTx null to "DOWNLOAD_DISABLED"
                val key = rs.getString("processed_media_key") ?: rs.getString("original_storage_key")
                key to "OK"
            }
        }
    }
}
