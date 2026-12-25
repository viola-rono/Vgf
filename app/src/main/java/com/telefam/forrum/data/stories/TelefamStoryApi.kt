package com.telefam.forrum.data.stories

import com.squareup.moshi.JsonClass
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class PresignStoryUploadRequest(
    val mediaKind: String,
    val mimeType: String,
    val fileSizeBytes: Long
)

@JsonClass(generateAdapter = true)
data class PresignStoryUploadResponse(
    val storageKey: String,
    val uploadUrl: String,
    val method: String,
    val mode: String,
    val expiresAtEpochSec: Long
)

@JsonClass(generateAdapter = true)
data class CreateStoryItemPayload(
    val mediaKind: String,
    val mimeType: String? = null,
    val fileSizeBytes: Long = 0L,
    val naturalWidth: Int = 0,
    val naturalHeight: Int = 0,
    val durationMs: Long = 0L,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val originalStorageKey: String? = null,
    val textBody: String? = null,
    val textBgId: String? = null,
    val textColorHex: String? = null,
    val textFontId: String? = null,
    val overlaysJson: String = "[]"
)

@JsonClass(generateAdapter = true)
data class CreateStoryRequest(
    val visibility: String = "PUBLIC",
    val expiresHours: Int = 24,
    val aiLabeledByOwner: Boolean = false,
    val locationLabel: String? = null,
    val linkUrl: String? = null,
    val linkLabel: String? = null,
    val musicTrackId: String? = null,
    val musicTitle: String? = null,
    val musicArtist: String? = null,
    val musicPreviewUrl: String? = null,
    val musicArtworkUrl: String? = null,
    val customAudienceIds: List<String> = emptyList(),
    val items: List<CreateStoryItemPayload>
)

@JsonClass(generateAdapter = true)
data class UpdateStoryPrivacyRequest(
    val visibility: String,
    val customAudienceIds: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class StoryMuteRequest(val muted: Boolean)

@JsonClass(generateAdapter = true)
data class StoryReportRequest(
    val reason: String,
    val details: String = ""
)

@JsonClass(generateAdapter = true)
data class StoryFeedResponse(val items: List<StoryGroupModel>)

@JsonClass(generateAdapter = true)
data class StoryAudienceListResponse(val items: List<StoryAudienceMember>)

@JsonClass(generateAdapter = true)
data class StoryMusicSearchResponse(val items: List<StoryMusicTrack>)

@JsonClass(generateAdapter = true)
data class StoryLikeToggleResponse(
    val liked: Boolean,
    val likesCount: Long
)

@JsonClass(generateAdapter = true)
data class StoryOkResponse(val ok: Boolean = true)

@JsonClass(generateAdapter = true)
data class StoryReportResponse(val reportId: String)

@JsonClass(generateAdapter = true)
data class StoryAppealRequest(val note: String = "")

@JsonClass(generateAdapter = true)
data class StoryAppealResponse(val status: String)

interface TelefamStoryApi {
    @POST("v1/stories/uploads/presign")
    suspend fun presignUpload(@Body request: PresignStoryUploadRequest): PresignStoryUploadResponse

    @POST("v1/stories")
    suspend fun createStory(@Body request: CreateStoryRequest): StoryGroupModel

    @GET("v1/stories/feed")
    suspend fun getFeed(
        @Query("includeSeen") includeSeen: Boolean = true,
        @Header("If-None-Match") ifNoneMatch: String? = null
    ): Response<StoryFeedResponse>

    @GET("v1/stories/friends")
    suspend fun getMutualFriends(): StoryAudienceListResponse

    @GET("v1/stories/music/search")
    suspend fun searchMusic(@Query("q") query: String): StoryMusicSearchResponse

    @GET("v1/stories/{storyId}")
    suspend fun getStory(@Path("storyId") storyId: String): StoryGroupModel

    @PATCH("v1/stories/{storyId}/privacy")
    suspend fun updatePrivacy(
        @Path("storyId") storyId: String,
        @Body request: UpdateStoryPrivacyRequest
    ): StoryOkResponse

    @DELETE("v1/stories/{storyId}")
    suspend fun deleteStory(@Path("storyId") storyId: String): StoryOkResponse

    @POST("v1/stories/items/{itemId}/view")
    suspend fun recordView(@Path("itemId") itemId: String): StoryOkResponse

    @GET("v1/stories/items/{itemId}/viewers")
    suspend fun listViewers(@Path("itemId") itemId: String): StoryAudienceListResponse

    @POST("v1/stories/items/{itemId}/like")
    suspend fun toggleLike(@Path("itemId") itemId: String): StoryLikeToggleResponse

    @GET("v1/stories/items/{itemId}/likes")
    suspend fun listLikers(@Path("itemId") itemId: String): StoryAudienceListResponse

    @POST("v1/stories/users/{targetId}/mute")
    suspend fun setMuted(
        @Path("targetId") targetId: String,
        @Body request: StoryMuteRequest
    ): StoryOkResponse

    @POST("v1/stories/items/{itemId}/report")
    suspend fun reportItem(
        @Path("itemId") itemId: String,
        @Body request: StoryReportRequest
    ): StoryReportResponse

    @POST("v1/stories/{storyId}/appeal")
    suspend fun submitAppeal(
        @Path("storyId") storyId: String,
        @Body request: StoryAppealRequest
    ): StoryAppealResponse
}
