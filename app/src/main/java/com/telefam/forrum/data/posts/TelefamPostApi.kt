package com.telefam.forrum.data.posts

import com.squareup.moshi.JsonClass
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class InitPostUploadRequest(
    val mediaKind: String,
    val mimeType: String,
    val totalSizeBytes: Long,
    val chunkSizeBytes: Int = PostCatalog.CHUNK_SIZE_BYTES,
    val expectedSha256: String? = null
)

@JsonClass(generateAdapter = true)
data class InitPostUploadResponse(
    val uploadId: String,
    val chunkSizeBytes: Int,
    val totalChunks: Int,
    val uploadedChunkIndices: List<Int> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ChunkUploadResponse(
    val uploadId: String,
    val chunkIndex: Int,
    val receivedBytes: Int,
    val sha256Hex: String
)

@JsonClass(generateAdapter = true)
data class UploadStatusResponse(
    val uploadId: String,
    val status: String,
    val totalChunks: Int,
    val uploadedChunkIndices: List<Int> = emptyList(),
    val storageKey: String? = null
)

@JsonClass(generateAdapter = true)
data class CompleteUploadResponse(
    val uploadId: String,
    val storageKey: String,
    val totalSizeBytes: Long,
    val sha256Hex: String
)

@JsonClass(generateAdapter = true)
data class CreatePostMediaPayload(
    val mediaKind: String,
    val mimeType: String? = null,
    val fileSizeBytes: Long = 0L,
    val naturalWidth: Int = 0,
    val naturalHeight: Int = 0,
    val durationMs: Long = 0L,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val autoTrimmed: Boolean = false,
    val originalStorageKey: String,
    val manualThumbnailKey: String? = null,
    val coverFrameMs: Long = 0L
)

@JsonClass(generateAdapter = true)
data class CreatePostRequest(
    val caption: String = "",
    val backgroundId: String? = null,
    val fontId: String = "inter",
    val visibility: String = "PUBLIC",
    val allowComments: Boolean = true,
    val commentAudience: String = "EVERYONE",
    val allowDownloads: Boolean = true,
    val aiLabeledByOwner: Boolean = false,
    val musicTrackId: String? = null,
    val musicTitle: String? = null,
    val musicArtist: String? = null,
    val musicPreviewUrl: String? = null,
    val musicArtworkUrl: String? = null,
    val musicSource: String? = null,
    val media: List<CreatePostMediaPayload> = emptyList()
)

@JsonClass(generateAdapter = true)
data class PostMediaResponseDto(
    val id: String,
    val mediaKind: String,
    val thumbnailUrl: String? = null,
    val mediaUrl: String? = null,
    val hlsUrl: String? = null,
    val captionVttUrl: String? = null,
    val qualitiesJson: String = "[]",
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val processingState: String = "QUEUED"
)

@JsonClass(generateAdapter = true)
data class DuplicateMatchDto(
    val matchId: String,
    val originalPostId: String,
    val originalOwnerUserId: String,
    val originalOwnerDisplayName: String,
    val originalOwnerUsername: String,
    val originalOwnerAvatarUrl: String? = null,
    val originalPreviewThumbUrl: String? = null,
    val originalPreviewVideoUrl: String? = null,
    val originalMediaKind: String = "PHOTO",
    val matchType: String = "SIMILAR",
    val matchedFrames: Int = 1,
    val similarityRatio: Double = 1.0
)

@JsonClass(generateAdapter = true)
data class PostStatusResponse(
    val postId: String,
    val postKind: String,
    val caption: String,
    val backgroundId: String? = null,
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
    val attributedToPostId: String? = null,
    val attributedToUserId: String? = null,
    val attributedOwnerName: String? = null,
    val attributedOwnerUsername: String? = null,
    val attributedOwnerAvatarUrl: String? = null,
    val media: List<PostMediaResponseDto> = emptyList(),
    val duplicateMatch: DuplicateMatchDto? = null,
    val createdAtEpochMs: Long
)

@JsonClass(generateAdapter = true)
data class ResolveDuplicateRequest(
    val action: String, // REMOVE, APPEAL, POST_ANYWAY
    val appealReason: String = ""
)

@JsonClass(generateAdapter = true)
data class PostAudioTrackDto(
    val trackId: String,
    val title: String,
    val artist: String,
    val previewUrl: String,
    val artworkUrl: String? = null,
    val durationMs: Long = 30_000L,
    val source: String = "API_CATALOG",
    val isOriginalSound: Boolean = false,
    val usageCount: Long = 0L
)

@JsonClass(generateAdapter = true)
data class PostAudioSearchResponse(
    val tracks: List<PostAudioTrackDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class PostMentionCandidateDto(
    val userId: String,
    val displayName: String,
    val username: String,
    val avatarUrl: String? = null,
    val isVerified: Boolean = false
)

@JsonClass(generateAdapter = true)
data class PostMentionsResponse(
    val users: List<PostMentionCandidateDto> = emptyList()
)

interface TelefamPostApi {
    @POST("v1/posts/uploads/init")
    suspend fun initUpload(@Body request: InitPostUploadRequest): InitPostUploadResponse

    @PUT("v1/posts/uploads/{uploadId}/chunks/{chunkIndex}")
    suspend fun uploadChunk(
        @Path("uploadId") uploadId: String,
        @Path("chunkIndex") chunkIndex: Int,
        @Header("X-Chunk-Sha256") sha256Hex: String,
        @Body body: RequestBody
    ): ChunkUploadResponse

    @GET("v1/posts/uploads/{uploadId}/status")
    suspend fun getUploadStatus(@Path("uploadId") uploadId: String): UploadStatusResponse

    @POST("v1/posts/uploads/{uploadId}/complete")
    suspend fun completeUpload(@Path("uploadId") uploadId: String): CompleteUploadResponse

    @POST("v1/posts")
    suspend fun createPost(@Body request: CreatePostRequest): PostStatusResponse

    @GET("v1/posts/{postId}/status")
    suspend fun getPostStatus(@Path("postId") postId: String): PostStatusResponse

    @POST("v1/posts/{postId}/duplicate/resolve")
    suspend fun resolveDuplicate(
        @Path("postId") postId: String,
        @Body request: ResolveDuplicateRequest
    ): PostStatusResponse

    @GET("v1/posts/audio/search")
    suspend fun searchAudio(@Query("q") query: String): PostAudioSearchResponse

    @GET("v1/posts/mentions/search")
    suspend fun searchMentions(@Query("q") query: String): PostMentionsResponse
}
