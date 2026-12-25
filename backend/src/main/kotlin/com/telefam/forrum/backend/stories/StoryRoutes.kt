package com.telefam.forrum.backend.stories

import com.telefam.forrum.backend.ApiErrorResponse
import com.telefam.forrum.backend.auth.AuthDatabase
import com.telefam.forrum.backend.contacts.AvatarUrlSigner
import com.telefam.forrum.backend.security.CryptoService
import com.telefam.forrum.backend.security.JwtService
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
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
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

@Serializable
data class PresignStoryUploadRequest(
    val mediaKind: String, // "PHOTO" or "VIDEO"
    val mimeType: String,
    val fileSizeBytes: Long
)

@Serializable
data class PresignStoryUploadResponse(
    val storageKey: String,
    val uploadUrl: String,
    val method: String,
    val mode: String,
    val expiresAtEpochSec: Long
)

@Serializable
data class CreateStoryItemDto(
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

@Serializable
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
    val items: List<CreateStoryItemDto>
)

@Serializable
data class UpdateStoryPrivacyRequest(
    val visibility: String,
    val customAudienceIds: List<String> = emptyList()
)

@Serializable
data class StoryReportRequest(
    val reason: String = "OTHER",
    val details: String = ""
)

@Serializable
data class StoryMuteRequest(
    val muted: Boolean
)

@Serializable
data class StoryLikeToggleResponse(
    val liked: Boolean,
    val likesCount: Long
)

@Serializable
data class StoryMusicTrackDto(
    val trackId: String,
    val title: String,
    val artist: String,
    val previewUrl: String,
    val artworkUrl: String? = null,
    val durationMs: Long = 30_000L
)

@Serializable
data class StoryMusicSearchResponse(
    val items: List<StoryMusicTrackDto>
)

@Serializable
data class StoryItemWireDto(
    val id: String,
    val storyId: String,
    val sortOrder: Int,
    val mediaKind: String,
    val naturalWidth: Int,
    val naturalHeight: Int,
    val durationMs: Long,
    val trimStartMs: Long,
    val trimEndMs: Long,
    val mediaUrl: String? = null,
    val hlsUrl: String? = null,
    val audioFallbackUrl: String? = null,
    val thumbnailUrl: String? = null,
    val captionUrl: String? = null,
    val textBody: String? = null,
    val textBgId: String? = null,
    val textColorHex: String? = null,
    val textFontId: String? = null,
    val overlaysJson: String = "[]",
    val processingState: String = "READY",
    val isViewed: Boolean = false,
    val isLiked: Boolean = false,
    val viewsCount: Long = 0L,
    val likesCount: Long = 0L,
    val createdAtEpochMs: Long = 0L
)

@Serializable
data class StoryGroupWireDto(
    val storyId: String,
    val ownerId: String,
    val ownerDisplayName: String,
    val ownerUsername: String,
    val ownerAvatarUrl: String? = null,
    val ownerOnline: Boolean = false,
    val isOwner: Boolean,
    val isMutualFriend: Boolean,
    val isFollowing: Boolean,
    val visibility: String,
    val expiresHours: Int,
    val status: String,
    val aiLabeled: Boolean,
    val locationLabel: String? = null,
    val linkUrl: String? = null,
    val linkLabel: String? = null,
    val musicTitle: String? = null,
    val musicArtist: String? = null,
    val musicPreviewUrl: String? = null,
    val musicArtworkUrl: String? = null,
    val createdAtEpochMs: Long,
    val expiresAtEpochMs: Long,
    val allViewed: Boolean,
    val firstUnseenIndex: Int,
    val customAudienceIds: List<String> = emptyList(),
    val moderationStatus: String? = null,
    val moderationReason: String? = null,
    val moderationCategories: List<String> = emptyList(),
    val appealStatus: String? = null,
    val items: List<StoryItemWireDto>
)

@Serializable
data class StoryFeedResponse(
    val items: List<StoryGroupWireDto>
)

@Serializable
data class StoryAudienceMemberDto(
    val userId: String,
    val displayName: String,
    val username: String,
    val avatarUrl: String? = null,
    val isMutualFriend: Boolean,
    val timestampEpochMs: Long
)

@Serializable
data class StoryAudienceListResponse(
    val items: List<StoryAudienceMemberDto>
)

@Serializable
data class StoryJobStatusResponse(
    val jobId: String,
    val storyId: String,
    val storyItemId: String,
    val status: String,
    val stage: String,
    val attempts: Int,
    val maxAttempts: Int,
    val lastError: String? = null,
    val processingDurationMs: Long
)

@Serializable
data class StoryWorkerMetricsResponse(
    val queuedCount: Long,
    val runningCount: Long,
    val completedCount: Long,
    val failedCount: Long,
    val deadLetterCount: Long,
    val avgDurationMs: Long,
    val s3Enabled: Boolean
)

@Serializable
data class StoryOkResponse(
    val ok: Boolean = true
)

@Serializable
data class StoryUploadAckResponse(
    val ok: Boolean = true,
    val bytes: Long
)

@Serializable
data class StoryMuteResponse(
    val ok: Boolean = true,
    val muted: Boolean
)

@Serializable
data class StoryReportResponse(
    val reportId: String
)

@Serializable
data class StoryAppealRequest(
    val note: String = ""
)

@Serializable
data class StoryAppealResponse(
    val status: String
)

fun Application.installStoryRoutes(
    authDb: AuthDatabase,
    storyDb: StoryDatabase,
    storage: StoryStorageService,
    jwtService: JwtService,
    crypto: CryptoService,
    publicBaseUrl: String,
    avatarUrlSigner: AvatarUrlSigner
) {
    val logger = LoggerFactory.getLogger("TelefamStoryRoutes")
    val httpClient = HttpClient(CIO)
    val json = Json { ignoreUnknownKeys = true }
    val musicCache = ConcurrentHashMap<String, Pair<Long, List<StoryMusicTrackDto>>>()

    suspend fun authenticate(call: ApplicationCall): UUID? {
        val header = call.request.header(HttpHeaders.Authorization)?.trim().orEmpty()
        if (!header.startsWith("Bearer ")) {
            call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Session expired."))
            return null
        }
        val claims = jwtService.verifyAccessClaims(header.removePrefix("Bearer ").trim()) ?: run {
            call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Session expired."))
            return null
        }
        return claims.userId
    }

    suspend fun allowLimit(call: ApplicationCall, scope: String, userId: UUID, windowSec: Long, max: Int): Boolean {
        val keyHash = crypto.hmacSha256Hex("usr:$userId")
        val decision = authDb.consumeApiRateLimit(scope, keyHash, windowSec, max)
        return when (decision) {
            is com.telefam.forrum.backend.auth.RateLimitDecision.Allowed -> true
            is com.telefam.forrum.backend.auth.RateLimitDecision.Blocked -> {
                call.response.header(HttpHeaders.RetryAfter, decision.retryAfterSeconds.toString())
                call.respond(HttpStatusCode.TooManyRequests, ApiErrorResponse("RATE_LIMITED", "Too many requests."))
                false
            }
        }
    }

    fun toWire(group: StoryGroupRecord): StoryGroupWireDto {
        val online = System.currentTimeMillis() - group.ownerLastActiveAtEpochMs < 180_000L
        val avatar = group.ownerAvatarKey?.let { avatarUrlSigner.signAvatarUrl(publicBaseUrl, it)?.url }
        return StoryGroupWireDto(
            storyId = group.storyId.toString(),
            ownerId = group.ownerId.toString(),
            ownerDisplayName = group.ownerDisplayName,
            ownerUsername = group.ownerUsername,
            ownerAvatarUrl = avatar,
            ownerOnline = online,
            isOwner = group.isOwner,
            isMutualFriend = group.isMutualFriend,
            isFollowing = group.isFollowing,
            visibility = group.visibility,
            expiresHours = group.expiresHours,
            status = group.status,
            aiLabeled = group.aiLabeledByOwner || group.aiDetected,
            locationLabel = group.locationLabel,
            linkUrl = group.linkUrl,
            linkLabel = group.linkLabel,
            musicTitle = group.musicTitle,
            musicArtist = group.musicArtist,
            musicPreviewUrl = group.musicPreviewUrl,
            musicArtworkUrl = group.musicArtworkUrl,
            createdAtEpochMs = group.createdAtEpochMs,
            expiresAtEpochMs = group.expiresAtEpochMs,
            allViewed = group.allItemsViewed,
            firstUnseenIndex = group.firstUnseenIndex,
            customAudienceIds = group.customAudienceIds.map { it.toString() },
            moderationStatus = if (group.isOwner) group.moderationStatus else null,
            moderationReason = if (group.isOwner) {
                val hasVideo = group.items.any { it.mediaKind == "VIDEO" }
                when (group.moderationStatus) {
                    "REJECTED" -> if (hasVideo) "Video removed because of violations" else "Story removed because of violations"
                    "FLAGGED" -> if (hasVideo) "Video flagged for possible violations" else "Story flagged for possible violations"
                    else -> null
                }
            } else null,
            moderationCategories = if (group.isOwner) {
                runCatching {
                    json.parseToJsonElement(group.moderationCategoriesJson).jsonArray.map { it.jsonPrimitive.content }
                }.getOrDefault(emptyList())
            } else {
                emptyList()
            },
            appealStatus = if (group.isOwner) group.appealStatus else null,
            items = group.items.map { item ->
                val rawMediaKey = item.processedMediaKey ?: item.originalStorageKey
                // For VIDEO, only serve a real extracted JPEG thumbnail (never point image loaders at raw MP4!).
                val thumbKey = if (item.mediaKind == "VIDEO") item.thumbnailKey else (item.thumbnailKey ?: rawMediaKey)
                val audioFallbackKey = item.hlsPlaylistKey
                    ?.takeIf { !storage.isS3Enabled && it.endsWith("master.m3u8") }
                    ?.replace("master.m3u8", "audio/stream.m3u8")
                    ?.takeIf { storage.readLocalObject(it) != null }
                StoryItemWireDto(
                    id = item.id.toString(),
                    storyId = item.storyId.toString(),
                    sortOrder = item.sortOrder,
                    mediaKind = item.mediaKind,
                    naturalWidth = item.naturalWidth,
                    naturalHeight = item.naturalHeight,
                    durationMs = item.durationMs,
                    trimStartMs = item.trimStartMs,
                    trimEndMs = item.trimEndMs,
                    mediaUrl = storage.signReadUrl(rawMediaKey)?.url,
                    hlsUrl = storage.signReadUrl(item.hlsPlaylistKey)?.url,
                    audioFallbackUrl = storage.signReadUrl(audioFallbackKey)?.url,
                    thumbnailUrl = storage.signReadUrl(thumbKey)?.url,
                    captionUrl = storage.signReadUrl(item.captionVttKey)?.url,
                    textBody = item.textBody,
                    textBgId = item.textBgId,
                    textColorHex = item.textColorHex,
                    textFontId = item.textFontId,
                    overlaysJson = item.overlaysJson,
                    processingState = item.processingState,
                    isViewed = item.isViewedByViewer,
                    isLiked = item.isLikedByViewer,
                    viewsCount = if (group.isOwner) item.viewsCount else 0L,
                    likesCount = if (group.isOwner) item.likesCount else 0L,
                    createdAtEpochMs = item.createdAtEpochMs
                )
            }
        )
    }

    routing {
        route("/v1/stories") {
            post("/uploads/presign") {
                val userId = authenticate(call) ?: return@post
                if (!allowLimit(call, "STORIES_UPLOAD_USER", userId, 60L, 30)) return@post
                val req = runCatching { call.receive<PresignStoryUploadRequest>() }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid request."))
                if (req.fileSizeBytes <= 0L || req.fileSizeBytes > StoryMediaInspector.MAX_UPLOAD_BYTES) {
                    return@post call.respond(HttpStatusCode.PayloadTooLarge, ApiErrorResponse("FILE_TOO_LARGE", "Max file size is 50 MB."))
                }
                val ext = StoryMediaInspector.extensionForDeclaredMime(req.mimeType)
                    ?: return@post call.respond(HttpStatusCode.UnsupportedMediaType, ApiErrorResponse("UNSUPPORTED_TYPE", "Unsupported media format."))
                val kind = req.mediaKind.uppercase()
                if (kind != "PHOTO" && kind != "VIDEO") {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_KIND", "Must be PHOTO or VIDEO."))
                }
                val key = storage.generateOriginalKey(userId.toString(), ext)
                val target = storage.issuePresignedUpload(key, req.mimeType)
                call.respond(
                    HttpStatusCode.OK,
                    PresignStoryUploadResponse(
                        storageKey = target.storageKey,
                        uploadUrl = target.uploadUrl,
                        method = target.method,
                        mode = target.mode,
                        expiresAtEpochSec = target.expiresAtEpochSec
                    )
                )
            }

            // Local fallback direct PUT endpoint (authenticated by short-lived HMAC signature).
            // Validates magic bytes + size limit, stores original cleanly without transcoding inside HTTP request.
            put("/media/upload") {
                val key = call.request.queryParameters["key"].orEmpty()
                val exp = call.request.queryParameters["exp"]?.toLongOrNull() ?: 0L
                val sig = call.request.queryParameters["sig"].orEmpty()
                if (!storage.verifyMediaToken(key, exp, sig, purpose = "PUT")) {
                    return@put call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("INVALID_SIGNATURE", "Upload link expired."))
                }
                val channel = call.receiveChannel()
                val bytes = channel.readRemaining(StoryMediaInspector.MAX_UPLOAD_BYTES + 1L).readByteArray()
                if (bytes.isEmpty() || bytes.size.toLong() > StoryMediaInspector.MAX_UPLOAD_BYTES) {
                    return@put call.respond(HttpStatusCode.PayloadTooLarge, ApiErrorResponse("FILE_TOO_LARGE", "Max file size is 50 MB."))
                }
                val detected = StoryMediaInspector.detectMimeByMagicBytes(bytes)
                    ?: return@put call.respond(HttpStatusCode.UnsupportedMediaType, ApiErrorResponse("UNSUPPORTED_TYPE", "Invalid file signature."))
                if (!detected.startsWith("image/") && !detected.startsWith("video/")) {
                    return@put call.respond(HttpStatusCode.UnsupportedMediaType, ApiErrorResponse("UNSUPPORTED_TYPE", "Unsupported media content."))
                }
                storage.writeLocalObject(key, bytes)
                call.respond(HttpStatusCode.OK, StoryUploadAckResponse(ok = true, bytes = bytes.size.toLong()))
            }

            get("/media/signed") {
                val key = call.request.queryParameters["key"].orEmpty()
                val exp = call.request.queryParameters["exp"]?.toLongOrNull() ?: 0L
                val sig = call.request.queryParameters["sig"].orEmpty()
                if (!storage.verifyMediaToken(key, exp, sig, purpose = "GET")) {
                    return@get call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("INVALID_SIGNATURE", "Media link expired."))
                }
                val bytes = storage.readLocalObject(key)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Media unavailable."))
                val contentType = when {
                    key.endsWith(".m3u8") -> ContentType.parse("application/vnd.apple.mpegurl")
                    key.endsWith(".ts") -> ContentType.parse("video/mp2t")
                    key.endsWith(".vtt") -> ContentType.parse("text/vtt")
                    key.endsWith(".mp4") -> ContentType.Video.MP4
                    key.endsWith(".mov") -> ContentType.parse("video/quicktime")
                    key.endsWith(".webm") -> ContentType.parse("video/webm")
                    key.endsWith(".png") -> ContentType.Image.PNG
                    key.endsWith(".webp") -> ContentType.parse("image/webp")
                    else -> ContentType.Image.JPEG
                }
                call.response.header(HttpHeaders.CacheControl, "private, max-age=300")
                if (key.endsWith(".m3u8")) {
                    val parentPrefix = key.substringBeforeLast('/', "")
                    val uriAttrRegex = Regex("""URI="([^"]+)"""")
                    val rewritten = bytes.toString(Charsets.UTF_8)
                        .lineSequence()
                        .joinToString("\n") { line ->
                            val trimmed = line.trim()
                            when {
                                trimmed.isEmpty() -> line
                                trimmed.startsWith("#") -> uriAttrRegex.replace(line) { m ->
                                    val rel = m.groupValues[1]
                                    val segKey = if (parentPrefix.isNotEmpty()) "$parentPrefix/$rel" else rel
                                    val signed = storage.signReadUrl(segKey, ttlSeconds = 900L)?.url ?: rel
                                    """URI="$signed""""
                                }
                                else -> {
                                    val segKey = if (parentPrefix.isNotEmpty()) "$parentPrefix/$trimmed" else trimmed
                                    storage.signReadUrl(segKey, ttlSeconds = 900L)?.url ?: line
                                }
                            }
                        }
                    call.respondBytes(rewritten.toByteArray(Charsets.UTF_8), contentType)
                } else {
                    call.respondBytes(bytes, contentType)
                }
            }

            post {
                val userId = authenticate(call) ?: return@post
                if (!allowLimit(call, "STORIES_CREATE_USER", userId, 60L, 20)) return@post
                val req = runCatching { call.receive<CreateStoryRequest>() }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid story payload."))
                if (req.items.isEmpty() || req.items.size > StoryMediaInspector.MAX_PHOTOS_PER_STORY) {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ITEMS", "Stories allow 1 to 10 slides."))
                }
                if (!req.linkUrl.isNullOrBlank() && !StoryMediaInspector.isAllowedHttpsLink(req.linkUrl)) {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_LINK", "Link must start with https://"))
                }
                if (!req.musicPreviewUrl.isNullOrBlank() && !StoryMediaInspector.isAllowedMusicPreviewUrl(req.musicPreviewUrl)) {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_MUSIC", "Unsupported music preview source."))
                }
                val itemInputs = req.items.mapNotNull { dto ->
                    val kind = dto.mediaKind.uppercase()
                    if (kind !in setOf("PHOTO", "VIDEO", "TEXT")) return@mapNotNull null
                    if (kind != "TEXT" && !storage.isSafeStorageKey(dto.originalStorageKey)) return@mapNotNull null
                    if (kind != "TEXT" && dto.originalStorageKey?.contains("/$userId/") != true) return@mapNotNull null
                    CreateStoryItemInput(
                        mediaKind = kind,
                        mimeType = dto.mimeType,
                        fileSizeBytes = dto.fileSizeBytes.coerceIn(0L, StoryMediaInspector.MAX_UPLOAD_BYTES),
                        naturalWidth = dto.naturalWidth.coerceIn(0, 8192),
                        naturalHeight = dto.naturalHeight.coerceIn(0, 8192),
                        durationMs = dto.durationMs.coerceIn(0L, 3_600_000L),
                        trimStartMs = dto.trimStartMs.coerceAtLeast(0L),
                        trimEndMs = dto.trimEndMs.coerceAtLeast(0L),
                        originalStorageKey = dto.originalStorageKey,
                        textBody = dto.textBody,
                        textBgId = dto.textBgId,
                        textColorHex = dto.textColorHex,
                        textFontId = dto.textFontId,
                        overlaysJson = dto.overlaysJson
                    )
                }
                if (itemInputs.size != req.items.size) {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ITEM_MEDIA", "One or more slides failed validation."))
                }
                val customIds = req.customAudienceIds.mapNotNull { runCatching { UUID.fromString(it) }.getOrNull() }
                val created = storyDb.createStory(
                    ownerId = userId,
                    visibility = req.visibility,
                    expiresHours = req.expiresHours,
                    aiLabeledByOwner = req.aiLabeledByOwner,
                    locationLabel = req.locationLabel,
                    linkUrl = req.linkUrl,
                    linkLabel = req.linkLabel,
                    musicTrackId = req.musicTrackId,
                    musicTitle = req.musicTitle,
                    musicArtist = req.musicArtist,
                    musicPreviewUrl = req.musicPreviewUrl,
                    musicArtworkUrl = req.musicArtworkUrl,
                    customAudienceIds = customIds,
                    items = itemInputs
                )
                logger.info("request_id={} event=story_created story_id={} owner={} items={}", call.callId.orEmpty(), created.storyId, userId, created.items.size)
                call.respond(HttpStatusCode.Accepted, toWire(created))
            }

            get("/feed") {
                val userId = authenticate(call) ?: return@get
                if (!allowLimit(call, "STORIES_FEED_USER", userId, 60L, 60)) return@get
                val includeSeen = call.request.queryParameters["includeSeen"]?.toBooleanStrictOrNull() ?: true
                val feed = storyDb.getRankedFeed(userId, includeSeen = includeSeen)
                val fingerprint = feed.joinToString("|") { g ->
                    val itemsSig = g.items.joinToString(",") { i -> "${i.id}:${i.processingState}:${i.isViewedByViewer}:${i.thumbnailKey != null}:${i.hlsPlaylistKey != null}:${i.viewsCount}:${i.likesCount}" }
                    "${g.storyId}:${g.moderationStatus}:${g.appealStatus}:$itemsSig"
                }
                val etag = "\"${java.security.MessageDigest.getInstance("SHA-256").digest(fingerprint.toByteArray()).take(12).joinToString("") { "%02x".format(it) }}\""
                call.response.header(HttpHeaders.ETag, etag)
                call.response.header(HttpHeaders.CacheControl, "private, max-age=15, stale-while-revalidate=60")
                if (call.request.header(HttpHeaders.IfNoneMatch) == etag) {
                    return@get call.respond(HttpStatusCode.NotModified)
                }
                call.respond(HttpStatusCode.OK, StoryFeedResponse(feed.map(::toWire)))
            }

            get("/friends") {
                val userId = authenticate(call) ?: return@get
                if (!allowLimit(call, "STORIES_FEED_USER", userId, 60L, 40)) return@get
                val members = storyDb.listMutualFriends(userId).map { m ->
                    StoryAudienceMemberDto(
                        userId = m.userId.toString(),
                        displayName = m.displayName,
                        username = m.username,
                        avatarUrl = m.avatarKey?.let { avatarUrlSigner.signAvatarUrl(publicBaseUrl, it)?.url },
                        isMutualFriend = true,
                        timestampEpochMs = m.timestampEpochMs
                    )
                }
                call.respond(HttpStatusCode.OK, StoryAudienceListResponse(members))
            }

            get("/music/search") {
                val userId = authenticate(call) ?: return@get
                if (!allowLimit(call, "STORIES_MUSIC_USER", userId, 60L, 40)) return@get
                val q = call.request.queryParameters["q"]?.trim().orEmpty().ifBlank { "afrobeats" }.take(80)
                val cacheKey = q.lowercase()
                val cached = musicCache[cacheKey]
                val now = System.currentTimeMillis()
                if (cached != null && now - cached.first < 15 * 60 * 1000L) {
                    return@get call.respond(HttpStatusCode.OK, StoryMusicSearchResponse(cached.second))
                }
                val tracks = runCatching {
                    val res = httpClient.get("https://itunes.apple.com/search") {
                        parameter("term", q)
                        parameter("media", "music")
                        parameter("entity", "song")
                        parameter("limit", "20")
                    }.bodyAsText()
                    val root = json.parseToJsonElement(res).jsonObject
                    val arr = root["results"]?.jsonArray.orEmpty()
                    arr.mapNotNull { elem ->
                        val o = elem.jsonObject
                        val preview = o["previewUrl"]?.jsonPrimitive?.content.orEmpty()
                        if (!StoryMediaInspector.isAllowedMusicPreviewUrl(preview)) return@mapNotNull null
                        StoryMusicTrackDto(
                            trackId = o["trackId"]?.jsonPrimitive?.content.orEmpty(),
                            title = o["trackName"]?.jsonPrimitive?.content.orEmpty().take(100),
                            artist = o["artistName"]?.jsonPrimitive?.content.orEmpty().take(100),
                            previewUrl = preview,
                            artworkUrl = o["artworkUrl100"]?.jsonPrimitive?.content,
                            durationMs = o["trackTimeMillis"]?.jsonPrimitive?.longOrNull ?: 30_000L
                        )
                    }
                }.getOrDefault(emptyList())
                if (tracks.isNotEmpty()) musicCache[cacheKey] = now to tracks
                call.respond(HttpStatusCode.OK, StoryMusicSearchResponse(tracks))
            }

            get("/{storyId}") {
                val userId = authenticate(call) ?: return@get
                if (!allowLimit(call, "STORIES_FEED_USER", userId, 60L, 60)) return@get
                val storyId = runCatching { UUID.fromString(call.parameters["storyId"]) }.getOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid story id."))
                val story = storyDb.getStoryForViewer(userId, storyId)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Story unavailable."))
                call.respond(HttpStatusCode.OK, toWire(story))
            }

            patch("/{storyId}/privacy") {
                val userId = authenticate(call) ?: return@patch
                if (!allowLimit(call, "STORIES_CREATE_USER", userId, 60L, 30)) return@patch
                val storyId = runCatching { UUID.fromString(call.parameters["storyId"]) }.getOrNull()
                    ?: return@patch call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid story id."))
                val req = runCatching { call.receive<UpdateStoryPrivacyRequest>() }.getOrNull()
                    ?: return@patch call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid body."))
                val ids = req.customAudienceIds.mapNotNull { runCatching { UUID.fromString(it) }.getOrNull() }
                val ok = storyDb.updateStoryPrivacy(userId, storyId, req.visibility, ids)
                if (!ok) return@patch call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Story not found."))
                call.respond(HttpStatusCode.OK, StoryOkResponse(ok = true))
            }

            delete("/{storyId}") {
                val userId = authenticate(call) ?: return@delete
                if (!allowLimit(call, "STORIES_CREATE_USER", userId, 60L, 30)) return@delete
                val storyId = runCatching { UUID.fromString(call.parameters["storyId"]) }.getOrNull()
                    ?: return@delete call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid story id."))
                val ok = storyDb.softDeleteStory(userId, storyId)
                if (!ok) return@delete call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Story not found."))
                call.respond(HttpStatusCode.OK, StoryOkResponse(ok = true))
            }

            post("/{storyId}/appeal") {
                val userId = authenticate(call) ?: return@post
                if (!allowLimit(call, "STORIES_ENGAGE_USER", userId, 60L, 10)) return@post
                val storyId = runCatching { UUID.fromString(call.parameters["storyId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid story id."))
                val req = runCatching { call.receive<StoryAppealRequest>() }.getOrDefault(StoryAppealRequest())
                val status = storyDb.submitModerationAppeal(userId, storyId, req.note)
                    ?: return@post call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Story not found."))
                if (status == "NOT_FLAGGED") {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("NOT_APPEALABLE", "Story is not flagged."))
                }
                call.respond(HttpStatusCode.OK, StoryAppealResponse(status = status))
            }

            post("/items/{itemId}/view") {
                val userId = authenticate(call) ?: return@post
                if (!allowLimit(call, "STORIES_ENGAGE_USER", userId, 60L, 120)) return@post
                val itemId = runCatching { UUID.fromString(call.parameters["itemId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid item id."))
                val ok = storyDb.recordView(userId, itemId)
                if (!ok) return@post call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("FORBIDDEN", "Story unavailable."))
                call.respond(HttpStatusCode.OK, StoryOkResponse(ok = true))
            }

            get("/items/{itemId}/viewers") {
                val userId = authenticate(call) ?: return@get
                if (!allowLimit(call, "STORIES_ENGAGE_USER", userId, 60L, 40)) return@get
                val itemId = runCatching { UUID.fromString(call.parameters["itemId"]) }.getOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid item id."))
                val list = storyDb.listViewers(userId, itemId)
                    ?: return@get call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("FORBIDDEN", "Owner access only."))
                call.respond(
                    HttpStatusCode.OK,
                    StoryAudienceListResponse(
                        list.map { m ->
                            StoryAudienceMemberDto(
                                userId = m.userId.toString(),
                                displayName = m.displayName,
                                username = m.username,
                                avatarUrl = m.avatarKey?.let { avatarUrlSigner.signAvatarUrl(publicBaseUrl, it)?.url },
                                isMutualFriend = m.isMutualFriend,
                                timestampEpochMs = m.timestampEpochMs
                            )
                        }
                    )
                )
            }

            post("/items/{itemId}/like") {
                val userId = authenticate(call) ?: return@post
                if (!allowLimit(call, "STORIES_ENGAGE_USER", userId, 60L, 60)) return@post
                val itemId = runCatching { UUID.fromString(call.parameters["itemId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid item id."))
                val result = storyDb.toggleLike(userId, itemId)
                    ?: return@post call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("FORBIDDEN", "Story unavailable."))
                call.respond(HttpStatusCode.OK, StoryLikeToggleResponse(result.first, result.second))
            }

            get("/items/{itemId}/likes") {
                val userId = authenticate(call) ?: return@get
                if (!allowLimit(call, "STORIES_ENGAGE_USER", userId, 60L, 40)) return@get
                val itemId = runCatching { UUID.fromString(call.parameters["itemId"]) }.getOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid item id."))
                val list = storyDb.listLikers(userId, itemId)
                    ?: return@get call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("FORBIDDEN", "Owner access only."))
                call.respond(
                    HttpStatusCode.OK,
                    StoryAudienceListResponse(
                        list.map { m ->
                            StoryAudienceMemberDto(
                                userId = m.userId.toString(),
                                displayName = m.displayName,
                                username = m.username,
                                avatarUrl = m.avatarKey?.let { avatarUrlSigner.signAvatarUrl(publicBaseUrl, it)?.url },
                                isMutualFriend = m.isMutualFriend,
                                timestampEpochMs = m.timestampEpochMs
                            )
                        }
                    )
                )
            }

            post("/users/{targetId}/mute") {
                val userId = authenticate(call) ?: return@post
                if (!allowLimit(call, "STORIES_ENGAGE_USER", userId, 60L, 30)) return@post
                val targetId = runCatching { UUID.fromString(call.parameters["targetId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid user id."))
                val req = runCatching { call.receive<StoryMuteRequest>() }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid body."))
                if (!storyDb.setMuted(userId, targetId, req.muted)) {
                    return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Cannot mute yourself."))
                }
                call.respond(HttpStatusCode.OK, StoryMuteResponse(ok = true, muted = req.muted))
            }

            post("/items/{itemId}/report") {
                val userId = authenticate(call) ?: return@post
                if (!allowLimit(call, "STORIES_ENGAGE_USER", userId, 60L, 20)) return@post
                val itemId = runCatching { UUID.fromString(call.parameters["itemId"]) }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid item id."))
                val req = runCatching { call.receive<StoryReportRequest>() }.getOrNull()
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BODY", "Invalid body."))
                val reportId = storyDb.submitReport(userId, itemId, req.reason, req.details)
                    ?: return@post call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REPORT", "Cannot report this story."))
                call.respond(HttpStatusCode.Created, StoryReportResponse(reportId = reportId.toString()))
            }

            get("/jobs/{jobId}") {
                val userId = authenticate(call) ?: return@get
                if (!allowLimit(call, "STORIES_FEED_USER", userId, 60L, 60)) return@get
                val jobId = runCatching { UUID.fromString(call.parameters["jobId"]) }.getOrNull()
                    ?: return@get call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid job id."))
                val job = storyDb.getJobForOwner(userId, jobId)
                    ?: return@get call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Job unavailable."))
                call.respond(
                    HttpStatusCode.OK,
                    StoryJobStatusResponse(
                        jobId = job.id.toString(),
                        storyId = job.storyId.toString(),
                        storyItemId = job.storyItemId.toString(),
                        status = job.status,
                        stage = job.stage,
                        attempts = job.attempts,
                        maxAttempts = job.maxAttempts,
                        lastError = job.lastError,
                        processingDurationMs = job.processingDurationMs
                    )
                )
            }

            get("/worker/metrics") {
                val userId = authenticate(call) ?: return@get
                if (!allowLimit(call, "STORIES_METRICS_USER", userId, 60L, 20)) return@get
                val m = storyDb.getWorkerMetrics()
                call.respond(
                    HttpStatusCode.OK,
                    StoryWorkerMetricsResponse(
                        queuedCount = m.queuedCount,
                        runningCount = m.runningCount,
                        completedCount = m.completedCount,
                        failedCount = m.failedCount,
                        deadLetterCount = m.deadLetterCount,
                        avgDurationMs = m.avgDurationMs,
                        s3Enabled = storage.isS3Enabled
                    )
                )
            }
        }
    }
}
