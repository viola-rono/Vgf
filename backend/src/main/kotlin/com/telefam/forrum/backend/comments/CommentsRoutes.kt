package com.telefam.forrum.backend.comments

import com.telefam.forrum.backend.ApiErrorResponse
import com.telefam.forrum.backend.auth.AuthDatabase
import com.telefam.forrum.backend.auth.RateLimitDecision
import com.telefam.forrum.backend.posts.PostStorageService
import com.telefam.forrum.backend.contacts.AvatarUrlSigner
import com.telefam.forrum.backend.reels.ReelsWebSocketHub
import com.telefam.forrum.backend.security.CryptoService
import com.telefam.forrum.backend.security.JwtService
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.http.content.streamProvider
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.respond
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.util.UUID

@Serializable
data class CommentItemDto(
    val id: String,
    val postId: String,
    val authorUserId: String,
    val authorDisplayName: String,
    val authorUsername: String,
    val authorAvatarUrl: String? = null,
    val authorIsVerified: Boolean = false,
    val isFollowingAuthor: Boolean = false,
    val isPostOwner: Boolean = false,
    val isCommentOwner: Boolean = false,
    val parentCommentId: String? = null,
    val rootCommentId: String? = null,
    val depth: Int = 0,
    val body: String = "",
    val mediaKind: String? = null,
    val mediaUrl: String? = null,
    val mediaPreviewUrl: String? = null,
    val mediaWidth: Int? = null,
    val mediaHeight: Int? = null,
    val isPinned: Boolean = false,
    val likesCount: Long = 0L,
    val repliesCount: Long = 0L,
    val isLiked: Boolean = false,
    val isEdited: Boolean = false,
    val createdAtEpochMs: Long = 0L,
    val previewReplies: List<CommentItemDto> = emptyList(),
    val hasMoreReplies: Boolean = false,
    val remainingRepliesCount: Long = 0L
)

@Serializable
data class CommentsPageResponseDto(
    val postId: String,
    val postOwnerUserId: String,
    val allowComments: Boolean,
    val totalCommentsCount: Long,
    val sortMode: String,
    val items: List<CommentItemDto>,
    val nextCursor: String? = null,
    val hasMore: Boolean = false
)

@Serializable
data class RepliesPageResponseDto(
    val rootCommentId: String,
    val items: List<CommentItemDto>,
    val nextCursor: String? = null,
    val hasMore: Boolean = false
)

@Serializable
data class CreateCommentRequestDto(
    val parentCommentId: String? = null,
    val body: String = "",
    val mediaKind: String? = null,
    val mediaStorageKey: String? = null,
    val mediaExternalUrl: String? = null,
    val mediaPreviewUrl: String? = null,
    val mediaWidth: Int? = null,
    val mediaHeight: Int? = null,
    val clientMutationId: String? = null
)

@Serializable
data class CreateCommentResponseDto(
    val comment: CommentItemDto,
    val totalCommentsCount: Long,
    val wasFirstComment: Boolean
)

@Serializable
data class UploadCommentPhotoResponseDto(
    val storageKey: String,
    val previewUrl: String,
    val width: Int,
    val height: Int
)

@Serializable
data class EditCommentRequestDto(val body: String)

@Serializable
data class DeleteCommentResponseDto(
    val deletedCommentId: String,
    val totalDeletedCount: Long,
    val totalCommentsCount: Long
)

@Serializable
data class CommentLikeResponseDto(
    val commentId: String,
    val isLiked: Boolean,
    val likesCount: Long
)

@Serializable
data class PinCommentRequestDto(
    val pinned: Boolean,
    val replaceExisting: Boolean = false
)

@Serializable
data class PinCommentResponseDto(
    val commentId: String,
    val isPinned: Boolean,
    val unpinnedCommentId: String? = null
)

@Serializable
data class PinConflictResponseDto(
    val code: String = "PIN_CONFLICT",
    val existingCommentId: String,
    val existingAuthorUsername: String,
    val existingSnippet: String
)

@Serializable
data class ReportCommentRequestDto(
    val reasonCode: String,
    val details: String = ""
)

@Serializable
data class OkResponseDto(val ok: Boolean = true)

@Serializable
private data class CommentWsEventDto(
    val type: String,
    val postId: String,
    val commentId: String? = null,
    val rootCommentId: String? = null,
    val totalCommentsCount: Long? = null,
    val likesCount: Long? = null,
    val isPinned: Boolean? = null,
    val unpinnedCommentId: String? = null
)

fun Application.installCommentsRoutes(
    authDb: AuthDatabase,
    commentsDb: CommentsDatabase,
    storage: PostStorageService,
    wsHub: ReelsWebSocketHub,
    jwtService: JwtService,
    crypto: CryptoService,
    publicBaseUrl: String,
    avatarUrlSigner: AvatarUrlSigner
) {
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

    fun toDto(r: CommentRecord): CommentItemDto {
        val signedPhotoUrl = r.mediaStorageKey?.let { storage.signReadUrl(it, 1800L)?.url }
        val resolvedMediaUrl = signedPhotoUrl ?: r.mediaExternalUrl?.takeIf { CommentsCatalog.isAllowedExternalMediaUrl(it) }
        val resolvedPreviewUrl = signedPhotoUrl
            ?: r.mediaPreviewUrl?.takeIf { CommentsCatalog.isAllowedExternalMediaUrl(it) }
            ?: resolvedMediaUrl
        return CommentItemDto(
            id = r.id.toString(),
            postId = r.postId.toString(),
            authorUserId = r.authorUserId.toString(),
            authorDisplayName = r.authorDisplayName,
            authorUsername = r.authorUsername,
            authorAvatarUrl = r.authorAvatarKey?.let { avatarUrlSigner.signAvatarUrl(publicBaseUrl, it)?.url },
            authorIsVerified = r.authorIsVerified,
            isFollowingAuthor = r.isFollowingAuthor,
            isPostOwner = r.isPostOwner,
            isCommentOwner = r.isCommentOwner,
            parentCommentId = r.parentCommentId?.toString(),
            rootCommentId = r.rootCommentId?.toString(),
            depth = r.depth,
            body = r.body,
            mediaKind = r.mediaKind,
            mediaUrl = resolvedMediaUrl,
            mediaPreviewUrl = resolvedPreviewUrl,
            mediaWidth = r.mediaWidth,
            mediaHeight = r.mediaHeight,
            isPinned = r.isPinned,
            likesCount = r.likesCount,
            repliesCount = r.repliesCount,
            isLiked = r.isLiked,
            isEdited = r.isEdited,
            createdAtEpochMs = r.createdAtEpochMs,
            previewReplies = r.previewReplies.map(::toDto),
            hasMoreReplies = r.hasMoreReplies,
            remainingRepliesCount = r.remainingRepliesCount
        )
    }

    suspend fun broadcastEvent(event: CommentWsEventDto) {
        runCatching { wsHub.broadcast(json.encodeToString(event)) }
    }

    routing {
        route("/v1/comments") {
            get("/posts/{postId}") {
                val viewerId = authenticateHeader(call)
                    ?: return@get call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "COMMENTS_READ_USER", viewerId, 60L, 120)) return@get
                val postId = call.parameters["postId"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))
                val sortMode = call.request.queryParameters["sort"]
                val cursor = call.request.queryParameters["cursor"]
                val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: CommentsCatalog.DEFAULT_PAGE_SIZE

                val page = commentsDb.listRootComments(viewerId, postId, sortMode ?: "TOP", cursor, limit)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Post unavailable."))

                call.respond(
                    HttpStatusCode.OK,
                    CommentsPageResponseDto(
                        postId = page.postId.toString(),
                        postOwnerUserId = page.postOwnerUserId.toString(),
                        allowComments = page.allowComments,
                        totalCommentsCount = page.totalCommentsCount,
                        sortMode = page.sortMode,
                        items = page.items.map(::toDto),
                        nextCursor = page.nextCursor,
                        hasMore = page.hasMore
                    )
                )
            }

            get("/posts/{postId}/roots/{rootId}/replies") {
                val viewerId = authenticateHeader(call)
                    ?: return@get call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "COMMENTS_READ_USER", viewerId, 60L, 120)) return@get
                val postId = call.parameters["postId"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))
                val rootId = call.parameters["rootId"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid comment ID."))
                val cursor = call.request.queryParameters["cursor"]
                val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: CommentsCatalog.DEFAULT_REPLY_PAGE_SIZE

                val page = commentsDb.listReplies(viewerId, postId, rootId, cursor, limit)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Thread unavailable."))

                call.respond(
                    HttpStatusCode.OK,
                    RepliesPageResponseDto(
                        rootCommentId = page.rootCommentId.toString(),
                        items = page.items.map(::toDto),
                        nextCursor = page.nextCursor,
                        hasMore = page.hasMore
                    )
                )
            }

            post("/posts/{postId}/photo") {
                val userId = authenticateHeader(call)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "COMMENTS_UPLOAD_USER", userId, 60L, 20)) return@post
                call.parameters["postId"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))

                val multipart = runCatching { call.receiveMultipart() }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_UPLOAD", "Expected multipart photo."))

                var rawBytes: ByteArray? = null
                var originalName: String? = null
                multipart.forEachPart { part ->
                    if (part is PartData.FileItem && rawBytes == null) {
                        originalName = part.originalFileName
                        val baos = ByteArrayOutputStream()
                        part.streamProvider().use { input ->
                            val buf = ByteArray(16 * 1024)
                            var total = 0
                            while (true) {
                                val read = input.read(buf)
                                if (read <= 0) break
                                total += read
                                if (total > CommentsCatalog.MAX_PHOTO_UPLOAD_BYTES) {
                                    part.dispose()
                                    return@forEachPart
                                }
                                baos.write(buf, 0, read)
                            }
                        }
                        rawBytes = baos.toByteArray()
                    }
                    part.dispose()
                }

                val bytes = rawBytes
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_PHOTO", "Missing or oversized photo."))
                val validated = CommentsMediaValidator.validateAndResizePhoto(bytes)
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_PHOTO", "Unsupported image format."))

                val mediaId = UUID.randomUUID()
                val storageKey = storage.generateDerivedKey("comments", userId, mediaId, "sticker.${validated.extension}")
                storage.writeObject(storageKey, validated.bytes)

                // Silent check: never expose moderation status to client; record on comment creation when attached.
                val safety = CommentsPhotoSafetyCheck.inspect(validated, originalName)
                if (safety.status == "PENDING_REVIEW") {
                    // Photo is still allowed and returned cleanly; metadata re-checked on comment creation.
                }

                val signed = storage.signReadUrl(storageKey, 1800L)?.url
                    ?: return@post call.respond(HttpStatusCode.InternalServerError, ApiErrorResponse("SIGN_ERROR", "Unable to sign media."))

                call.respond(
                    HttpStatusCode.OK,
                    UploadCommentPhotoResponseDto(
                        storageKey = storageKey,
                        previewUrl = signed,
                        width = validated.width,
                        height = validated.height
                    )
                )
            }

            post("/posts/{postId}") {
                val authorId = authenticateHeader(call)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "COMMENTS_CREATE_USER", authorId, 60L, 25)) return@post
                val postId = call.parameters["postId"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))

                val body = runCatching { call.receive<CreateCommentRequestDto>() }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid comment payload."))

                val parentId = body.parentCommentId?.takeIf { it.isNotBlank() }?.let {
                    runCatching { UUID.fromString(it) }.getOrNull()
                        ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_PARENT", "Invalid parent comment."))
                }
                val mutationId = body.clientMutationId?.takeIf { it.isNotBlank() }?.let {
                    runCatching { UUID.fromString(it) }.getOrNull()
                }

                val mediaInput: CommentMediaInput? = body.mediaKind?.uppercase()?.takeIf { it in CommentsCatalog.ALLOWED_MEDIA_KINDS }?.let { kind ->
                    if (kind == "PHOTO") {
                        val key = body.mediaStorageKey?.trim().orEmpty()
                        if (!storage.isSafeKey(key) || !key.startsWith("comments/$authorId/")) {
                            return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_MEDIA", "Invalid photo reference."))
                        }
                        val storedBytes = storage.readObject(key)
                            ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_MEDIA", "Uploaded photo missing."))
                        val validated = CommentsMediaValidator.validateAndResizePhoto(storedBytes)
                        val safety = if (validated != null) CommentsPhotoSafetyCheck.inspect(validated, key) else null
                        CommentMediaInput(
                            kind = "PHOTO",
                            storageKey = key,
                            width = (validated?.width ?: body.mediaWidth)?.coerceIn(1, 4096),
                            height = (validated?.height ?: body.mediaHeight)?.coerceIn(1, 4096),
                            safetyReviewStatus = safety?.status ?: "CLEAR",
                            safetyRiskScore = safety?.riskScore ?: 0.0,
                            safetySignal = safety?.signal ?: "ok"
                        )
                    } else {
                        val extUrl = body.mediaExternalUrl?.trim().orEmpty()
                        if (!CommentsCatalog.isAllowedExternalMediaUrl(extUrl)) {
                            return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_MEDIA", "Unsupported sticker URL."))
                        }
                        val prevUrl = body.mediaPreviewUrl?.trim()?.takeIf { CommentsCatalog.isAllowedExternalMediaUrl(it) } ?: extUrl
                        CommentMediaInput(
                            kind = kind,
                            externalUrl = extUrl,
                            previewUrl = prevUrl,
                            width = body.mediaWidth?.coerceIn(1, 1024) ?: 160,
                            height = body.mediaHeight?.coerceIn(1, 1024) ?: 160
                        )
                    }
                }

                if (body.body.trim().isEmpty() && mediaInput == null) {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("EMPTY_COMMENT", "Comment cannot be empty."))
                }

                when (val result = commentsDb.createComment(authorId, postId, parentId, body.body, mediaInput, mutationId)) {
                    is CreateCommentResult.Created -> {
                        if (!result.duplicateIdempotent) {
                            broadcastEvent(
                                CommentWsEventDto(
                                    type = "COMMENT_CREATED",
                                    postId = postId.toString(),
                                    commentId = result.comment.id.toString(),
                                    rootCommentId = result.comment.rootCommentId?.toString(),
                                    totalCommentsCount = result.totalCommentsCount
                                )
                            )
                            broadcastEvent(
                                CommentWsEventDto(
                                    type = "POST_COMMENTS_COUNT_UPDATED",
                                    postId = postId.toString(),
                                    totalCommentsCount = result.totalCommentsCount
                                )
                            )
                        }
                        call.respond(
                            if (result.duplicateIdempotent) HttpStatusCode.OK else HttpStatusCode.Created,
                            CreateCommentResponseDto(
                                comment = toDto(result.comment),
                                totalCommentsCount = result.totalCommentsCount,
                                wasFirstComment = result.wasFirstComment
                            )
                        )
                    }
                    CreateCommentResult.PostNotFoundOrClosed ->
                        call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("COMMENTS_CLOSED", "Comments are unavailable for this post."))
                    CreateCommentResult.ParentNotFound ->
                        call.respond(HttpStatusCode.NotFound, ApiErrorResponse("PARENT_NOT_FOUND", "Reply target no longer exists."))
                    CreateCommentResult.Blocked ->
                        call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("BLOCKED", "Unable to comment on this post."))
                    is CreateCommentResult.SpamRejected ->
                        call.respond(HttpStatusCode.TooManyRequests, ApiErrorResponse(result.code, result.message))
                }
            }

            patch("/{commentId}") {
                val authorId = authenticateHeader(call)
                    ?: return@patch call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "COMMENTS_MODERATE_USER", authorId, 60L, 40)) return@patch
                val commentId = call.parameters["commentId"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    ?: return@patch call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid comment ID."))
                val req = runCatching { call.receive<EditCommentRequestDto>() }.getOrNull()
                    ?: return@patch call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid edit payload."))

                val updated = commentsDb.editComment(authorId, commentId, req.body)
                    ?: return@patch call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("FORBIDDEN", "Cannot edit this comment."))

                broadcastEvent(
                    CommentWsEventDto(
                        type = "COMMENT_UPDATED",
                        postId = updated.postId.toString(),
                        commentId = updated.id.toString(),
                        rootCommentId = updated.rootCommentId?.toString()
                    )
                )
                call.respond(HttpStatusCode.OK, toDto(updated))
            }

            delete("/{commentId}") {
                val authorId = authenticateHeader(call)
                    ?: return@delete call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "COMMENTS_MODERATE_USER", authorId, 60L, 40)) return@delete
                val commentId = call.parameters["commentId"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    ?: return@delete call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid comment ID."))

                val deleted = commentsDb.deleteComment(authorId, commentId)
                    ?: return@delete call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("FORBIDDEN", "Cannot delete this comment."))

                broadcastEvent(
                    CommentWsEventDto(
                        type = "COMMENT_DELETED",
                        postId = deleted.postId.toString(),
                        commentId = deleted.deletedCommentId.toString(),
                        rootCommentId = deleted.rootCommentId?.toString(),
                        totalCommentsCount = deleted.totalCommentsCount
                    )
                )
                broadcastEvent(
                    CommentWsEventDto(
                        type = "POST_COMMENTS_COUNT_UPDATED",
                        postId = deleted.postId.toString(),
                        totalCommentsCount = deleted.totalCommentsCount
                    )
                )
                call.respond(
                    HttpStatusCode.OK,
                    DeleteCommentResponseDto(
                        deletedCommentId = deleted.deletedCommentId.toString(),
                        totalDeletedCount = deleted.totalDeletedCount,
                        totalCommentsCount = deleted.totalCommentsCount
                    )
                )
            }

            post("/{commentId}/like") {
                val userId = authenticateHeader(call)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "COMMENTS_ENGAGE_USER", userId, 60L, 120)) return@post
                val commentId = call.parameters["commentId"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid comment ID."))

                val liked = commentsDb.toggleLike(userId, commentId)
                    ?: return@post call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Comment unavailable."))

                broadcastEvent(
                    CommentWsEventDto(
                        type = "COMMENT_LIKE_UPDATED",
                        postId = liked.postId.toString(),
                        commentId = liked.commentId.toString(),
                        likesCount = liked.likesCount
                    )
                )
                call.respond(
                    HttpStatusCode.OK,
                    CommentLikeResponseDto(
                        commentId = liked.commentId.toString(),
                        isLiked = liked.isLiked,
                        likesCount = liked.likesCount
                    )
                )
            }

            post("/posts/{postId}/{commentId}/pin") {
                val actorId = authenticateHeader(call)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "COMMENTS_MODERATE_USER", actorId, 60L, 30)) return@post
                val postId = call.parameters["postId"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post ID."))
                val commentId = call.parameters["commentId"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid comment ID."))
                val req = runCatching { call.receive<PinCommentRequestDto>() }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid pin payload."))

                when (val result = commentsDb.pinComment(actorId, postId, commentId, req.pinned, req.replaceExisting)) {
                    is PinCommentResult.Updated -> {
                        broadcastEvent(
                            CommentWsEventDto(
                                type = "COMMENT_PINNED",
                                postId = result.postId.toString(),
                                commentId = result.commentId.toString(),
                                isPinned = result.isPinned,
                                unpinnedCommentId = result.unpinnedCommentId?.toString()
                            )
                        )
                        call.respond(
                            HttpStatusCode.OK,
                            PinCommentResponseDto(
                                commentId = result.commentId.toString(),
                                isPinned = result.isPinned,
                                unpinnedCommentId = result.unpinnedCommentId?.toString()
                            )
                        )
                    }
                    is PinCommentResult.ConflictRequiresConfirmation -> {
                        call.respond(
                            HttpStatusCode.Conflict,
                            PinConflictResponseDto(
                                existingCommentId = result.existingCommentId.toString(),
                                existingAuthorUsername = result.existingAuthorUsername,
                                existingSnippet = result.existingSnippet
                            )
                        )
                    }
                    PinCommentResult.Forbidden ->
                        call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("FORBIDDEN", "Only the post owner can pin comments."))
                    PinCommentResult.NotFound ->
                        call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Comment unavailable."))
                }
            }

            post("/{commentId}/report") {
                val reporterId = authenticateHeader(call)
                    ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "COMMENTS_ENGAGE_USER", reporterId, 60L, 20)) return@post
                val commentId = call.parameters["commentId"]?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid comment ID."))
                val req = runCatching { call.receive<ReportCommentRequestDto>() }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid report payload."))

                val ok = commentsDb.submitReport(reporterId, commentId, req.reasonCode, req.details)
                if (!ok) return@post call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Comment unavailable."))
                call.respond(HttpStatusCode.OK, OkResponseDto(ok = true))
            }
        }
    }
}
