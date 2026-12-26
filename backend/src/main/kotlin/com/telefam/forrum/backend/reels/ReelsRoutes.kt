package com.telefam.forrum.backend.reels

import com.telefam.forrum.backend.ApiErrorResponse
import com.telefam.forrum.backend.auth.AuthDatabase
import com.telefam.forrum.backend.auth.RateLimitDecision
import com.telefam.forrum.backend.contacts.AvatarUrlSigner
import com.telefam.forrum.backend.posts.PostStorageService
import com.telefam.forrum.backend.security.CryptoService
import com.telefam.forrum.backend.security.JwtService
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.origin
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

@Serializable
data class InterestOptionDto(val slug: String, val label: String)

@Serializable
data class UserInterestsResponse(
    val completedOnboarding: Boolean,
    val selectedSlugs: List<String>,
    val options: List<InterestOptionDto>,
    val minRequired: Int = ReelsCatalog.MIN_ONBOARDING_INTERESTS
)

@Serializable
data class SaveInterestsRequest(val slugs: List<String>)

@Serializable
data class ReelItemDto(
    val postId: String,
    val ownerUserId: String,
    val ownerDisplayName: String,
    val ownerUsername: String,
    val ownerAvatarUrl: String? = null,
    val ownerIsVerified: Boolean = false,
    val isFollowingCreator: Boolean = false,
    val hasActivePublicStory: Boolean = false,
    val hasUnseenPublicStory: Boolean = false,
    val caption: String = "",
    val visibility: String = "PUBLIC",
    val allowComments: Boolean = true,
    val allowDownloads: Boolean = true,
    val musicTitle: String? = null,
    val musicArtist: String? = null,
    val musicPreviewUrl: String? = null,
    val mediaUrl: String? = null,
    val hlsUrl: String? = null,
    val thumbnailUrl: String? = null,
    val captionVttUrl: String? = null,
    val qualitiesJson: String = "[]",
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val likesCount: Long = 0L,
    val commentsCount: Long = 0L,
    val sharesCount: Long = 0L,
    val savesCount: Long = 0L,
    val viewsCount: Long = 0L,
    val isLiked: Boolean = false,
    val isSaved: Boolean = false,
    val isPinnedOnProfile: Boolean = false,
    val topics: List<String> = emptyList(),
    val attributedOwnerName: String? = null,
    val attributedOwnerUsername: String? = null,
    val shareUrl: String = "",
    val createdAtEpochMs: Long = 0L
)

@Serializable
data class ReelsFeedResponse(
    val items: List<ReelItemDto>,
    val mode: String,
    val hasMore: Boolean = false
)

@Serializable
data class ReelSearchSuggestionDto(
    val text: String,
    val kind: String,
    val subtitle: String = "",
    val targetUserId: String? = null,
    val avatarUrl: String? = null,
    val isVerified: Boolean = false
)

@Serializable
data class ReelSearchSuggestionsResponse(val suggestions: List<ReelSearchSuggestionDto>)

@Serializable
data class ProfileVideoTileDto(
    val postId: String,
    val ownerUserId: String,
    val thumbnailUrl: String? = null,
    val mediaUrl: String? = null,
    val hlsUrl: String? = null,
    val viewsCount: Long = 0L,
    val likesCount: Long = 0L,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val isPinnedOnProfile: Boolean = false,
    val visibility: String = "PUBLIC",
    val createdAtEpochMs: Long = 0L
)

@Serializable
data class ProfileVideosResponse(val items: List<ProfileVideoTileDto>)

@Serializable
data class LikeResponse(val postId: String, val isLiked: Boolean, val likesCount: Long)

@Serializable
data class SaveResponse(val postId: String, val isSaved: Boolean, val savesCount: Long)

@Serializable
data class ShareRequest(val channel: String = "SYSTEM")

@Serializable
data class ShareResponse(val postId: String, val sharesCount: Long, val shareUrl: String)

@Serializable
data class FollowToggleResponse(val targetUserId: String, val isFollowing: Boolean)

@Serializable
data class WatchStartResponse(val sessionId: String, val sessionToken: String, val thresholdMs: Long)

@Serializable
data class WatchHeartbeatRequest(
    val sessionToken: String,
    val reportedWatchDeltaMs: Long,
    val playbackRate: Double = 1.0,
    val completed: Boolean = false,
    val replayed: Boolean = false
)

@Serializable
data class WatchHeartbeatResponse(
    val postId: String,
    val viewsCount: Long,
    val verifiedWatchMs: Long,
    val countedNewView: Boolean,
    val completed: Boolean
)

@Serializable
data class DownloadUrlResponse(val postId: String, val downloadUrl: String)

@Serializable
data class FeedbackRequest(val type: String) // NOT_INTERESTED or LESS_SIMILAR

@Serializable
data class ReportReelRequest(val reason: String, val note: String = "")

@Serializable
data class EditReelRequest(
    val caption: String? = null,
    val allowComments: Boolean? = null,
    val allowDownloads: Boolean? = null
)

@Serializable
data class AudienceRequest(val visibility: String)

@Serializable
data class PinResponse(val postId: String, val isPinned: Boolean)

@Serializable
data class ReelsWsDelta(
    val type: String, // STATS_UPDATE, FOLLOW_UPDATE, DELETED, PIN_UPDATE, CACHE_HINT
    val postId: String? = null,
    val targetUserId: String? = null,
    val likesCount: Long? = null,
    val savesCount: Long? = null,
    val sharesCount: Long? = null,
    val viewsCount: Long? = null,
    val isFollowing: Boolean? = null,
    val isPinned: Boolean? = null
)

fun Application.installReelsRoutes(
    authDb: AuthDatabase,
    reelsDb: ReelsDatabase,
    storage: PostStorageService,
    wsHub: ReelsWebSocketHub,
    jwtService: JwtService,
    crypto: CryptoService,
    publicBaseUrl: String,
    avatarUrlSigner: AvatarUrlSigner
) {
    val secureRandom = SecureRandom()
    val json = Json { encodeDefaults = false }

    fun authenticateHeader(call: ApplicationCall): UUID? {
        val header = call.request.header(HttpHeaders.Authorization) ?: return null
        if (!header.startsWith("Bearer ", ignoreCase = true)) return null
        val token = header.removePrefix("Bearer ").removePrefix("bearer ").trim()
        return jwtService.verifyAccessClaims(token)?.userId
    }

    suspend fun allowLimit(call: ApplicationCall, scope: String, userId: UUID, windowSec: Long, maxReq: Int): Boolean {
        val keyHash = crypto.hmacSha256Hex("usr:$userId:$scope")
        return when (authDb.consumeApiRateLimit(scope, keyHash, windowSec, maxReq)) {
            RateLimitDecision.Allowed -> true
            is RateLimitDecision.Blocked -> {
                call.respond(HttpStatusCode.TooManyRequests, ApiErrorResponse("RATE_LIMITED", "Too many requests."))
                false
            }
        }
    }

    fun toDto(r: ReelItemRecord): ReelItemDto = ReelItemDto(
        postId = r.postId.toString(),
        ownerUserId = r.ownerUserId.toString(),
        ownerDisplayName = r.ownerDisplayName,
        ownerUsername = r.ownerUsername,
        ownerAvatarUrl = r.ownerAvatarKey?.let { avatarUrlSigner.signAvatarUrl(publicBaseUrl, it)?.url },
        ownerIsVerified = r.ownerIsVerified,
        isFollowingCreator = r.isFollowingCreator,
        hasActivePublicStory = r.hasActivePublicStory,
        hasUnseenPublicStory = r.hasUnseenPublicStory,
        caption = r.caption,
        visibility = r.visibility,
        allowComments = r.allowComments,
        allowDownloads = r.allowDownloads,
        musicTitle = r.musicTitle,
        musicArtist = r.musicArtist,
        musicPreviewUrl = r.musicPreviewUrl,
        mediaUrl = r.mediaKey?.let { storage.signReadUrl(it, 1800L)?.url },
        hlsUrl = r.hlsPlaylistKey?.let { storage.signReadUrl(it, 1800L)?.url },
        thumbnailUrl = r.thumbnailKey?.let { storage.signReadUrl(it, 1800L)?.url },
        captionVttUrl = r.captionVttKey?.let { storage.signReadUrl(it, 1800L)?.url },
        qualitiesJson = r.qualitiesJson,
        width = r.width,
        height = r.height,
        durationMs = r.durationMs,
        likesCount = r.likesCount,
        commentsCount = r.commentsCount,
        sharesCount = r.sharesCount,
        savesCount = r.savesCount,
        viewsCount = r.viewsCount,
        isLiked = r.isLiked,
        isSaved = r.isSaved,
        isPinnedOnProfile = r.isPinnedOnProfile,
        topics = r.topics,
        attributedOwnerName = r.attributedOwnerName,
        attributedOwnerUsername = r.attributedOwnerUsername,
        shareUrl = "$publicBaseUrl/r/${r.postId}",
        createdAtEpochMs = r.createdAtEpochMs
    )

    fun toTileDto(t: ProfileVideoTileRecord): ProfileVideoTileDto = ProfileVideoTileDto(
        postId = t.postId.toString(),
        ownerUserId = t.ownerUserId.toString(),
        thumbnailUrl = t.thumbnailKey?.let { storage.signReadUrl(it, 1800L)?.url },
        mediaUrl = t.mediaKey?.let { storage.signReadUrl(it, 1800L)?.url },
        hlsUrl = t.hlsPlaylistKey?.let { storage.signReadUrl(it, 1800L)?.url },
        viewsCount = t.viewsCount,
        likesCount = t.likesCount,
        durationMs = t.durationMs,
        width = t.width,
        height = t.height,
        isPinnedOnProfile = t.isPinnedOnProfile,
        visibility = t.visibility,
        createdAtEpochMs = t.createdAtEpochMs
    )

    fun requestIpHash(call: ApplicationCall): String? {
        val raw = call.request.header("X-Forwarded-For")?.substringBefore(",")?.trim()
            ?: call.request.origin.remoteAddress
        return raw.takeIf { it.isNotBlank() }?.let { crypto.hmacSha256Hex("ip:$it") }
    }

    fun requestDeviceId(call: ApplicationCall): String =
        call.request.header("X-Device-Id")?.take(128).orEmpty()

    routing {
        route("/v1/reels") {

            // Authenticated WebSocket for real-time deltas & weak-network cache-warm triggers.
            webSocket("/ws") {
                val bearer = call.request.header(HttpHeaders.Authorization)
                    ?.removePrefix("Bearer ")?.removePrefix("bearer ")?.trim()
                val token = bearer ?: call.request.queryParameters["token"].orEmpty()
                val userId = jwtService.verifyAccessClaims(token)?.userId
                if (userId == null) {
                    close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Unauthorized"))
                    return@webSocket
                }
                val socketId = wsHub.register(userId, this)
                try {
                    // Send initial reconnect cache hint so client silently warms upcoming videos.
                    val hint = ReelsWsDelta(type = "CACHE_HINT")
                    send(Frame.Text(json.encodeToString(hint)))
                    for (frame in incoming) {
                        if (frame is Frame.Text && frame.readText() == "PING") {
                            send(Frame.Text("PONG"))
                        }
                    }
                } finally {
                    wsHub.unregister(userId, socketId)
                }
            }

            // 1. Onboarding interests.
            get("/interests") {
                val userId = authenticateHeader(call)
                    ?: return@get call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_INTERESTS_USER", userId, 60L, 60)) return@get
                val (completed, selected) = reelsDb.getUserInterests(userId)
                call.respond(
                    HttpStatusCode.OK,
                    UserInterestsResponse(
                        completedOnboarding = completed,
                        selectedSlugs = selected,
                        options = ReelsCatalog.INTEREST_OPTIONS.map { InterestOptionDto(it.slug, it.label) }
                    )
                )
            }

            put("/interests") {
                val userId = authenticateHeader(call)
                    ?: return@put call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_INTERESTS_USER", userId, 60L, 30)) return@put
                val req = runCatching { call.receive<SaveInterestsRequest>() }.getOrNull()
                    ?: return@put call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid request."))
                val saved = reelsDb.saveUserInterests(userId, req.slugs)
                if (saved.size < ReelsCatalog.MIN_ONBOARDING_INTERESTS) {
                    return@put call.respond(
                        HttpStatusCode.BadRequest,
                        ApiErrorResponse("MIN_INTERESTS", "Select at least ${ReelsCatalog.MIN_ONBOARDING_INTERESTS} interests.")
                    )
                }
                call.respond(
                    HttpStatusCode.OK,
                    UserInterestsResponse(
                        completedOnboarding = true,
                        selectedSlugs = saved,
                        options = ReelsCatalog.INTEREST_OPTIONS.map { InterestOptionDto(it.slug, it.label) }
                    )
                )
            }

            // 2. Ranked feed (For You / Following).
            get("/feed") {
                val userId = authenticateHeader(call)
                    ?: return@get call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_FEED_USER", userId, 60L, 120)) return@get
                val mode = call.request.queryParameters["mode"]?.uppercase()?.takeIf { it == "FOLLOWING" } ?: "FOR_YOU"
                val limit = call.request.queryParameters["limit"]?.toIntOrNull()?.coerceIn(1, ReelsCatalog.MAX_FEED_PAGE_SIZE) ?: 15
                val excludeIds = call.request.queryParameters["exclude"]
                    ?.split(",")
                    ?.mapNotNull { runCatching { UUID.fromString(it.trim()) }.getOrNull() }
                    ?.toSet()
                    .orEmpty()
                val startPostId = call.request.queryParameters["startPostId"]
                    ?.let { runCatching { UUID.fromString(it) }.getOrNull() }

                val items = reelsDb.fetchReelsFeed(userId, mode, limit, excludeIds, startPostId)
                call.respond(
                    HttpStatusCode.OK,
                    ReelsFeedResponse(
                        items = items.map(::toDto),
                        mode = mode,
                        hasMore = items.size >= limit
                    )
                )
            }

            // 3. Search suggestions & results.
            get("/search/suggestions") {
                val userId = authenticateHeader(call)
                    ?: return@get call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_SEARCH_USER", userId, 60L, 120)) return@get
                val q = call.request.queryParameters["q"].orEmpty()
                val list = reelsDb.searchSuggestions(userId, q).map {
                    ReelSearchSuggestionDto(
                        text = it.text,
                        kind = it.kind,
                        subtitle = it.subtitle,
                        targetUserId = it.targetUserId?.toString(),
                        avatarUrl = it.avatarKey?.let { k -> avatarUrlSigner.signAvatarUrl(publicBaseUrl, k)?.url },
                        isVerified = it.isVerified
                    )
                }
                call.respond(HttpStatusCode.OK, ReelSearchSuggestionsResponse(list))
            }

            get("/search") {
                val userId = authenticateHeader(call)
                    ?: return@get call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_SEARCH_USER", userId, 60L, 90)) return@get
                val q = call.request.queryParameters["q"].orEmpty()
                val limit = call.request.queryParameters["limit"]?.toIntOrNull()?.coerceIn(1, 40) ?: 24
                val items = reelsDb.searchReels(userId, q, limit)
                call.respond(HttpStatusCode.OK, ReelsFeedResponse(items = items.map(::toDto), mode = "SEARCH", hasMore = false))
            }

            // 4. Profile Videos & Saved Grids.
            get("/users/{targetUserId}/videos") {
                val userId = authenticateHeader(call)
                    ?: return@get call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_FEED_USER", userId, 60L, 120)) return@get
                val targetId = runCatching { UUID.fromString(call.parameters["targetUserId"]) }.getOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid user ID."))
                val savedOnly = call.request.queryParameters["saved"]?.toBooleanStrictOrNull() ?: false
                if (savedOnly && targetId != userId) {
                    return@get call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("FORBIDDEN", "Private saved list."))
                }
                val tiles = reelsDb.getUserProfileVideos(userId, targetId, savedOnly)
                call.respond(HttpStatusCode.OK, ProfileVideosResponse(tiles.map(::toTileDto)))
            }

            // 5. Follow toggle (synced across Reels, Contacts & Profiles).
            post("/users/{targetUserId}/follow") {
                val userId = authenticateHeader(call)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_ENGAGE_USER", userId, 60L, 90)) return@post
                val targetId = runCatching { UUID.fromString(call.parameters["targetUserId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid user ID."))
                val nowFollowing = reelsDb.toggleFollow(userId, targetId)
                wsHub.sendToUser(userId, json.encodeToString(ReelsWsDelta(type = "FOLLOW_UPDATE", targetUserId = targetId.toString(), isFollowing = nowFollowing)))
                call.respond(HttpStatusCode.OK, FollowToggleResponse(targetId.toString(), nowFollowing))
            }

            post("/users/{targetUserId}/block") {
                val userId = authenticateHeader(call)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_ENGAGE_USER", userId, 60L, 40)) return@post
                val targetId = runCatching { UUID.fromString(call.parameters["targetUserId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid user ID."))
                reelsDb.blockUserFromReel(userId, targetId)
                call.respond(HttpStatusCode.OK, mapOf("status" to "BLOCKED"))
            }

            post("/creators/{creatorId}/hide") {
                val userId = authenticateHeader(call)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_ENGAGE_USER", userId, 60L, 60)) return@post
                val creatorId = runCatching { UUID.fromString(call.parameters["creatorId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid creator ID."))
                reelsDb.hideCreator(userId, creatorId)
                call.respond(HttpStatusCode.OK, mapOf("status" to "HIDDEN"))
            }

            // 6. Watch heartbeat (placed before /{postId} routes).
            post("/watch/{sessionId}/heartbeat") {
                val userId = authenticateHeader(call)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_WATCH_USER", userId, 60L, 180)) return@post
                val sessionId = runCatching { UUID.fromString(call.parameters["sessionId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid session."))
                val req = runCatching { call.receive<WatchHeartbeatRequest>() }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid heartbeat."))
                val tokenHash = crypto.hmacSha256Hex("watch:${req.sessionToken}")
                val res = reelsDb.recordWatchHeartbeat(
                    viewerUserId = userId,
                    sessionId = sessionId,
                    sessionTokenHash = tokenHash,
                    reportedWatchDeltaMs = req.reportedWatchDeltaMs,
                    playbackRate = req.playbackRate,
                    completedHint = req.completed,
                    replayed = req.replayed
                ) ?: return@post call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Watch session expired."))
                if (res.countedNewView) {
                    wsHub.broadcast(json.encodeToString(ReelsWsDelta(type = "STATS_UPDATE", postId = res.postId.toString(), viewsCount = res.viewsCount)))
                }
                call.respond(
                    HttpStatusCode.OK,
                    WatchHeartbeatResponse(res.postId.toString(), res.viewsCount, res.verifiedWatchMs, res.countedNewView, res.completed)
                )
            }

            // 7. Single reel & per-reel mutations.
            get("/{postId}") {
                val userId = authenticateHeader(call)
                    ?: return@get call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_FEED_USER", userId, 60L, 120)) return@get
                val postId = runCatching { UUID.fromString(call.parameters["postId"]) }.getOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))
                val reel = reelsDb.getSingleReel(userId, postId)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Video unavailable."))
                call.respond(HttpStatusCode.OK, toDto(reel))
            }

            post("/{postId}/like") {
                val userId = authenticateHeader(call)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_ENGAGE_USER", userId, 60L, 120)) return@post
                val postId = runCatching { UUID.fromString(call.parameters["postId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))
                val res = reelsDb.toggleLike(userId, postId, requestDeviceId(call), requestIpHash(call))
                wsHub.broadcast(json.encodeToString(ReelsWsDelta(type = "STATS_UPDATE", postId = postId.toString(), likesCount = res.likesCount)))
                call.respond(HttpStatusCode.OK, LikeResponse(postId.toString(), res.isLiked, res.likesCount))
            }

            post("/{postId}/save") {
                val userId = authenticateHeader(call)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_ENGAGE_USER", userId, 60L, 90)) return@post
                val postId = runCatching { UUID.fromString(call.parameters["postId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))
                val res = reelsDb.toggleSave(userId, postId)
                wsHub.broadcast(json.encodeToString(ReelsWsDelta(type = "STATS_UPDATE", postId = postId.toString(), savesCount = res.savesCount)))
                call.respond(HttpStatusCode.OK, SaveResponse(postId.toString(), res.isSaved, res.savesCount))
            }

            post("/{postId}/share") {
                val userId = authenticateHeader(call)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_ENGAGE_USER", userId, 60L, 60)) return@post
                val postId = runCatching { UUID.fromString(call.parameters["postId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))
                val req = runCatching { call.receive<ShareRequest>() }.getOrDefault(ShareRequest())
                val count = reelsDb.recordShare(userId, postId, req.channel)
                wsHub.broadcast(json.encodeToString(ReelsWsDelta(type = "STATS_UPDATE", postId = postId.toString(), sharesCount = count)))
                call.respond(HttpStatusCode.OK, ShareResponse(postId.toString(), count, "$publicBaseUrl/r/$postId"))
            }

            post("/{postId}/watch/start") {
                val userId = authenticateHeader(call)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_WATCH_USER", userId, 60L, 120)) return@post
                val postId = runCatching { UUID.fromString(call.parameters["postId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))
                val rawBytes = ByteArray(24).also { secureRandom.nextBytes(it) }
                val token = Base64.getUrlEncoder().withoutPadding().encodeToString(rawBytes)
                val tokenHash = crypto.hmacSha256Hex("watch:$token")
                val created = reelsDb.startWatchSession(userId, postId, token, tokenHash, requestDeviceId(call), requestIpHash(call))
                    ?: return@post call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Video unavailable."))
                call.respond(HttpStatusCode.OK, WatchStartResponse(created.sessionId.toString(), created.sessionToken, created.thresholdMs))
            }

            get("/{postId}/download") {
                val userId = authenticateHeader(call)
                    ?: return@get call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_ENGAGE_USER", userId, 60L, 40)) return@get
                val postId = runCatching { UUID.fromString(call.parameters["postId"]) }.getOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))
                val (key, status) = reelsDb.getDownloadKeyIfAllowed(userId, postId)
                if (status == "DOWNLOAD_DISABLED") {
                    return@get call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("DOWNLOAD_DISABLED", "Downloads are turned off."))
                }
                if (key.isNullOrBlank()) {
                    return@get call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Video unavailable."))
                }
                val signed = storage.signReadUrl(key, 600L)?.url
                    ?: return@get call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Video unavailable."))
                call.respond(HttpStatusCode.OK, DownloadUrlResponse(postId.toString(), "$signed&download=1"))
            }

            post("/{postId}/feedback") {
                val userId = authenticateHeader(call)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_ENGAGE_USER", userId, 60L, 90)) return@post
                val postId = runCatching { UUID.fromString(call.parameters["postId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))
                val req = runCatching { call.receive<FeedbackRequest>() }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid feedback."))
                reelsDb.recordFeedback(userId, postId, req.type)
                call.respond(HttpStatusCode.OK, mapOf("status" to "RECORDED"))
            }

            post("/{postId}/report") {
                val userId = authenticateHeader(call)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_ENGAGE_USER", userId, 60L, 20)) return@post
                val postId = runCatching { UUID.fromString(call.parameters["postId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))
                val req = runCatching { call.receive<ReportReelRequest>() }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid report."))
                reelsDb.submitReport(userId, postId, req.reason, req.note)
                call.respond(HttpStatusCode.OK, mapOf("status" to "SUBMITTED"))
            }

            // Owner controls.
            patch("/{postId}") {
                val userId = authenticateHeader(call)
                    ?: return@patch call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_OWNER_USER", userId, 60L, 40)) return@patch
                val postId = runCatching { UUID.fromString(call.parameters["postId"]) }.getOrNull()
                    ?: return@patch call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))
                val req = runCatching { call.receive<EditReelRequest>() }.getOrNull()
                    ?: return@patch call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid edit."))
                val ok = reelsDb.editOwnReel(userId, postId, req.caption, req.allowComments, req.allowDownloads)
                if (!ok) return@patch call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("FORBIDDEN", "Cannot edit this video."))
                call.respond(HttpStatusCode.OK, mapOf("status" to "UPDATED"))
            }

            put("/{postId}/audience") {
                val userId = authenticateHeader(call)
                    ?: return@put call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_OWNER_USER", userId, 60L, 40)) return@put
                val postId = runCatching { UUID.fromString(call.parameters["postId"]) }.getOrNull()
                    ?: return@put call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))
                val req = runCatching { call.receive<AudienceRequest>() }.getOrNull()
                    ?: return@put call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid audience."))
                val ok = reelsDb.changeOwnReelAudience(userId, postId, req.visibility)
                if (!ok) return@put call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("FORBIDDEN", "Cannot update audience."))
                call.respond(HttpStatusCode.OK, mapOf("status" to "UPDATED"))
            }

            post("/{postId}/pin") {
                val userId = authenticateHeader(call)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_OWNER_USER", userId, 60L, 40)) return@post
                val postId = runCatching { UUID.fromString(call.parameters["postId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))
                val (isPinned, err) = reelsDb.togglePinOwnReel(userId, postId)
                when (err) {
                    "NOT_FOUND" -> return@post call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Video unavailable."))
                    "PIN_LIMIT" -> return@post call.respond(HttpStatusCode.Conflict, ApiErrorResponse("PIN_LIMIT", "Unpin a video first (max ${ReelsCatalog.MAX_PROFILE_PINNED_REELS})."))
                }
                wsHub.sendToUser(userId, json.encodeToString(ReelsWsDelta(type = "PIN_UPDATE", postId = postId.toString(), isPinned = isPinned)))
                call.respond(HttpStatusCode.OK, PinResponse(postId.toString(), isPinned))
            }

            delete("/{postId}") {
                val userId = authenticateHeader(call)
                    ?: return@delete call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "REELS_OWNER_USER", userId, 60L, 30)) return@delete
                val postId = runCatching { UUID.fromString(call.parameters["postId"]) }.getOrNull()
                    ?: return@delete call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))
                val ok = reelsDb.deleteOwnReel(userId, postId)
                if (!ok) return@delete call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("FORBIDDEN", "Cannot delete this video."))
                wsHub.broadcast(json.encodeToString(ReelsWsDelta(type = "DELETED", postId = postId.toString())))
                call.respond(HttpStatusCode.OK, mapOf("status" to "DELETED"))
            }
        }
    }
}
