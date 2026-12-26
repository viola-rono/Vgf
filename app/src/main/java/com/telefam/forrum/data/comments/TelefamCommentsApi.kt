package com.telefam.forrum.data.comments

import com.squareup.moshi.JsonClass
import okhttp3.MultipartBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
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

@JsonClass(generateAdapter = true)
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

@JsonClass(generateAdapter = true)
data class RepliesPageResponseDto(
    val rootCommentId: String,
    val items: List<CommentItemDto>,
    val nextCursor: String? = null,
    val hasMore: Boolean = false
)

@JsonClass(generateAdapter = true)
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

@JsonClass(generateAdapter = true)
data class CreateCommentResponseDto(
    val comment: CommentItemDto,
    val totalCommentsCount: Long,
    val wasFirstComment: Boolean
)

@JsonClass(generateAdapter = true)
data class UploadCommentPhotoResponseDto(
    val storageKey: String,
    val previewUrl: String,
    val width: Int,
    val height: Int
)

@JsonClass(generateAdapter = true)
data class EditCommentRequestDto(val body: String)

@JsonClass(generateAdapter = true)
data class DeleteCommentResponseDto(
    val deletedCommentId: String,
    val totalDeletedCount: Long,
    val totalCommentsCount: Long
)

@JsonClass(generateAdapter = true)
data class CommentLikeResponseDto(
    val commentId: String,
    val isLiked: Boolean,
    val likesCount: Long
)

@JsonClass(generateAdapter = true)
data class PinCommentRequestDto(
    val pinned: Boolean,
    val replaceExisting: Boolean = false
)

@JsonClass(generateAdapter = true)
data class PinCommentResponseDto(
    val commentId: String,
    val isPinned: Boolean,
    val unpinnedCommentId: String? = null
)

@JsonClass(generateAdapter = true)
data class PinConflictResponseDto(
    val code: String = "PIN_CONFLICT",
    val existingCommentId: String,
    val existingAuthorUsername: String,
    val existingSnippet: String
)

@JsonClass(generateAdapter = true)
data class ReportCommentRequestDto(
    val reasonCode: String,
    val details: String = ""
)

@JsonClass(generateAdapter = true)
data class CommentOkResponseDto(val ok: Boolean = true)

interface TelefamCommentsApi {
    @GET("v1/comments/posts/{postId}")
    suspend fun listComments(
        @Path("postId") postId: String,
        @Query("sort") sort: String = "TOP",
        @Query("cursor") cursor: String? = null,
        @Query("limit") limit: Int = 20
    ): Response<CommentsPageResponseDto>

    @GET("v1/comments/posts/{postId}/roots/{rootId}/replies")
    suspend fun listReplies(
        @Path("postId") postId: String,
        @Path("rootId") rootId: String,
        @Query("cursor") cursor: String? = null,
        @Query("limit") limit: Int = 15
    ): Response<RepliesPageResponseDto>

    @Multipart
    @POST("v1/comments/posts/{postId}/photo")
    suspend fun uploadCommentPhoto(
        @Path("postId") postId: String,
        @Part photo: MultipartBody.Part
    ): Response<UploadCommentPhotoResponseDto>

    @POST("v1/comments/posts/{postId}")
    suspend fun createComment(
        @Path("postId") postId: String,
        @Body request: CreateCommentRequestDto
    ): Response<CreateCommentResponseDto>

    @PATCH("v1/comments/{commentId}")
    suspend fun editComment(
        @Path("commentId") commentId: String,
        @Body request: EditCommentRequestDto
    ): Response<CommentItemDto>

    @DELETE("v1/comments/{commentId}")
    suspend fun deleteComment(
        @Path("commentId") commentId: String
    ): Response<DeleteCommentResponseDto>

    @POST("v1/comments/{commentId}/like")
    suspend fun toggleLike(
        @Path("commentId") commentId: String
    ): Response<CommentLikeResponseDto>

    @POST("v1/comments/posts/{postId}/{commentId}/pin")
    suspend fun pinComment(
        @Path("postId") postId: String,
        @Path("commentId") commentId: String,
        @Body request: PinCommentRequestDto
    ): Response<PinCommentResponseDto>

    @POST("v1/comments/{commentId}/report")
    suspend fun reportComment(
        @Path("commentId") commentId: String,
        @Body request: ReportCommentRequestDto
    ): Response<CommentOkResponseDto>
}

enum class LocalSendStatus {
    SENDING,
    SENT,
    FAILED
}

data class CommentUiItem(
    val dto: CommentItemDto,
    val sendStatus: LocalSendStatus = LocalSendStatus.SENT,
    val localPreviewUri: String? = null,
    val clientMutationId: String? = null
)

/**
 * Pure helper utilities for comments formatting, long-comment truncation,
 * cascade-delete filtering, and live follow-state updates.
 */
object CommentsUiHelper {
    const val LONG_COMMENT_CHAR_LIMIT = 180

    fun formatRelativeTime(createdAtEpochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diffSec = ((nowMs - createdAtEpochMs) / 1000L).coerceAtLeast(0L)
        return when {
            diffSec < 60L -> "now"
            diffSec < 3_600L -> "${diffSec / 60L}m"
            diffSec < 86_400L -> "${diffSec / 3_600L}h"
            diffSec < 604_800L -> "${diffSec / 86_400L}d"
            diffSec < 2_592_000L -> "${diffSec / 604_800L}w"
            else -> "${diffSec / 2_592_000L}mo"
        }
    }

    fun isLongComment(body: String): Boolean =
        body.length > LONG_COMMENT_CHAR_LIMIT || body.count { it == '\n' } >= 4

    fun applyFollowUpdate(items: List<CommentUiItem>, targetUserId: String, isFollowing: Boolean): List<CommentUiItem> =
        items.map { item ->
            val updatedReplies = item.dto.previewReplies.map { reply ->
                if (reply.authorUserId == targetUserId) reply.copy(isFollowingAuthor = isFollowing) else reply
            }
            item.copy(
                dto = item.dto.copy(
                    isFollowingAuthor = if (item.dto.authorUserId == targetUserId) isFollowing else item.dto.isFollowingAuthor,
                    previewReplies = updatedReplies
                )
            )
        }

    fun removeCommentCascade(items: List<CommentUiItem>, deletedId: String): List<CommentUiItem> =
        items.filterNot { it.dto.id == deletedId }.map { item ->
            val keptReplies = item.dto.previewReplies.filterNot { it.id == deletedId || it.parentCommentId == deletedId }
            val removedCount = (item.dto.previewReplies.size - keptReplies.size).toLong().coerceAtLeast(0L)
            item.copy(
                dto = item.dto.copy(
                    previewReplies = keptReplies,
                    repliesCount = (item.dto.repliesCount - removedCount).coerceAtLeast(0L),
                    remainingRepliesCount = (item.dto.remainingRepliesCount - if (removedCount > 0L) 0L else 0L).coerceAtLeast(0L)
                )
            )
        }

    fun applyPinSwap(items: List<CommentUiItem>, targetCommentId: String, pinned: Boolean): List<CommentUiItem> {
        val updated = items.map { item ->
            val newPinned = when {
                item.dto.id == targetCommentId -> pinned
                pinned -> false
                else -> item.dto.isPinned
            }
            item.copy(dto = item.dto.copy(isPinned = newPinned))
        }
        return updated.sortedByDescending { it.dto.isPinned }
    }
}
