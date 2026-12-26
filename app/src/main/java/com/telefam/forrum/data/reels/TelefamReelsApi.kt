package com.telefam.forrum.data.reels

import com.squareup.moshi.JsonClass
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class InterestOptionDto(
    val slug: String,
    val label: String
)

@JsonClass(generateAdapter = true)
data class UserInterestsResponseDto(
    val completedOnboarding: Boolean = false,
    val selectedSlugs: List<String> = emptyList(),
    val options: List<InterestOptionDto> = emptyList(),
    val minRequired: Int = 5
)

@JsonClass(generateAdapter = true)
data class SaveInterestsRequestDto(
    val slugs: List<String>
)

@JsonClass(generateAdapter = true)
data class ReelItemDto(
    val postId: String,
    val ownerUserId: String,
    val ownerDisplayName: String = "",
    val ownerUsername: String = "",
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
) {
    val bestPlayUrl: String? get() = hlsUrl?.takeIf { it.isNotBlank() } ?: mediaUrl?.takeIf { it.isNotBlank() }
    val isLandscapeVideo: Boolean get() = width > 0 && height > 0 && width > (height * 1.15f)
}

@JsonClass(generateAdapter = true)
data class ReelsFeedResponseDto(
    val items: List<ReelItemDto> = emptyList(),
    val mode: String = "FOR_YOU",
    val hasMore: Boolean = false
)

@JsonClass(generateAdapter = true)
data class ReelSearchSuggestionDto(
    val text: String,
    val kind: String,
    val subtitle: String = "",
    val targetUserId: String? = null,
    val avatarUrl: String? = null,
    val isVerified: Boolean = false
)

@JsonClass(generateAdapter = true)
data class ReelSearchSuggestionsResponseDto(
    val suggestions: List<ReelSearchSuggestionDto> = emptyList()
)

@JsonClass(generateAdapter = true)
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

@JsonClass(generateAdapter = true)
data class ProfileVideosResponseDto(
    val items: List<ProfileVideoTileDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class LikeResponseDto(
    val postId: String,
    val isLiked: Boolean,
    val likesCount: Long
)

@JsonClass(generateAdapter = true)
data class SaveResponseDto(
    val postId: String,
    val isSaved: Boolean,
    val savesCount: Long
)

@JsonClass(generateAdapter = true)
data class ShareRequestDto(val channel: String = "SYSTEM")

@JsonClass(generateAdapter = true)
data class ShareResponseDto(
    val postId: String,
    val sharesCount: Long,
    val shareUrl: String
)

@JsonClass(generateAdapter = true)
data class FollowToggleResponseDto(
    val targetUserId: String,
    val isFollowing: Boolean
)

@JsonClass(generateAdapter = true)
data class WatchStartResponseDto(
    val sessionId: String,
    val sessionToken: String,
    val thresholdMs: Long
)

@JsonClass(generateAdapter = true)
data class WatchHeartbeatRequestDto(
    val sessionToken: String,
    val reportedWatchDeltaMs: Long,
    val playbackRate: Double = 1.0,
    val completed: Boolean = false,
    val replayed: Boolean = false
)

@JsonClass(generateAdapter = true)
data class WatchHeartbeatResponseDto(
    val postId: String,
    val viewsCount: Long,
    val verifiedWatchMs: Long,
    val countedNewView: Boolean,
    val completed: Boolean
)

@JsonClass(generateAdapter = true)
data class DownloadUrlResponseDto(
    val postId: String,
    val downloadUrl: String
)

@JsonClass(generateAdapter = true)
data class FeedbackRequestDto(val type: String)

@JsonClass(generateAdapter = true)
data class ReportReelRequestDto(val reason: String, val note: String = "")

@JsonClass(generateAdapter = true)
data class EditReelRequestDto(
    val caption: String? = null,
    val allowComments: Boolean? = null,
    val allowDownloads: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class AudienceRequestDto(val visibility: String)

@JsonClass(generateAdapter = true)
data class PinResponseDto(val postId: String, val isPinned: Boolean)

@JsonClass(generateAdapter = true)
data class ReelsWsDeltaDto(
    val type: String,
    val postId: String? = null,
    val targetUserId: String? = null,
    val likesCount: Long? = null,
    val savesCount: Long? = null,
    val sharesCount: Long? = null,
    val viewsCount: Long? = null,
    val isFollowing: Boolean? = null,
    val isPinned: Boolean? = null,
    val commentId: String? = null,
    val rootCommentId: String? = null,
    val totalCommentsCount: Long? = null,
    val unpinnedCommentId: String? = null
)

interface TelefamReelsApi {
    @GET("v1/reels/interests")
    suspend fun getInterests(): Response<UserInterestsResponseDto>

    @PUT("v1/reels/interests")
    suspend fun saveInterests(@Body body: SaveInterestsRequestDto): Response<UserInterestsResponseDto>

    @GET("v1/reels/feed")
    suspend fun getFeed(
        @Query("mode") mode: String = "FOR_YOU",
        @Query("limit") limit: Int = 15,
        @Query("exclude") exclude: String? = null,
        @Query("startPostId") startPostId: String? = null
    ): Response<ReelsFeedResponseDto>

    @GET("v1/reels/{postId}")
    suspend fun getReel(@Path("postId") postId: String): Response<ReelItemDto>

    @GET("v1/reels/search/suggestions")
    suspend fun getSearchSuggestions(@Query("q") query: String): Response<ReelSearchSuggestionsResponseDto>

    @GET("v1/reels/search")
    suspend fun searchReels(
        @Query("q") query: String,
        @Query("limit") limit: Int = 24
    ): Response<ReelsFeedResponseDto>

    @GET("v1/reels/users/{targetUserId}/videos")
    suspend fun getUserVideos(
        @Path("targetUserId") targetUserId: String,
        @Query("saved") saved: Boolean = false
    ): Response<ProfileVideosResponseDto>

    @POST("v1/reels/{postId}/like")
    suspend fun toggleLike(@Path("postId") postId: String): Response<LikeResponseDto>

    @POST("v1/reels/{postId}/save")
    suspend fun toggleSave(@Path("postId") postId: String): Response<SaveResponseDto>

    @POST("v1/reels/{postId}/share")
    suspend fun recordShare(
        @Path("postId") postId: String,
        @Body body: ShareRequestDto = ShareRequestDto()
    ): Response<ShareResponseDto>

    @POST("v1/reels/users/{targetUserId}/follow")
    suspend fun toggleFollow(@Path("targetUserId") targetUserId: String): Response<FollowToggleResponseDto>

    @POST("v1/reels/{postId}/watch/start")
    suspend fun startWatchSession(@Path("postId") postId: String): Response<WatchStartResponseDto>

    @POST("v1/reels/watch/{sessionId}/heartbeat")
    suspend fun sendWatchHeartbeat(
        @Path("sessionId") sessionId: String,
        @Body body: WatchHeartbeatRequestDto
    ): Response<WatchHeartbeatResponseDto>

    @GET("v1/reels/{postId}/download")
    suspend fun getDownloadUrl(@Path("postId") postId: String): Response<DownloadUrlResponseDto>

    @POST("v1/reels/{postId}/feedback")
    suspend fun sendFeedback(
        @Path("postId") postId: String,
        @Body body: FeedbackRequestDto
    ): Response<Map<String, String>>

    @POST("v1/reels/creators/{creatorId}/hide")
    suspend fun hideCreator(@Path("creatorId") creatorId: String): Response<Map<String, String>>

    @POST("v1/reels/users/{targetUserId}/block")
    suspend fun blockUser(@Path("targetUserId") targetUserId: String): Response<Map<String, String>>

    @POST("v1/reels/{postId}/report")
    suspend fun reportReel(
        @Path("postId") postId: String,
        @Body body: ReportReelRequestDto
    ): Response<Map<String, String>>

    @PATCH("v1/reels/{postId}")
    suspend fun editReel(
        @Path("postId") postId: String,
        @Body body: EditReelRequestDto
    ): Response<Map<String, String>>

    @PUT("v1/reels/{postId}/audience")
    suspend fun changeAudience(
        @Path("postId") postId: String,
        @Body body: AudienceRequestDto
    ): Response<Map<String, String>>

    @POST("v1/reels/{postId}/pin")
    suspend fun togglePin(@Path("postId") postId: String): Response<PinResponseDto>

    @DELETE("v1/reels/{postId}")
    suspend fun deleteReel(@Path("postId") postId: String): Response<Map<String, String>>
}
