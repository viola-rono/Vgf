package com.telefam.forrum.backend.posts

import com.telefam.forrum.backend.ApiErrorResponse
import com.telefam.forrum.backend.auth.AuthDatabase
import com.telefam.forrum.backend.contacts.AvatarUrlSigner
import com.telefam.forrum.backend.security.CryptoService
import com.telefam.forrum.backend.security.JwtService
import com.telefam.forrum.backend.stories.StoryMediaInspector
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.callid.callId
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.request.receiveChannel
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.slf4j.LoggerFactory
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.ceil

@Serializable
data class InitPostUploadRequest(
    val mediaKind: String, // PHOTO, VIDEO, THUMBNAIL
    val mimeType: String,
    val totalSizeBytes: Long,
    val chunkSizeBytes: Int = PostPolicies.DEFAULT_CHUNK_SIZE_BYTES,
    val expectedSha256: String? = null
)

@Serializable
data class InitPostUploadResponse(
    val uploadId: String,
    val chunkSizeBytes: Int,
    val totalChunks: Int,
    val uploadedChunkIndices: List<Int> = emptyList()
)

@Serializable
data class ChunkUploadResponse(
    val uploadId: String,
    val chunkIndex: Int,
    val receivedBytes: Int,
    val sha256Hex: String
)

@Serializable
data class UploadStatusResponse(
    val uploadId: String,
    val status: String,
    val totalChunks: Int,
    val uploadedChunkIndices: List<Int>,
    val storageKey: String? = null
)

@Serializable
data class CompleteUploadResponse(
    val uploadId: String,
    val storageKey: String,
    val totalSizeBytes: Long,
    val sha256Hex: String
)

@Serializable
data class CreatePostMediaDto(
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

@Serializable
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
    val musicSource: String? = null, // TELEFAM_AUDIO or API_CATALOG
    val media: List<CreatePostMediaDto> = emptyList()
)

@Serializable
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

@Serializable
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

@Serializable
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
    val publishState: String, // PROCESSING, PUBLISHED, DUPLICATE_REVIEW, REMOVED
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

@Serializable
data class ResolveDuplicateRequest(
    val action: String, // REMOVE, APPEAL, POST_ANYWAY
    val appealReason: String = ""
)

@Serializable
data class PostAudioTrackDto(
    val trackId: String,
    val title: String,
    val artist: String,
    val previewUrl: String,
    val artworkUrl: String? = null,
    val durationMs: Long = 30_000L,
    val source: String, // TELEFAM_AUDIO or API_CATALOG
    val isOriginalSound: Boolean = false,
    val usageCount: Long = 0L
)

@Serializable
data class PostAudioSearchResponse(
    val tracks: List<PostAudioTrackDto>
)

@Serializable
data class PostMentionCandidateDto(
    val userId: String,
    val displayName: String,
    val username: String,
    val avatarUrl: String? = null,
    val isVerified: Boolean = false
)

@Serializable
data class PostMentionsResponse(
    val users: List<PostMentionCandidateDto>
)

@Serializable
data class PostTopicDto(
    val topic: String,
    val postCount: Long
)

@Serializable
data class PostTopicsResponse(
    val topics: List<PostTopicDto>
)

fun Application.installPostRoutes(
    authDb: AuthDatabase,
    postDb: PostDatabase,
    storage: PostStorageService,
    jwtService: JwtService,
    crypto: CryptoService,
    publicBaseUrl: String,
    avatarUrlSigner: AvatarUrlSigner,
    httpClient: HttpClient = HttpClient(CIO)
) {
    val logger = LoggerFactory.getLogger("PostRoutes")
    val json = Json { ignoreUnknownKeys = true }
    val externalMusicCache = ConcurrentHashMap<String, Pair<Long, List<PostAudioTrackDto>>>()

    fun authenticate(call: ApplicationCall): UUID? {
        val header = call.request.header(HttpHeaders.Authorization) ?: return null
        if (!header.startsWith("Bearer ", ignoreCase = true)) return null
        val token = header.removePrefix("Bearer ").removePrefix("bearer ").trim()
        val claims = jwtService.verifyAccessClaims(token) ?: return null
        return claims.userId
    }

    suspend fun allowLimit(call: ApplicationCall, scope: String, userId: UUID, windowSec: Long, maxReq: Int): Boolean {
        val keyHash = crypto.hmacSha256Hex("usr:$userId:$scope")
        return when (authDb.consumeApiRateLimit(scope, keyHash, windowSec, maxReq)) {
            com.telefam.forrum.backend.auth.RateLimitDecision.Allowed -> true
            is com.telefam.forrum.backend.auth.RateLimitDecision.Blocked -> {
                call.respond(HttpStatusCode.TooManyRequests, ApiErrorResponse("RATE_LIMITED", "Too many requests."))
                false
            }
        }
    }

    fun toStatusResponse(rec: PostOwnerStatusRecord): PostStatusResponse {
        val dup = rec.duplicateMatch?.let { m ->
            DuplicateMatchDto(
                matchId = m.matchId.toString(),
                originalPostId = m.originalPostId.toString(),
                originalOwnerUserId = m.originalOwnerUserId.toString(),
                originalOwnerDisplayName = m.originalOwnerDisplayName,
                originalOwnerUsername = m.originalOwnerUsername,
                originalOwnerAvatarUrl = m.originalOwnerAvatarKey?.let { avatarUrlSigner.signAvatarUrl(publicBaseUrl, it)?.url },
                originalPreviewThumbUrl = m.originalPreviewThumbKey?.let { storage.signReadUrl(it)?.url },
                originalPreviewVideoUrl = m.originalPreviewVideoKey?.let { storage.signReadUrl(it)?.url },
                originalMediaKind = m.originalMediaKind,
                matchType = m.matchType,
                matchedFrames = m.matchedFrames,
                similarityRatio = m.similarityRatio
            )
        }
        return PostStatusResponse(
            postId = rec.postId.toString(),
            postKind = rec.postKind,
            caption = rec.caption,
            backgroundId = rec.backgroundId,
            fontId = rec.fontId,
            visibility = rec.visibility,
            allowComments = rec.allowComments,
            commentAudience = rec.commentAudience,
            allowDownloads = rec.allowDownloads,
            aiLabeledByOwner = rec.aiLabeledByOwner,
            aiDetected = rec.aiDetected,
            // Never expose internal moderation_state or risk scores to clients.
            publishState = rec.publishState,
            processingStage = rec.processingStage,
            processingProgress = rec.processingProgress,
            attributedToPostId = rec.attributedToPostId?.toString(),
            attributedToUserId = rec.attributedToUserId?.toString(),
            attributedOwnerName = rec.attributedOwnerName,
            attributedOwnerUsername = rec.attributedOwnerUsername,
            attributedOwnerAvatarUrl = rec.attributedOwnerAvatarKey?.let { avatarUrlSigner.signAvatarUrl(publicBaseUrl, it)?.url },
            media = rec.media.map { pm ->
                PostMediaResponseDto(
                    id = pm.id.toString(),
                    mediaKind = pm.mediaKind,
                    thumbnailUrl = (pm.manualThumbnailKey ?: pm.thumbnailKey)?.let { storage.signReadUrl(it)?.url },
                    mediaUrl = (pm.processedMediaKey ?: pm.originalStorageKey)?.let { storage.signReadUrl(it)?.url },
                    hlsUrl = pm.hlsPlaylistKey?.let { storage.signReadUrl(it)?.url },
                    captionVttUrl = pm.captionVttKey?.let { storage.signReadUrl(it)?.url },
                    qualitiesJson = pm.qualitiesJson,
                    durationMs = pm.durationMs,
                    width = pm.naturalWidth,
                    height = pm.naturalHeight,
                    processingState = pm.processingState
                )
            },
            duplicateMatch = dup,
            createdAtEpochMs = rec.createdAtEpochMs
        )
    }

    routing {
        route("/v1/posts") {

            // Signed read URL handler for post media, thumbnails, HLS segments, and extracted audio.
            get("/media/signed") {
                val key = call.request.queryParameters["key"].orEmpty()
                val exp = call.request.queryParameters["exp"]?.toLongOrNull() ?: 0L
                val sig = call.request.queryParameters["sig"].orEmpty()
                if (!storage.verifyReadToken(key, exp, sig)) {
                    return@get call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("FORBIDDEN", "Invalid or expired media link."))
                }
                val file = runCatching { storage.resolveSafeFile(key) }.getOrNull()
                    ?: return@get call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Media not found."))
                if (!file.isFile) {
                    return@get call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Media not found."))
                }
                val ct = when (file.extension.lowercase()) {
                    "jpg", "jpeg" -> ContentType.Image.JPEG
                    "png" -> ContentType.Image.PNG
                    "webp" -> ContentType("image", "webp")
                    "gif" -> ContentType.Image.GIF
                    "mp4" -> ContentType.Video.MP4
                    "mov" -> ContentType.Video.QuickTime
                    "webm" -> ContentType("video", "webm")
                    "m3u8" -> ContentType("application", "vnd.apple.mpegurl")
                    "ts" -> ContentType("video", "mp2t")
                    "aac" -> ContentType("audio", "aac")
                    "vtt" -> ContentType("text", "vtt")
                    else -> ContentType.Application.OctetStream
                }
                call.response.header(HttpHeaders.CacheControl, "private, max-age=600")
                call.response.header(HttpHeaders.AcceptRanges, "bytes")
                if (call.request.queryParameters["download"] == "1") {
                    val safeName = file.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                    call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=\"$safeName\"")
                }
                val fileLength = file.length()
                val rangeHeader = call.request.header(HttpHeaders.Range)
                if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=") && fileLength > 0L) {
                    val spec = rangeHeader.removePrefix("bytes=").substringBefore(",").trim()
                    val parts = spec.split("-")
                    val start = parts.getOrNull(0)?.toLongOrNull() ?: 0L
                    val end = parts.getOrNull(1)?.toLongOrNull()?.coerceAtMost(fileLength - 1L) ?: (fileLength - 1L)
                    if (start in 0 until fileLength && start <= end) {
                        val length = (end - start + 1L).toInt()
                        val buf = ByteArray(length)
                        java.io.RandomAccessFile(file, "r").use { raf ->
                            raf.seek(start)
                            raf.readFully(buf)
                        }
                        call.response.header(HttpHeaders.ContentRange, "bytes $start-$end/$fileLength")
                        call.respondBytes(buf, contentType = ct, status = HttpStatusCode.PartialContent)
                        return@get
                    }
                }
                call.respondBytes(file.readBytes(), contentType = ct)
            }

            // 1. Initialize resumable chunked upload session (up to 200 MB).
            post("/uploads/init") {
                val userId = authenticate(call) ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "POST_UPLOAD_USER", userId, 60L, 120)) return@post

                val req = runCatching { call.receive<InitPostUploadRequest>() }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid request."))
                val kind = req.mediaKind.trim().uppercase()
                if (kind !in setOf("PHOTO", "VIDEO", "THUMBNAIL")) {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_KIND", "Unsupported media kind."))
                }
                if (req.totalSizeBytes <= 0L || req.totalSizeBytes > PostPolicies.MAX_UPLOAD_BYTES) {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("FILE_TOO_LARGE", "Max upload size is 200 MB."))
                }
                if (StoryMediaInspector.extensionForDeclaredMime(req.mimeType) == null) {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_MIME", "Unsupported file type."))
                }

                val chunkSize = req.chunkSizeBytes.coerceIn(PostPolicies.MIN_CHUNK_SIZE_BYTES, PostPolicies.MAX_CHUNK_SIZE_BYTES)
                val totalChunks = ceil(req.totalSizeBytes.toDouble() / chunkSize.toDouble()).toInt().coerceIn(1, 1024)
                val session = postDb.createUploadSession(
                    ownerId = userId,
                    mediaKind = kind,
                    mimeType = req.mimeType.trim().lowercase(),
                    totalSizeBytes = req.totalSizeBytes,
                    chunkSizeBytes = chunkSize,
                    totalChunks = totalChunks,
                    expectedSha256 = req.expectedSha256
                )
                call.respond(
                    HttpStatusCode.OK,
                    InitPostUploadResponse(
                        uploadId = session.id.toString(),
                        chunkSizeBytes = session.chunkSizeBytes,
                        totalChunks = session.totalChunks
                    )
                )
            }

            // 2. Upload single chunk (idempotent retry supported).
            put("/uploads/{uploadId}/chunks/{chunkIndex}") {
                val userId = authenticate(call) ?: return@put call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "POST_UPLOAD_USER", userId, 60L, 240)) return@put

                val uploadId = runCatching { UUID.fromString(call.parameters["uploadId"]) }.getOrNull()
                    ?: return@put call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid upload id."))
                val chunkIndex = call.parameters["chunkIndex"]?.toIntOrNull()
                    ?: return@put call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_CHUNK", "Invalid chunk index."))

                val session = postDb.getUploadSessionForOwner(userId, uploadId)
                    ?: return@put call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Upload session not found."))
                if (session.status != "UPLOADING") {
                    return@put call.respond(HttpStatusCode.Conflict, ApiErrorResponse("UPLOAD_CLOSED", "Upload already completed."))
                }
                if (chunkIndex !in 0 until session.totalChunks) {
                    return@put call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_CHUNK", "Chunk index out of bounds."))
                }

                val bytes = call.receiveChannel().readRemaining().readByteArray()
                if (bytes.isEmpty() || bytes.size > PostPolicies.MAX_CHUNK_SIZE_BYTES + 1024) {
                    return@put call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_CHUNK_SIZE", "Invalid chunk payload size."))
                }

                val computedSha = PostStorageService.sha256Hex(bytes)
                val suppliedSha = call.request.header("X-Chunk-Sha256")?.trim()?.lowercase()
                if (!suppliedSha.isNullOrBlank() && suppliedSha != computedSha) {
                    return@put call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("CHECKSUM_MISMATCH", "Chunk integrity check failed."))
                }

                val tempKey = storage.generateChunkTempKey(uploadId, chunkIndex)
                storage.writeObject(tempKey, bytes)
                postDb.recordUploadChunk(userId, uploadId, chunkIndex, bytes.size, computedSha, tempKey)

                call.respond(HttpStatusCode.OK, ChunkUploadResponse(uploadId.toString(), chunkIndex, bytes.size, computedSha))
            }

            // 3. Query acknowledged chunks for resume after reconnect.
            get("/uploads/{uploadId}/status") {
                val userId = authenticate(call) ?: return@get call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                val uploadId = runCatching { UUID.fromString(call.parameters["uploadId"]) }.getOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid upload id."))
                val session = postDb.getUploadSessionForOwner(userId, uploadId)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Upload session not found."))
                call.respond(
                    HttpStatusCode.OK,
                    UploadStatusResponse(
                        uploadId = session.id.toString(),
                        status = session.status,
                        totalChunks = session.totalChunks,
                        uploadedChunkIndices = session.uploadedChunkIndices,
                        storageKey = session.storageKey
                    )
                )
            }

            // 4. Complete and atomically assemble chunks with magic-byte validation.
            post("/uploads/{uploadId}/complete") {
                val userId = authenticate(call) ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                val uploadId = runCatching { UUID.fromString(call.parameters["uploadId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid upload id."))
                val session = postDb.getUploadSessionForOwner(userId, uploadId)
                    ?: return@post call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Upload session not found."))

                if (session.status == "COMPLETED" && !session.storageKey.isNullOrBlank()) {
                    return@post call.respond(
                        HttpStatusCode.OK,
                        CompleteUploadResponse(uploadId.toString(), session.storageKey, session.totalSizeBytes, session.expectedSha256.orEmpty())
                    )
                }
                if (session.uploadedChunkIndices.size != session.totalChunks) {
                    return@post call.respond(
                        HttpStatusCode.Conflict,
                        ApiErrorResponse("INCOMPLETE_CHUNKS", "Missing upload chunks.")
                    )
                }

                val ext = StoryMediaInspector.extensionForDeclaredMime(session.mimeType) ?: "bin"
                val destKey = storage.generateOriginalKey(userId, ext)
                val (totalBytes, fullSha) = storage.assembleChunks(uploadId, session.chunkKeysInOrder, destKey)

                if (totalBytes > PostPolicies.MAX_UPLOAD_BYTES) {
                    runCatching { storage.resolveSafeFile(destKey).delete() }
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("FILE_TOO_LARGE", "Max upload size is 200 MB."))
                }
                if (!session.expectedSha256.isNullOrBlank() && !session.expectedSha256.equals(fullSha, ignoreCase = true)) {
                    runCatching { storage.resolveSafeFile(destKey).delete() }
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("CHECKSUM_MISMATCH", "Assembled file checksum mismatch."))
                }

                // Magic-byte verification against declared MIME kind.
                val head = ByteArray(minOf(totalBytes, 64L).toInt()).also { buf ->
                    storage.resolveSafeFile(destKey).inputStream().use { it.read(buf) }
                }
                val detected = StoryMediaInspector.detectMimeByMagicBytes(head)
                val expectsVideo = session.mediaKind == "VIDEO"
                if (detected == null || (expectsVideo && !detected.startsWith("video/")) || (!expectsVideo && !detected.startsWith("image/"))) {
                    runCatching { storage.resolveSafeFile(destKey).delete() }
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_MEDIA", "Uploaded file format is invalid."))
                }

                postDb.markUploadCompleted(userId, uploadId, destKey)
                call.respond(HttpStatusCode.OK, CompleteUploadResponse(uploadId.toString(), destKey, totalBytes, fullSha))
            }

            // 5. Create post & enqueue background worker job.
            post("") {
                val userId = authenticate(call) ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "POST_CREATE_USER", userId, 60L, 20)) return@post

                val req = runCatching { call.receive<CreatePostRequest>() }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid post payload."))

                val rawCaption = req.caption.trim()
                if (rawCaption.length > PostPolicies.MAX_CAPTION_LENGTH) {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("CAPTION_TOO_LONG", "Max 5000 characters."))
                }

                val hasPhotos = req.media.any { it.mediaKind.equals("PHOTO", true) }
                val hasVideos = req.media.any { it.mediaKind.equals("VIDEO", true) }
                if (hasPhotos && hasVideos) {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("MIXED_MEDIA", "Choose photos or a video."))
                }
                if (req.media.count { it.mediaKind.equals("PHOTO", true) } > PostPolicies.MAX_PHOTOS_PER_POST) {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("TOO_MANY_PHOTOS", "Max 20 photos allowed."))
                }
                if (req.media.count { it.mediaKind.equals("VIDEO", true) } > 1) {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("TOO_MANY_VIDEOS", "Max 1 video per post."))
                }
                if (rawCaption.isEmpty() && req.media.isEmpty()) {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("EMPTY_POST", "Write a message or attach media."))
                }

                // Ownership boundary: every referenced storage key must belong to caller's prefix.
                val ownerPrefix = "originals/$userId/"
                for (m in req.media) {
                    if (!storage.isSafeKey(m.originalStorageKey) || !m.originalStorageKey.startsWith(ownerPrefix)) {
                        return@post call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("FORBIDDEN_MEDIA", "Invalid media reference."))
                    }
                    if (!m.manualThumbnailKey.isNullOrBlank() &&
                        (!storage.isSafeKey(m.manualThumbnailKey) || !m.manualThumbnailKey.startsWith(ownerPrefix))
                    ) {
                        return@post call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("FORBIDDEN_MEDIA", "Invalid thumbnail reference."))
                    }
                }

                // Validate external music preview URL against allowlist.
                val musicSource = req.musicSource?.trim()?.uppercase()?.takeIf { it in setOf("TELEFAM_AUDIO", "API_CATALOG") }
                if (musicSource == "API_CATALOG" && !req.musicPreviewUrl.isNullOrBlank() &&
                    !StoryMediaInspector.isAllowedMusicPreviewUrl(req.musicPreviewUrl)
                ) {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_MUSIC", "Unsupported audio source."))
                }

                val postKind = when {
                    hasVideos -> "VIDEO"
                    hasPhotos -> "PHOTO"
                    else -> "TEXT"
                }

                // Apply automatic profanity filtering.
                val filtered = PostProfanityFilter.filter(rawCaption)
                val backgroundId = PostPolicies.resolveBackgroundId(req.backgroundId, postKind, filtered.sanitizedText)
                val fontId = PostPolicies.normalizeFontId(req.fontId)
                val visibility = PostPolicies.normalizeVisibility(req.visibility)
                val commentAudience = PostPolicies.normalizeCommentAudience(req.commentAudience, req.allowComments)
                val mentions = PostContentExtractor.extractMentions(filtered.sanitizedText)

                val mediaInputs = req.media.map {
                    PostMediaInput(
                        mediaKind = it.mediaKind.uppercase(),
                        mimeType = it.mimeType?.take(64),
                        fileSizeBytes = it.fileSizeBytes.coerceIn(0L, PostPolicies.MAX_UPLOAD_BYTES),
                        naturalWidth = it.naturalWidth.coerceIn(0, 16_000),
                        naturalHeight = it.naturalHeight.coerceIn(0, 16_000),
                        durationMs = it.durationMs.coerceIn(0L, PostPolicies.MAX_VIDEO_DURATION_MS),
                        trimStartMs = it.trimStartMs.coerceAtLeast(0L),
                        trimEndMs = it.trimEndMs.coerceAtLeast(0L),
                        autoTrimmed = it.autoTrimmed,
                        originalStorageKey = it.originalStorageKey,
                        manualThumbnailKey = it.manualThumbnailKey?.takeIf { k -> k.isNotBlank() },
                        coverFrameMs = it.coverFrameMs.coerceAtLeast(0L)
                    )
                }

                val postId = postDb.createPost(
                    ownerId = userId,
                    postKind = postKind,
                    caption = filtered.sanitizedText,
                    backgroundId = backgroundId,
                    fontId = fontId,
                    visibility = visibility,
                    allowComments = req.allowComments,
                    commentAudience = commentAudience,
                    allowDownloads = req.allowDownloads,
                    aiLabeledByOwner = req.aiLabeledByOwner,
                    musicTrackId = req.musicTrackId?.take(120),
                    musicTitle = req.musicTitle?.take(120),
                    musicArtist = req.musicArtist?.take(120),
                    musicPreviewUrl = req.musicPreviewUrl?.take(1000),
                    musicArtworkUrl = req.musicArtworkUrl?.take(1000),
                    musicSource = musicSource,
                    mediaInputs = mediaInputs,
                    initialProfanityHits = filtered.matchedTerms,
                    mentionUsernames = mentions
                )

                val created = postDb.getPostStatusForOwner(userId, postId)
                    ?: return@post call.respond(HttpStatusCode.InternalServerError, ApiErrorResponse("SERVER_ERROR", "Unable to load post."))
                logger.info("request_id={} event=post_created post_id={} kind={} media={}", call.callId, postId, postKind, mediaInputs.size)
                call.respond(HttpStatusCode.Created, toStatusResponse(created))
            }

            // 6. Poll post processing & duplicate match status (never exposes moderation_state).
            get("/{postId}/status") {
                val userId = authenticate(call) ?: return@get call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                val postId = runCatching { UUID.fromString(call.parameters["postId"]) }.getOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post id."))
                val rec = postDb.getPostStatusForOwner(userId, postId)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Post not found."))
                call.respond(HttpStatusCode.OK, toStatusResponse(rec))
            }

            // 7. Resolve duplicate fingerprint match (REMOVE / APPEAL / POST_ANYWAY with attribution).
            post("/{postId}/duplicate/resolve") {
                val userId = authenticate(call) ?: return@post call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "POST_DUPLICATE_USER", userId, 60L, 30)) return@post
                val postId = runCatching { UUID.fromString(call.parameters["postId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid post id."))
                val req = runCatching { call.receive<ResolveDuplicateRequest>() }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid request."))
                val action = req.action.trim().uppercase()
                if (action !in setOf("REMOVE", "APPEAL", "POST_ANYWAY")) {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ACTION", "Unsupported resolution."))
                }
                val updated = postDb.resolveDuplicateMatch(userId, postId, action, req.appealReason.trim())
                    ?: return@post call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Post or match not found."))
                call.respond(HttpStatusCode.OK, toStatusResponse(updated))
            }

            // 8. Unified Song Search: Telefam extracted audio library + cached external songs API.
            get("/audio/search") {
                val userId = authenticate(call) ?: return@get call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "POST_AUDIO_SEARCH_USER", userId, 60L, 45)) return@get
                val q = call.request.queryParameters["q"]?.trim().orEmpty().take(80)

                val telefamTracks = postDb.searchAudioTracks(q, limit = 15).mapNotNull { t ->
                    val signedUrl = t.storageKey?.let { storage.signReadUrl(it)?.url } ?: t.previewUrl ?: return@mapNotNull null
                    PostAudioTrackDto(
                        trackId = t.id.toString(),
                        title = t.title,
                        artist = t.artist,
                        previewUrl = signedUrl,
                        artworkUrl = t.artworkUrl,
                        durationMs = t.durationMs,
                        source = "TELEFAM_AUDIO",
                        isOriginalSound = t.isOriginalSound,
                        usageCount = t.usageCount
                    )
                }

                val apiQuery = q.ifBlank { "afrobeats" }
                val cacheKey = apiQuery.lowercase()
                val now = System.currentTimeMillis()
                val cached = externalMusicCache[cacheKey]
                val apiTracks = if (cached != null && now - cached.first < 15 * 60 * 1000L) {
                    cached.second
                } else {
                    val fetched = runCatching {
                        val res = httpClient.get("https://itunes.apple.com/search") {
                            parameter("term", apiQuery)
                            parameter("media", "music")
                            parameter("entity", "song")
                            parameter("limit", "15")
                        }.bodyAsText()
                        val arr = json.parseToJsonElement(res).jsonObject["results"]?.jsonArray.orEmpty()
                        arr.mapNotNull { elem ->
                            val o = elem.jsonObject
                            val preview = o["previewUrl"]?.jsonPrimitive?.content.orEmpty()
                            if (!StoryMediaInspector.isAllowedMusicPreviewUrl(preview)) return@mapNotNull null
                            PostAudioTrackDto(
                                trackId = o["trackId"]?.jsonPrimitive?.content.orEmpty(),
                                title = o["trackName"]?.jsonPrimitive?.content.orEmpty().take(100),
                                artist = o["artistName"]?.jsonPrimitive?.content.orEmpty().take(100),
                                previewUrl = preview,
                                artworkUrl = o["artworkUrl100"]?.jsonPrimitive?.content,
                                durationMs = o["trackTimeMillis"]?.jsonPrimitive?.longOrNull ?: 30_000L,
                                source = "API_CATALOG"
                            )
                        }
                    }.getOrDefault(emptyList())
                    if (fetched.isNotEmpty()) externalMusicCache[cacheKey] = now to fetched
                    fetched
                }

                call.respond(HttpStatusCode.OK, PostAudioSearchResponse(telefamTracks + apiTracks))
            }

            // 9. Friend mention search for @ autocomplete.
            get("/mentions/search") {
                val userId = authenticate(call) ?: return@get call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                if (!allowLimit(call, "POST_MENTIONS_USER", userId, 60L, 90)) return@get
                val q = call.request.queryParameters["q"]?.trim().orEmpty().take(40)
                val friends = postDb.searchFriendsForMention(userId, q, limit = 20).map { f ->
                    PostMentionCandidateDto(
                        userId = f.userId.toString(),
                        displayName = f.displayName,
                        username = f.username,
                        avatarUrl = f.avatarKey?.let { avatarUrlSigner.signAvatarUrl(publicBaseUrl, it)?.url },
                        isVerified = f.isVerified
                    )
                }
                call.respond(HttpStatusCode.OK, PostMentionsResponse(friends))
            }

            // 10. Trending extracted topics for recommendation & discovery.
            get("/topics/trending") {
                authenticate(call) ?: return@get call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Sign in required."))
                val topics = postDb.getTrendingTopics(25).map { (topic, count) -> PostTopicDto(topic, count) }
                call.respond(HttpStatusCode.OK, PostTopicsResponse(topics))
            }
        }
    }
}
