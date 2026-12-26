package com.telefam.forrum.backend

import com.telefam.forrum.backend.auth.AppleIdTokenVerifier
import com.telefam.forrum.backend.auth.AuthDatabase
import com.telefam.forrum.backend.auth.AuthUserRecord
import com.telefam.forrum.backend.auth.BackgroundAddDecision
import com.telefam.forrum.backend.auth.BackgroundDeleteDecision
import com.telefam.forrum.backend.auth.BlockMutationDecision
import com.telefam.forrum.backend.auth.FollowMutationDecision
import com.telefam.forrum.backend.auth.GoogleIdTokenVerifier
import com.telefam.forrum.backend.auth.NicknameMutationDecision
import com.telefam.forrum.backend.auth.OtpVerifyDecision
import com.telefam.forrum.backend.auth.ProfileBackgroundRecord
import com.telefam.forrum.backend.auth.ProfileRecord
import com.telefam.forrum.backend.auth.ProfileUpdateDecision
import com.telefam.forrum.backend.auth.PublicProfileLookupResult
import com.telefam.forrum.backend.auth.PublicProfileRecord
import com.telefam.forrum.backend.auth.RateLimitDecision
import com.telefam.forrum.backend.auth.RefreshDecision
import com.telefam.forrum.backend.auth.ReportSubmitDecision
import com.telefam.forrum.backend.auth.SocialListType
import com.telefam.forrum.backend.contacts.AvatarUrlSigner
import com.telefam.forrum.backend.contacts.ContactsSort
import com.telefam.forrum.backend.contacts.ContactsTab
import com.telefam.forrum.backend.contacts.ContactsValidator
import com.telefam.forrum.backend.contacts.FollowAction
import com.telefam.forrum.backend.profile.ImageValidationResult
import com.telefam.forrum.backend.profile.ImageValidationService
import com.telefam.forrum.backend.profile.ProfileFieldResult
import com.telefam.forrum.backend.profile.ProfileValidator
import com.telefam.forrum.backend.chat.ChatDatabase
import com.telefam.forrum.backend.chat.ChatWebSocketHub
import com.telefam.forrum.backend.chat.installChatRoutes
import com.telefam.forrum.backend.push.PushDatabase
import com.telefam.forrum.backend.push.PushDispatchService
import com.telefam.forrum.backend.push.installPushRoutes
import com.telefam.forrum.backend.realtime.RealtimeEventHub
import com.telefam.forrum.backend.security.CryptoService
import com.telefam.forrum.backend.security.JwtService
import com.telefam.forrum.backend.security.ServerConfig
import com.telefam.forrum.backend.sms.SmsDeliveryResult
import com.telefam.forrum.backend.sms.SmsGatewayAdapter
import com.telefam.forrum.backend.sms.WebhookSmsGatewayAdapter
import com.telefam.forrum.backend.social.ReportReason
import com.telefam.forrum.backend.social.SocialSafetyValidator
import com.telefam.forrum.backend.social.SocialValidationResult
import com.telefam.forrum.backend.stories.StoryDatabase
import com.telefam.forrum.backend.stories.StoryProcessingWorker
import com.telefam.forrum.backend.stories.StoryStorageService
import com.telefam.forrum.backend.stories.installStoryRoutes
import com.telefam.forrum.backend.posts.PostDatabase
import com.telefam.forrum.backend.posts.PostProcessingWorker
import com.telefam.forrum.backend.posts.PostStorageService
import com.telefam.forrum.backend.posts.installPostRoutes
import com.telefam.forrum.backend.reels.ReelsDatabase
import com.telefam.forrum.backend.reels.ReelsWebSocketHub
import com.telefam.forrum.backend.reels.installReelsRoutes
import com.telefam.forrum.backend.comments.CommentsDatabase
import com.telefam.forrum.backend.comments.installCommentsRoutes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.PartData
import io.ktor.http.content.forEachPart
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.callid.CallId
import io.ktor.server.plugins.callid.callId
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.defaultheaders.DefaultHeaders
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.ApplicationSendPipeline
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.request.receiveMultipart
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.response.respondBytes
import io.ktor.server.response.respondTextWriter
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.utils.io.readRemaining
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.io.readByteArray
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Duration.Companion.seconds
import org.slf4j.LoggerFactory
import java.io.ByteArrayOutputStream
import java.util.UUID

private val logger = LoggerFactory.getLogger("TelefamAuthServer")
private val e164Regex = Regex("^\\+[1-9][0-9]{6,14}$")
private val otpRegex = Regex("^[0-9]{6}$")
private val isoRegex = Regex("^[A-Z]{2}$")

@Serializable
data class OtpSendRequest(val phoneE164: String, val countryIso: String)

@Serializable
data class OtpSendResponse(
    val challengeId: String,
    val expiresInSeconds: Int,
    val resendAfterSeconds: Int,
    val maskedPhone: String
)

@Serializable
data class OtpVerifyRequest(val challengeId: String, val phoneE164: String, val code: String)

@Serializable
data class GoogleAuthRequest(val idToken: String, val nonce: String)

@Serializable
data class AppleAuthRequest(val identityToken: String, val nonceHash: String)

@Serializable
data class RefreshTokenRequest(val refreshToken: String)

@Serializable
data class LogoutRequest(val refreshToken: String)

@Serializable
data class UserSummaryDto(
    val userId: String,
    val maskedIdentifier: String,
    val authProvider: String,
    val verified: Boolean,
    val profileCompleted: Boolean = false
)

@Serializable
data class ProfileBackgroundDto(
    val id: String,
    val url: String,
    val expiresAtEpochSec: Long,
    val sortOrder: Int
)

@Serializable
data class BackgroundListResponse(
    val items: List<ProfileBackgroundDto>
)

@Serializable
data class ReorderBackgroundsRequest(
    val orderedIds: List<String>
)

@Serializable
data class ProfileDto(
    val userId: String,
    val displayName: String,
    val username: String,
    val dateOfBirth: String,
    val gender: String,
    val bio: String,
    val avatarUrl: String? = null,
    val profileCompleted: Boolean = false,
    val isVerified: Boolean = false,
    val followersCount: Long = 0L,
    val followingCount: Long = 0L,
    val backgroundPhotos: List<ProfileBackgroundDto> = emptyList()
)

@Serializable
data class UpdateProfileRequest(
    val displayName: String,
    val username: String,
    val dateOfBirth: String,
    val gender: String,
    val bio: String
)

@Serializable
data class UsernameCheckResponse(
    val username: String,
    val available: Boolean,
    val reason: String? = null
)

@Serializable
data class AvatarUploadResponse(
    val avatarUrl: String,
    val expiresAtEpochSec: Long? = null
)

@Serializable
data class ContactItemDto(
    val userId: String,
    val displayName: String,
    val username: String,
    val avatarUrl: String? = null,
    val avatarExpiresAtEpochSec: Long? = null,
    val relationship: String,
    val isNearby: Boolean = false,
    val nickname: String? = null
)

@Serializable
data class PublicProfileDto(
    val userId: String,
    val displayName: String,
    val username: String,
    val bio: String = "",
    val avatarUrl: String? = null,
    val avatarExpiresAtEpochSec: Long? = null,
    val isVerified: Boolean = false,
    val followersCount: Long = 0L,
    val followingCount: Long = 0L,
    val subscribersCount: Long = 0L,
    val relationship: String = "NONE",
    val nickname: String? = null,
    val isBlockedByViewer: Boolean = false,
    val isBlockedByTarget: Boolean = false,
    val backgroundPhotos: List<ProfileBackgroundDto> = emptyList()
)

@Serializable
data class NicknameUpdateRequest(
    val nickname: String
)

@Serializable
data class NicknameUpdateResponse(
    val targetUserId: String,
    val nickname: String? = null
)

@Serializable
data class BlockMutationResponse(
    val targetUserId: String,
    val blocked: Boolean,
    val followersCount: Long = 0L,
    val followingCount: Long = 0L
)

@Serializable
data class ReportUserRequest(
    val reason: String,
    val impersonatedUsername: String? = null,
    val details: String = ""
)

@Serializable
data class ReportUserResponse(
    val reportId: String,
    val status: String,
    val deduplicated: Boolean = false
)

@Serializable
data class UsernameLookupResponse(
    val username: String,
    val exists: Boolean
)

@Serializable
data class ContactsListResponse(
    val items: List<ContactItemDto>,
    val nextOffset: Int? = null,
    val hasMore: Boolean = false
)

@Serializable
data class DeviceSignalsRequest(
    val countryIso: String? = null,
    val timezoneId: String? = null,
    val languageTag: String? = null
)

@Serializable
data class FollowMutationRequest(
    val action: String
)

@Serializable
data class FollowMutationResponse(
    val targetUserId: String,
    val relationship: String
)

@Serializable
data class AuthSessionResponse(
    val accessToken: String,
    val refreshToken: String,
    val expiresInSeconds: Long,
    val user: UserSummaryDto
)

@Serializable
data class ApiErrorResponse(
    val errorCode: String,
    val message: String,
    val retryAfterSeconds: Int? = null
)

fun main() {
    val config = ServerConfig.fromEnv()
    val crypto = CryptoService(config.hmacPepper, config.dataEncryptionKey)
    val jwtService = JwtService(config.jwtSecret, config.jwtIssuer, config.jwtAudience)
    val database = AuthDatabase(
        databaseUrl = config.databaseUrl,
        databaseUser = config.databaseUser,
        databasePassword = config.databasePassword,
        crypto = crypto
    )
    val smsAdapter: SmsGatewayAdapter = WebhookSmsGatewayAdapter(
        endpointUrl = config.smsGatewayUrl,
        apiKey = config.smsGatewayApiKey,
        senderId = config.smsGatewaySenderId
    )
    val googleVerifier = GoogleIdTokenVerifier(config.googleWebClientId)
    val appleVerifier = AppleIdTokenVerifier(config.appleClientId)
    val imageService = ImageValidationService(config.avatarStorageDir)

    Runtime.getRuntime().addShutdownHook(Thread { database.close() })

    embeddedServer(Netty, port = config.port) {
        configureTelefamAuthServer(
            config = config,
            crypto = crypto,
            jwtService = jwtService,
            database = database,
            smsAdapter = smsAdapter,
            googleVerifier = googleVerifier,
            appleVerifier = appleVerifier,
            imageService = imageService
        )
    }.start(wait = true)
}

fun Application.configureTelefamAuthServer(
    config: ServerConfig,
    crypto: CryptoService,
    jwtService: JwtService,
    database: AuthDatabase,
    smsAdapter: SmsGatewayAdapter,
    googleVerifier: GoogleIdTokenVerifier,
    appleVerifier: AppleIdTokenVerifier,
    imageService: ImageValidationService = ImageValidationService(config.avatarStorageDir),
    avatarUrlSigner: AvatarUrlSigner = AvatarUrlSigner(config.avatarSigningKey, config.avatarUrlTtlSeconds),
    eventHub: RealtimeEventHub = RealtimeEventHub()
) {
    install(CallId) {
        generate { UUID.randomUUID().toString() }
        replyToHeader(HttpHeaders.XRequestId)
    }

    install(DefaultHeaders) {
        header("X-Content-Type-Options", "nosniff")
        header("X-Frame-Options", "DENY")
        header("Strict-Transport-Security", "max-age=63072000; includeSubDomains; preload")
    }

    sendPipeline.intercept(ApplicationSendPipeline.Before) {
        if (context.response.headers[HttpHeaders.CacheControl] == null) {
            context.response.header(HttpHeaders.CacheControl, "no-store")
            context.response.header(HttpHeaders.Pragma, "no-cache")
        }
    }

    install(ContentNegotiation) {
        json(Json { ignoreUnknownKeys = true; encodeDefaults = true })
    }

    install(WebSockets) {
        pingPeriod = 25.seconds
        timeout = 60.seconds
        maxFrameSize = 4L * 1024L * 1024L
        masking = false
    }

    install(StatusPages) {
        exception<kotlinx.serialization.SerializationException> { call, _ ->
            call.respond(
                HttpStatusCode.BadRequest,
                ApiErrorResponse(
                    errorCode = "INVALID_REQUEST",
                    message = "Something went wrong. Please try again."
                )
            )
        }
        exception<io.ktor.server.plugins.BadRequestException> { call, _ ->
            call.respond(
                HttpStatusCode.BadRequest,
                ApiErrorResponse(
                    errorCode = "INVALID_REQUEST",
                    message = "Something went wrong. Please try again."
                )
            )
        }
        exception<java.sql.SQLException> { call, cause ->
            logger.error(
                "request_id={} event=db_error sql_state={} error_code={} type={}",
                call.callId, cause.sqlState, cause.errorCode, cause::class.simpleName, cause
            )
            call.respond(
                HttpStatusCode.InternalServerError,
                ApiErrorResponse(
                    errorCode = "INTERNAL_ERROR",
                    message = "Something went wrong. Please try again."
                )
            )
        }
        exception<Throwable> { call, cause ->
            // Log rich details strictly on the backend; mask everything returned to the client.
            logger.error("request_id={} unhandled_error={}", call.callId, cause::class.simpleName, cause)
            call.respond(
                HttpStatusCode.InternalServerError,
                ApiErrorResponse(
                    errorCode = "INTERNAL_ERROR",
                    message = "Something went wrong. Please try again."
                )
            )
        }
    }

    routing {
        get("/health") {
            call.respond(HttpStatusCode.OK, mapOf("status" to "ok"))
        }
        get("/v1/health") {
            call.respond(HttpStatusCode.OK, mapOf("status" to "ok"))
        }

        route("/v1/auth") {

            post("/otp/send") {
                val requestId = call.callId.orEmpty()
                val deviceHeader = call.request.header("X-Device-Id")?.trim().orEmpty()
                if (deviceHeader.length < 16 || deviceHeader.length > 128) {
                    call.respond(
                        HttpStatusCode.BadRequest,
                        ApiErrorResponse("INVALID_REQUEST", "Something went wrong. Please try again.")
                    )
                    return@post
                }

                val body = call.receive<OtpSendRequest>()
                val phone = body.phoneE164.trim()
                val countryIso = body.countryIso.trim().uppercase()
                if (!e164Regex.matches(phone) || !isoRegex.matches(countryIso)) {
                    call.respond(
                        HttpStatusCode.BadRequest,
                        ApiErrorResponse("INVALID_PHONE", "Enter a valid phone number.")
                    )
                    return@post
                }

                val clientIp = resolveClientIp(call, config.trustProxyHeaders)
                val deviceHash = crypto.hmacSha256Hex("dev:$deviceHeader")
                val ipHash = crypto.hmacSha256Hex("ip:$clientIp")
                val phoneHash = crypto.hmacSha256Hex("phone:$phone")
                val idempotencyKey = call.request.header("Idempotency-Key")?.trim()?.takeIf { it.length in 16..128 }

                // Return an existing active challenge on idempotent retry without re-sending SMS or burning quota.
                if (idempotencyKey != null) {
                    val existingChallengeId = database.findOtpChallengeByIdempotencyKey(idempotencyKey, phoneHash, deviceHash)
                    if (existingChallengeId != null) {
                        call.respond(
                            HttpStatusCode.OK,
                            OtpSendResponse(
                                challengeId = existingChallengeId.toString(),
                                expiresInSeconds = 300,
                                resendAfterSeconds = 30,
                                maskedPhone = crypto.maskPhone(phone)
                            )
                        )
                        return@post
                    }
                }

                // Atomic server-side rate limit: 2 sends/hour independently per device, IP, and phone.
                when (val limit = database.reserveOtpSendSlot(deviceHash, ipHash, phoneHash, maxPerHour = 2)) {
                    is RateLimitDecision.Blocked -> {
                        logger.warn(
                            "request_id={} event=otp_send_blocked scope={} retry_after={}",
                            requestId, limit.scope, limit.retryAfterSeconds
                        )
                        database.appendAuditLog(
                            eventType = "OTP_SEND",
                            outcome = "RATE_LIMITED_${limit.scope}",
                            requestId = requestId,
                            ipHash = ipHash,
                            deviceHash = deviceHash
                        )
                        call.response.header(HttpHeaders.RetryAfter, limit.retryAfterSeconds.toString())
                        call.respond(
                            HttpStatusCode.TooManyRequests,
                            ApiErrorResponse(
                                errorCode = "RATE_LIMITED",
                                message = "Too many requests. Please try again later.",
                                retryAfterSeconds = limit.retryAfterSeconds
                            )
                        )
                        return@post
                    }
                    RateLimitDecision.Allowed -> Unit
                }

                val otpCode = crypto.generateOtpCode()
                val ttlSeconds = 300
                val challengeId = database.createOtpChallenge(
                    phoneHash = phoneHash,
                    deviceHash = deviceHash,
                    ipHash = ipHash,
                    otpCode = otpCode,
                    ttlSeconds = ttlSeconds,
                    idempotencyKey = idempotencyKey
                )

                when (val smsResult = smsAdapter.sendOtpSms(phone, otpCode, ttlSeconds)) {
                    SmsDeliveryResult.Sent -> {
                        logger.info("request_id={} event=otp_sent challenge_id={}", requestId, challengeId)
                        database.appendAuditLog(
                            eventType = "OTP_SEND",
                            outcome = "SENT",
                            requestId = requestId,
                            ipHash = ipHash,
                            deviceHash = deviceHash
                        )
                        call.respond(
                            HttpStatusCode.OK,
                            OtpSendResponse(
                                challengeId = challengeId.toString(),
                                expiresInSeconds = ttlSeconds,
                                resendAfterSeconds = 30,
                                maskedPhone = crypto.maskPhone(phone)
                            )
                        )
                    }
                    is SmsDeliveryResult.Failed -> {
                        logger.error("request_id={} event=sms_failed reason={}", requestId, smsResult.reasonCode)
                        database.appendAuditLog(
                            eventType = "OTP_SEND",
                            outcome = "SMS_FAILED",
                            requestId = requestId,
                            ipHash = ipHash,
                            deviceHash = deviceHash
                        )
                        call.respond(
                            HttpStatusCode.ServiceUnavailable,
                            ApiErrorResponse("SMS_UNAVAILABLE", "Something went wrong. Please try again.")
                        )
                    }
                }
            }

            post("/otp/verify") {
                val requestId = call.callId.orEmpty()
                val deviceHeader = call.request.header("X-Device-Id")?.trim().orEmpty()
                val body = call.receive<OtpVerifyRequest>()
                val phone = body.phoneE164.trim()
                val code = body.code.trim()
                val challengeId = runCatching { UUID.fromString(body.challengeId.trim()) }.getOrNull()

                if (challengeId == null || !e164Regex.matches(phone) || !otpRegex.matches(code) || deviceHeader.length < 16) {
                    call.respond(
                        HttpStatusCode.BadRequest,
                        ApiErrorResponse("INVALID_OTP", "Enter the 6-digit verification code.")
                    )
                    return@post
                }

                val phoneHash = crypto.hmacSha256Hex("phone:$phone")
                val deviceHash = crypto.hmacSha256Hex("dev:$deviceHeader")
                val ipHash = crypto.hmacSha256Hex("ip:${resolveClientIp(call, config.trustProxyHeaders)}")
                if (!enforceRateLimit(call, database, "AUTH_VERIFY_DEVICE", deviceHash, 600L, 15, requestId, null) ||
                    !enforceRateLimit(call, database, "AUTH_VERIFY_IP", ipHash, 600L, 30, requestId, null)
                ) {
                    return@post
                }

                when (val decision = database.verifyOtpAndUpsertUser(challengeId, phone, phoneHash, code)) {
                    is OtpVerifyDecision.Verified -> {
                        val user = decision.user
                        val accessToken = jwtService.issueAccessToken(user.userId, user.authProvider, deviceHash)
                        val refreshToken = database.issueRefreshToken(user.userId, deviceHash)
                        logger.info("request_id={} event=otp_verified user_id={}", requestId, user.userId)
                        database.appendAuditLog(
                            eventType = "OTP_VERIFY",
                            outcome = "SUCCESS",
                            requestId = requestId,
                            actorUserId = user.userId,
                            ipHash = ipHash,
                            deviceHash = deviceHash
                        )
                        call.respond(
                            HttpStatusCode.OK,
                            toSessionResponse(accessToken, refreshToken, jwtService.accessTokenTtlSeconds, user)
                        )
                    }
                    OtpVerifyDecision.AttemptsExceeded -> {
                        database.appendAuditLog("OTP_VERIFY", "ATTEMPTS_EXCEEDED", requestId, null, ipHash, deviceHash)
                        call.respond(
                            HttpStatusCode.BadRequest,
                            ApiErrorResponse("OTP_ATTEMPTS_EXCEEDED", "Enter the 6-digit verification code.")
                        )
                    }
                    OtpVerifyDecision.InvalidOrExpired -> {
                        database.appendAuditLog("OTP_VERIFY", "FAILED", requestId, null, ipHash, deviceHash)
                        call.respond(
                            HttpStatusCode.BadRequest,
                            ApiErrorResponse("INVALID_OTP", "Enter the 6-digit verification code.")
                        )
                    }
                }
            }

            post("/google") {
                val requestId = call.callId.orEmpty()
                val deviceHeader = call.request.header("X-Device-Id")?.trim().orEmpty()
                val body = call.receive<GoogleAuthRequest>()
                if (body.idToken.isBlank() || body.nonce.isBlank() || deviceHeader.length < 16) {
                    call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Something went wrong. Please try again."))
                    return@post
                }

                val deviceHash = crypto.hmacSha256Hex("dev:$deviceHeader")
                val ipHash = crypto.hmacSha256Hex("ip:${resolveClientIp(call, config.trustProxyHeaders)}")
                if (!enforceRateLimit(call, database, "AUTH_FEDERATED_DEVICE", deviceHash, 600L, 15, requestId, null) ||
                    !enforceRateLimit(call, database, "AUTH_FEDERATED_IP", ipHash, 600L, 30, requestId, null)
                ) {
                    return@post
                }

                val verified = googleVerifier.verify(body.idToken, body.nonce)
                if (verified == null) {
                    logger.warn("request_id={} event=google_verify_failed", requestId)
                    call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Session expired. Please sign in again."))
                    return@post
                }

                val user = database.upsertFederatedUser("google", verified.subject, verified.email)
                val accessToken = jwtService.issueAccessToken(user.userId, user.authProvider, deviceHash)
                val refreshToken = database.issueRefreshToken(user.userId, deviceHash)

                database.appendAuditLog("GOOGLE_AUTH", "SUCCESS", requestId, user.userId, ipHash, deviceHash)
                call.respond(
                    HttpStatusCode.OK,
                    toSessionResponse(accessToken, refreshToken, jwtService.accessTokenTtlSeconds, user)
                )
            }

            post("/apple") {
                val requestId = call.callId.orEmpty()
                val deviceHeader = call.request.header("X-Device-Id")?.trim().orEmpty()
                val body = call.receive<AppleAuthRequest>()
                if (body.identityToken.isBlank() || body.nonceHash.isBlank() || deviceHeader.length < 16) {
                    call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Something went wrong. Please try again."))
                    return@post
                }

                val deviceHash = crypto.hmacSha256Hex("dev:$deviceHeader")
                val ipHash = crypto.hmacSha256Hex("ip:${resolveClientIp(call, config.trustProxyHeaders)}")
                if (!enforceRateLimit(call, database, "AUTH_FEDERATED_DEVICE", deviceHash, 600L, 15, requestId, null) ||
                    !enforceRateLimit(call, database, "AUTH_FEDERATED_IP", ipHash, 600L, 30, requestId, null)
                ) {
                    return@post
                }

                val verified = appleVerifier.verify(body.identityToken, body.nonceHash)
                if (verified == null) {
                    logger.warn("request_id={} event=apple_verify_failed", requestId)
                    call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Session expired. Please sign in again."))
                    return@post
                }

                val user = database.upsertFederatedUser("apple", verified.subject, verified.email)
                val accessToken = jwtService.issueAccessToken(user.userId, user.authProvider, deviceHash)
                val refreshToken = database.issueRefreshToken(user.userId, deviceHash)

                database.appendAuditLog("APPLE_AUTH", "SUCCESS", requestId, user.userId, ipHash, deviceHash)
                call.respond(
                    HttpStatusCode.OK,
                    toSessionResponse(accessToken, refreshToken, jwtService.accessTokenTtlSeconds, user)
                )
            }

            post("/token/refresh") {
                val requestId = call.callId.orEmpty()
                val deviceHeader = call.request.header("X-Device-Id")?.trim().orEmpty()
                val body = call.receive<RefreshTokenRequest>()
                if (body.refreshToken.length < 32 || deviceHeader.length < 16) {
                    call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Session expired. Please sign in again."))
                    return@post
                }

                val deviceHash = crypto.hmacSha256Hex("dev:$deviceHeader")
                val ipHash = crypto.hmacSha256Hex("ip:${resolveClientIp(call, config.trustProxyHeaders)}")
                if (!enforceRateLimit(call, database, "AUTH_REFRESH_DEVICE", deviceHash, 60L, 30, requestId, null) ||
                    !enforceRateLimit(call, database, "AUTH_REFRESH_IP", ipHash, 60L, 60, requestId, null)
                ) {
                    return@post
                }

                when (val decision = database.rotateRefreshToken(body.refreshToken, deviceHash)) {
                    is RefreshDecision.Rotated -> {
                        val user = decision.user
                        val accessToken = jwtService.issueAccessToken(user.userId, user.authProvider, deviceHash)
                        call.respond(
                            HttpStatusCode.OK,
                            toSessionResponse(accessToken, decision.newRefreshTokenRaw, jwtService.accessTokenTtlSeconds, user)
                        )
                    }
                    RefreshDecision.ReuseDetected -> {
                        logger.error("request_id={} event=refresh_token_reuse_detected", requestId)
                        database.appendAuditLog("TOKEN_REFRESH", "REUSE_REVOKED", requestId, null, ipHash, deviceHash)
                        call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("SESSION_REVOKED", "Session expired. Please sign in again."))
                    }
                    RefreshDecision.InvalidOrRevoked -> {
                        call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Session expired. Please sign in again."))
                    }
                }
            }

            post("/logout") {
                val requestId = call.callId.orEmpty()
                val ipHash = crypto.hmacSha256Hex("ip:${resolveClientIp(call, config.trustProxyHeaders)}")
                if (!enforceRateLimit(call, database, "AUTH_LOGOUT_IP", ipHash, 60L, 30, requestId, null)) {
                    return@post
                }
                val body = call.receive<LogoutRequest>()
                if (body.refreshToken.isNotBlank()) {
                    database.revokeRefreshTokenFamily(body.refreshToken)
                }
                call.respond(HttpStatusCode.NoContent)
            }

            get("/me") {
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@get
                val profile = database.getProfileWithRls(userId) ?: run {
                    call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Session expired. Please sign in again."))
                    return@get
                }
                call.respond(
                    HttpStatusCode.OK,
                    UserSummaryDto(
                        userId = profile.userId.toString(),
                        maskedIdentifier = profile.maskedIdentifier,
                        authProvider = profile.authProvider,
                        verified = profile.verified,
                        profileCompleted = profile.profileCompleted
                    )
                )
            }
        }

        route("/v1/profile") {
            get {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@get
                val userHash = crypto.hmacSha256Hex("user:$userId")
                if (!enforceRateLimit(call, database, "PROFILE_REFRESH_USER", userHash, 60L, 60, requestId, userId)) {
                    return@get
                }
                val profile = database.getFullProfileWithRls(userId) ?: run {
                    call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Profile not found."))
                    return@get
                }
                call.respond(HttpStatusCode.OK, toProfileDto(profile, config.publicBaseUrl, avatarUrlSigner))
            }

            get("/username/check") {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@get
                val userHash = crypto.hmacSha256Hex("user:$userId")
                if (!enforceRateLimit(call, database, "PROFILE_USERNAME_CHECK_USER", userHash, 60L, 30, requestId, userId)) {
                    return@get
                }
                val rawUsername = call.request.queryParameters["username"].orEmpty()
                when (val result = ProfileValidator.validateUsername(rawUsername)) {
                    is ProfileFieldResult.Invalid -> {
                        call.respond(
                            HttpStatusCode.OK,
                            UsernameCheckResponse(
                                username = ProfileValidator.sanitizeUsername(rawUsername),
                                available = false,
                                reason = result.message
                            )
                        )
                    }
                    is ProfileFieldResult.Valid -> {
                        val available = database.isUsernameAvailable(result.value, userId)
                        call.respond(
                            HttpStatusCode.OK,
                            UsernameCheckResponse(
                                username = result.value,
                                available = available,
                                reason = if (available) null else "Username is already taken."
                            )
                        )
                    }
                }
            }

            put {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@put
                val userHash = crypto.hmacSha256Hex("user:$userId")
                if (!enforceRateLimit(call, database, "PROFILE_UPDATE_USER", userHash, 60L, 20, requestId, userId)) {
                    return@put
                }
                val body = call.receive<UpdateProfileRequest>()

                val validated = when (
                    val res = ProfileValidator.validateAll(
                        displayName = body.displayName,
                        username = body.username,
                        dateOfBirth = body.dateOfBirth,
                        gender = body.gender,
                        bio = body.bio
                    )
                ) {
                    is ProfileFieldResult.Valid -> res.value
                    is ProfileFieldResult.Invalid -> {
                        call.respond(
                            HttpStatusCode.BadRequest,
                            ApiErrorResponse(res.errorCode, res.message)
                        )
                        return@put
                    }
                }

                when (
                    val decision = database.updateProfileWithRls(
                        userId = userId,
                        displayName = validated.displayName,
                        username = validated.username,
                        dateOfBirth = validated.dateOfBirth,
                        gender = validated.gender,
                        bio = validated.bio
                    )
                ) {
                    is ProfileUpdateDecision.Updated -> {
                        database.appendAuditLog("PROFILE_UPDATE", "SUCCESS", requestId, userId)
                        eventHub.publishBroadcast(
                            event = "profile_updated",
                            dataJson = buildJsonObject {
                                put("userId", userId.toString())
                                put("displayName", decision.profile.displayName)
                                put("username", decision.profile.username)
                            }.toString()
                        )
                        call.respond(HttpStatusCode.OK, toProfileDto(decision.profile, config.publicBaseUrl, avatarUrlSigner))
                    }
                    ProfileUpdateDecision.UsernameTaken -> {
                        call.respond(
                            HttpStatusCode.Conflict,
                            ApiErrorResponse("USERNAME_TAKEN", "Username is already taken.")
                        )
                    }
                    ProfileUpdateDecision.NotFound -> {
                        call.respond(
                            HttpStatusCode.NotFound,
                            ApiErrorResponse("NOT_FOUND", "Profile not found.")
                        )
                    }
                }
            }

            post("/avatar") {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@post
                val userHash = crypto.hmacSha256Hex("user:$userId")
                val ipHash = crypto.hmacSha256Hex("ip:${resolveClientIp(call, config.trustProxyHeaders)}")
                if (!enforceRateLimit(call, database, "PROFILE_AVATAR_UPLOAD_USER", userHash, 3600L, 20, requestId, userId) ||
                    !enforceRateLimit(call, database, "PROFILE_AVATAR_UPLOAD_IP", ipHash, 3600L, 40, requestId, userId)
                ) {
                    return@post
                }

                val multipart = call.receiveMultipart(formFieldLimit = ImageValidationService.MAX_UPLOAD_BYTES.toLong() + 4096L)
                var uploadedBytes: ByteArray? = null
                var declaredMime: String? = null
                var originalFilename: String? = null
                var oversized = false

                multipart.forEachPart { part ->
                    try {
                        if (part is PartData.FileItem && part.name == "avatar" && uploadedBytes == null && !oversized) {
                            declaredMime = part.contentType?.toString()
                            originalFilename = part.originalFileName
                            val channel = part.provider()
                            val out = ByteArrayOutputStream()
                            val maxAllowed = ImageValidationService.MAX_UPLOAD_BYTES
                            while (!channel.isClosedForRead) {
                                val packet = channel.readRemaining(8192L)
                                val chunk = packet.readByteArray()
                                if (chunk.isEmpty()) break
                                if (out.size() + chunk.size > maxAllowed) {
                                    oversized = true
                                    break
                                }
                                out.write(chunk)
                            }
                            if (!oversized) {
                                uploadedBytes = out.toByteArray()
                            }
                        }
                    } finally {
                        part.dispose()
                    }
                }

                if (oversized) {
                    call.respond(
                        HttpStatusCode.PayloadTooLarge,
                        ApiErrorResponse("IMAGE_TOO_LARGE", "Image must be 2 MB or smaller.")
                    )
                    return@post
                }

                val rawBytes = uploadedBytes ?: run {
                    call.respond(
                        HttpStatusCode.BadRequest,
                        ApiErrorResponse("EMPTY_IMAGE", "Choose a valid photo.")
                    )
                    return@post
                }

                when (val result = imageService.validateAndReencode(rawBytes, declaredMime, originalFilename)) {
                    is ImageValidationResult.Rejected -> {
                        logger.warn("request_id={} event=avatar_rejected reason={}", requestId, result.reasonCode)
                        database.appendAuditLog("AVATAR_UPLOAD", "REJECTED_${result.reasonCode}", requestId, userId)
                        call.respond(
                            HttpStatusCode.BadRequest,
                            ApiErrorResponse(result.reasonCode, result.message)
                        )
                    }
                    is ImageValidationResult.Reencoded -> {
                        val avatarKey = "${UUID.randomUUID()}.jpg"
                        database.saveMediaBlob("avatar", avatarKey, userId, result.jpegBytes)
                        val previousKey = database.updateAvatarKeyWithRls(userId, avatarKey)
                        if (!previousKey.isNullOrBlank() && previousKey != avatarKey) {
                            runCatching { database.deleteMediaBlob("avatar", previousKey, userId) }
                            imageService.deleteConfinedAvatar(previousKey)
                        }
                        database.appendAuditLog("AVATAR_UPLOAD", "SUCCESS", requestId, userId)
                        val signed = avatarUrlSigner.signAvatarUrl(config.publicBaseUrl, avatarKey)
                            ?: error("Failed to sign uploaded avatar")
                        eventHub.publishBroadcast(
                            event = "profile_updated",
                            dataJson = buildJsonObject {
                                put("userId", userId.toString())
                                put("avatarChanged", true)
                            }.toString()
                        )
                        call.respond(
                            HttpStatusCode.OK,
                            AvatarUploadResponse(
                                avatarUrl = signed.url,
                                expiresAtEpochSec = signed.expiresAtEpochSec
                            )
                        )
                    }
                }
            }

            get("/avatar/{avatarKey}") {
                val requestId = call.callId.orEmpty()
                val avatarKey = call.parameters["avatarKey"]?.trim().orEmpty()
                val expParam = call.request.queryParameters["exp"]
                val sigParam = call.request.queryParameters["sig"]

                if (!avatarUrlSigner.verifySignature(avatarKey, expParam, sigParam)) {
                    logger.warn("request_id={} event=avatar_sig_rejected key={}", requestId, avatarKey.take(12))
                    call.respond(
                        HttpStatusCode.Forbidden,
                        ApiErrorResponse("FORBIDDEN", "Access denied.")
                    )
                    return@get
                }
                val bytes = database.readMediaBlob("avatar", avatarKey)
                    ?: imageService.readConfinedAvatar(avatarKey)
                    ?: run {
                        logger.warn("request_id={} event=avatar_not_found key={}", requestId, avatarKey.take(12))
                        call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Not found."))
                        return@get
                    }
                call.response.header("X-Content-Type-Options", "nosniff")
                call.response.header("Content-Security-Policy", "default-src 'none'")
                call.response.header(HttpHeaders.CacheControl, "private, max-age=300")
                call.respondBytes(bytes = bytes, contentType = ContentType.Image.JPEG)
            }

            route("/backgrounds") {
                post {
                    val requestId = call.callId.orEmpty()
                    val userId = authenticateUserId(call, jwtService, crypto) ?: return@post
                    val userHash = crypto.hmacSha256Hex("user:$userId")
                    val ipHash = crypto.hmacSha256Hex("ip:${resolveClientIp(call, config.trustProxyHeaders)}")
                    if (!enforceRateLimit(call, database, "PROFILE_BG_UPLOAD_USER", userHash, 3600L, 20, requestId, userId)) {
                        return@post
                    }
                    if (!enforceRateLimit(call, database, "PROFILE_BG_UPLOAD_IP", ipHash, 3600L, 40, requestId, userId)) {
                        return@post
                    }

                    val multipart = call.receiveMultipart(
                        formFieldLimit = ImageValidationService.MAX_BG_UPLOAD_BYTES.toLong() + 4096L
                    )
                    var uploadedBytes: ByteArray? = null
                    var declaredMime: String? = null
                    var originalFilename: String? = null
                    var oversized = false

                    multipart.forEachPart { part ->
                        try {
                            if (part is PartData.FileItem && part.name == "background" && uploadedBytes == null && !oversized) {
                                declaredMime = part.contentType?.toString()
                                originalFilename = part.originalFileName
                                val channel = part.provider()
                                val out = ByteArrayOutputStream()
                                val maxAllowed = ImageValidationService.MAX_BG_UPLOAD_BYTES
                                while (!channel.isClosedForRead) {
                                    val packet = channel.readRemaining(8192L)
                                    val chunk = packet.readByteArray()
                                    if (chunk.isEmpty()) break
                                    if (out.size() + chunk.size > maxAllowed) {
                                        oversized = true
                                        break
                                    }
                                    out.write(chunk)
                                }
                                if (!oversized) {
                                    uploadedBytes = out.toByteArray()
                                }
                            }
                        } finally {
                            part.dispose()
                        }
                    }

                    if (oversized) {
                        call.respond(
                            HttpStatusCode.PayloadTooLarge,
                            ApiErrorResponse("IMAGE_TOO_LARGE", "Image must be 4 MB or smaller.")
                        )
                        return@post
                    }

                    val rawBytes = uploadedBytes ?: run {
                        call.respond(
                            HttpStatusCode.BadRequest,
                            ApiErrorResponse("EMPTY_IMAGE", "Choose a valid photo.")
                        )
                        return@post
                    }

                    when (val result = imageService.validateAndReencodeBackground(rawBytes, declaredMime, originalFilename)) {
                        is ImageValidationResult.Rejected -> {
                            logger.warn("request_id={} event=bg_rejected reason={}", requestId, result.reasonCode)
                            database.appendAuditLog("BACKGROUND_UPLOAD", "REJECTED_${result.reasonCode}", requestId, userId)
                            call.respond(
                                HttpStatusCode.BadRequest,
                                ApiErrorResponse(result.reasonCode, result.message)
                            )
                        }
                        is ImageValidationResult.Reencoded -> {
                            val imageKey = "${UUID.randomUUID()}.jpg"
                            database.saveMediaBlob("background", imageKey, userId, result.jpegBytes)
                            when (val dbDecision = database.addBackgroundPhotoWithRls(userId, imageKey, result.width, result.height)) {
                                is BackgroundAddDecision.Added -> {
                                    database.appendAuditLog("BACKGROUND_UPLOAD", "SUCCESS", requestId, userId)
                                    eventHub.publishBroadcast(
                                        event = "backgrounds_updated",
                                        dataJson = buildJsonObject {
                                            put("userId", userId.toString())
                                            put("count", dbDecision.allPhotos.size)
                                        }.toString()
                                    )
                                    call.respond(
                                        HttpStatusCode.Created,
                                        BackgroundListResponse(
                                            items = dbDecision.allPhotos.mapNotNull {
                                                toBackgroundDto(it, config.publicBaseUrl, avatarUrlSigner)
                                            }
                                        )
                                    )
                                }
                                BackgroundAddDecision.LimitReached -> {
                                    runCatching { database.deleteMediaBlob("background", imageKey, userId) }
                                    call.respond(
                                        HttpStatusCode.Conflict,
                                        ApiErrorResponse("MAX_BACKGROUNDS_REACHED", "Maximum 5 background photos.")
                                    )
                                }
                                BackgroundAddDecision.NotFound -> {
                                    runCatching { database.deleteMediaBlob("background", imageKey, userId) }
                                    call.respond(
                                        HttpStatusCode.NotFound,
                                        ApiErrorResponse("NOT_FOUND", "Profile not found.")
                                    )
                                }
                            }
                        }
                    }
                }

                put("/reorder") {
                    val requestId = call.callId.orEmpty()
                    val userId = authenticateUserId(call, jwtService, crypto) ?: return@put
                    val userHash = crypto.hmacSha256Hex("user:$userId")
                    if (!enforceRateLimit(call, database, "PROFILE_BG_MUTATE_USER", userHash, 60L, 30, requestId, userId)) {
                        return@put
                    }

                    val body = call.receive<ReorderBackgroundsRequest>()
                    if (body.orderedIds.size > ImageValidationService.MAX_BACKGROUNDS_PER_USER) {
                        call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Invalid photo list."))
                        return@put
                    }
                    val parsedIds = body.orderedIds.mapNotNull { runCatching { UUID.fromString(it.trim()) }.getOrNull() }
                    if (parsedIds.size != body.orderedIds.size) {
                        call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Invalid photo list."))
                        return@put
                    }

                    val updated = database.reorderBackgroundPhotosWithRls(userId, parsedIds) ?: run {
                        call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ORDER", "Could not update photo order."))
                        return@put
                    }
                    database.appendAuditLog("BACKGROUND_REORDER", "SUCCESS", requestId, userId)
                    eventHub.publishBroadcast(
                        event = "backgrounds_updated",
                        dataJson = buildJsonObject {
                            put("userId", userId.toString())
                            put("count", updated.size)
                        }.toString()
                    )
                    call.respond(
                        HttpStatusCode.OK,
                        BackgroundListResponse(
                            items = updated.mapNotNull {
                                toBackgroundDto(it, config.publicBaseUrl, avatarUrlSigner)
                            }
                        )
                    )
                }

                delete("/{photoId}") {
                    val requestId = call.callId.orEmpty()
                    val userId = authenticateUserId(call, jwtService, crypto) ?: return@delete
                    val userHash = crypto.hmacSha256Hex("user:$userId")
                    if (!enforceRateLimit(call, database, "PROFILE_BG_MUTATE_USER", userHash, 60L, 30, requestId, userId)) {
                        return@delete
                    }

                    val photoId = call.parameters["photoId"]?.trim()
                        ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                        ?: run {
                            call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_ID", "Invalid photo."))
                            return@delete
                        }

                    when (val decision = database.deleteBackgroundPhotoWithRls(userId, photoId)) {
                        is BackgroundDeleteDecision.Deleted -> {
                            runCatching { database.deleteMediaBlob("background", decision.deletedImageKey, userId) }
                            imageService.deleteConfinedBackground(decision.deletedImageKey)
                            database.appendAuditLog("BACKGROUND_DELETE", "SUCCESS", requestId, userId)
                            eventHub.publishBroadcast(
                                event = "backgrounds_updated",
                                dataJson = buildJsonObject {
                                    put("userId", userId.toString())
                                    put("count", decision.remainingPhotos.size)
                                }.toString()
                            )
                            call.respond(
                                HttpStatusCode.OK,
                                BackgroundListResponse(
                                    items = decision.remainingPhotos.mapNotNull {
                                        toBackgroundDto(it, config.publicBaseUrl, avatarUrlSigner)
                                    }
                                )
                            )
                        }
                        BackgroundDeleteDecision.NotFound -> {
                            call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Photo not found."))
                        }
                    }
                }

                get("/{imageKey}") {
                    val requestId = call.callId.orEmpty()
                    val imageKey = call.parameters["imageKey"]?.trim().orEmpty()
                    val expParam = call.request.queryParameters["exp"]
                    val sigParam = call.request.queryParameters["sig"]

                    if (!avatarUrlSigner.verifyBackgroundSignature(imageKey, expParam, sigParam)) {
                        logger.warn("request_id={} event=bg_sig_rejected key={}", requestId, imageKey.take(12))
                        call.respond(
                            HttpStatusCode.Forbidden,
                            ApiErrorResponse("FORBIDDEN", "Access denied.")
                        )
                        return@get
                    }
                    val bytes = database.readMediaBlob("background", imageKey)
                        ?: imageService.readConfinedBackground(imageKey)
                        ?: run {
                            logger.warn("request_id={} event=bg_not_found key={}", requestId, imageKey.take(12))
                            call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Not found."))
                            return@get
                        }
                    call.response.header("X-Content-Type-Options", "nosniff")
                    call.response.header("Content-Security-Policy", "default-src 'none'")
                    call.response.header(HttpHeaders.CacheControl, "private, max-age=300")
                    call.respondBytes(bytes = bytes, contentType = ContentType.Image.JPEG)
                }
            }
        }

        route("/v1/contacts") {
            get {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@get
                val clientIp = resolveClientIp(call, config.trustProxyHeaders)
                val userHash = crypto.hmacSha256Hex("usr:$userId")
                val ipHash = crypto.hmacSha256Hex("ip:$clientIp")

                val sanitizedQuery = ContactsValidator.sanitizeSearchQuery(call.request.queryParameters["q"])
                val isSearch = sanitizedQuery.isNotEmpty()
                val userScope = if (isSearch) "CONTACTS_SEARCH_USER" else "CONTACTS_LIST_USER"
                val ipScope = if (isSearch) "CONTACTS_SEARCH_IP" else "CONTACTS_LIST_IP"
                val userMax = if (isSearch) 30 else 60
                val ipMax = if (isSearch) 60 else 120

                if (!enforceRateLimit(call, database, userScope, userHash, 60L, userMax, requestId, userId) ||
                    !enforceRateLimit(call, database, ipScope, ipHash, 60L, ipMax, requestId, userId)
                ) {
                    return@get
                }

                val tab = ContactsTab.fromWire(call.request.queryParameters["tab"])
                val sort = ContactsSort.fromWire(call.request.queryParameters["sort"])
                val limit = ContactsValidator.clampLimit(call.request.queryParameters["limit"]?.toIntOrNull())
                val offset = ContactsValidator.clampOffset(call.request.queryParameters["offset"]?.toIntOrNull())

                val geoHeader = if (config.trustProxyHeaders) {
                    call.request.header("CF-IPCountry") ?: call.request.header("X-Geo-Country")
                } else {
                    null
                }
                val signals = ContactsValidator.sanitizeSignals(
                    countryIso = call.request.header("X-Device-Country"),
                    timezoneId = call.request.header("X-Device-Timezone"),
                    languageTag = call.request.header("X-Device-Language"),
                    geoCountryHeader = geoHeader
                )

                val page = database.listContacts(
                    viewerId = userId,
                    tab = tab,
                    sort = sort,
                    sanitizedQuery = sanitizedQuery,
                    hintSignals = signals,
                    limit = limit,
                    offset = offset
                )

                val items = page.items.map { record ->
                    val signed = record.avatarKey?.let { key ->
                        avatarUrlSigner.signAvatarUrl(config.publicBaseUrl, key)
                    }
                    ContactItemDto(
                        userId = record.userId.toString(),
                        displayName = record.displayName,
                        username = record.username,
                        avatarUrl = signed?.url,
                        avatarExpiresAtEpochSec = signed?.expiresAtEpochSec,
                        relationship = record.relationship.wireValue,
                        isNearby = record.isNearby,
                        nickname = record.nickname
                    )
                }

                call.respond(
                    HttpStatusCode.OK,
                    ContactsListResponse(
                        items = items,
                        nextOffset = page.nextOffset,
                        hasMore = page.hasMore
                    )
                )
            }

            post("/signals") {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@post
                val userHash = crypto.hmacSha256Hex("usr:$userId")

                if (!enforceRateLimit(call, database, "SIGNALS_UPDATE_USER", userHash, 3600L, 12, requestId, userId)) {
                    return@post
                }

                val body = call.receive<DeviceSignalsRequest>()
                val geoHeader = if (config.trustProxyHeaders) {
                    call.request.header("CF-IPCountry") ?: call.request.header("X-Geo-Country")
                } else {
                    null
                }
                val signals = ContactsValidator.sanitizeSignals(
                    countryIso = body.countryIso,
                    timezoneId = body.timezoneId,
                    languageTag = body.languageTag,
                    geoCountryHeader = geoHeader
                )
                database.updateDiscoverySignalsWithRls(userId, signals)
                call.respond(HttpStatusCode.NoContent)
            }

            post("/{targetUserId}/follow") {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@post
                val clientIp = resolveClientIp(call, config.trustProxyHeaders)
                val userHash = crypto.hmacSha256Hex("usr:$userId")
                val ipHash = crypto.hmacSha256Hex("ip:$clientIp")

                if (!enforceRateLimit(call, database, "FOLLOW_MUTATION_USER", userHash, 60L, 30, requestId, userId) ||
                    !enforceRateLimit(call, database, "FOLLOW_MUTATION_IP", ipHash, 60L, 60, requestId, userId)
                ) {
                    return@post
                }

                val targetId = runCatching {
                    UUID.fromString(call.parameters["targetUserId"]?.trim().orEmpty())
                }.getOrNull() ?: run {
                    call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Something went wrong. Please try again."))
                    return@post
                }

                val body = call.receive<FollowMutationRequest>()
                val action = FollowAction.fromWire(body.action) ?: run {
                    call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Something went wrong. Please try again."))
                    return@post
                }

                val rawIdem = call.request.header("Idempotency-Key")?.trim()
                val idempotencyKey = rawIdem?.takeIf { ContactsValidator.isValidIdempotencyKey(it) }

                when (val decision = database.mutateFollowRelation(userId, targetId, action, idempotencyKey)) {
                    is FollowMutationDecision.Applied -> {
                        database.appendAuditLog("FOLLOW_${action.name}", "SUCCESS", requestId, userId)
                        val actorCounts = database.getCountsForUser(userId)
                        val targetCounts = database.getCountsForUser(targetId)
                        eventHub.publishToUsers(
                            userIds = listOf(userId, targetId),
                            event = "follow_changed",
                            dataJson = buildJsonObject {
                                put("actorUserId", userId.toString())
                                put("targetUserId", targetId.toString())
                                put("relationship", decision.relationship.wireValue)
                            }.toString()
                        )
                        eventHub.publishBroadcast(
                            event = "counts_updated",
                            dataJson = buildJsonObject {
                                put("userId", userId.toString())
                                put("followersCount", actorCounts.followersCount)
                                put("followingCount", actorCounts.followingCount)
                                put("subscribersCount", actorCounts.subscribersCount)
                            }.toString()
                        )
                        eventHub.publishBroadcast(
                            event = "counts_updated",
                            dataJson = buildJsonObject {
                                put("userId", targetId.toString())
                                put("followersCount", targetCounts.followersCount)
                                put("followingCount", targetCounts.followingCount)
                                put("subscribersCount", targetCounts.subscribersCount)
                            }.toString()
                        )
                        call.respond(
                            HttpStatusCode.OK,
                            FollowMutationResponse(
                                targetUserId = decision.targetUserId.toString(),
                                relationship = decision.relationship.wireValue
                            )
                        )
                    }
                    FollowMutationDecision.SelfActionNotAllowed -> {
                        call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Something went wrong. Please try again."))
                    }
                    FollowMutationDecision.TargetNotFoundOrUnavailable -> {
                        call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "User unavailable."))
                    }
                }
            }
        }

        route("/v1/users") {
            get("/lookup/username") {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@get
                val userHash = crypto.hmacSha256Hex("usr:$userId")
                if (!enforceRateLimit(call, database, "IMPERSONATION_LOOKUP_USER", userHash, 60L, 25, requestId, userId)) {
                    return@get
                }
                val raw = call.request.queryParameters["username"]
                when (val validated = SocialSafetyValidator.validateImpersonatedUsername(raw)) {
                    is SocialValidationResult.Invalid -> {
                        call.respond(
                            HttpStatusCode.BadRequest,
                            ApiErrorResponse(validated.errorCode, validated.message)
                        )
                    }
                    is SocialValidationResult.Valid -> {
                        val (exists, _) = database.resolvePublicUsernameExists(validated.value)
                        call.respond(
                            HttpStatusCode.OK,
                            UsernameLookupResponse(username = validated.value, exists = exists)
                        )
                    }
                }
            }

            get("/by-username/{username}") {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@get
                val clientIp = resolveClientIp(call, config.trustProxyHeaders)
                val userHash = crypto.hmacSha256Hex("usr:$userId")
                val ipHash = crypto.hmacSha256Hex("ip:$clientIp")
                if (!enforceRateLimit(call, database, "PROFILE_VIEW_USER", userHash, 60L, 90, requestId, userId) ||
                    !enforceRateLimit(call, database, "PROFILE_VIEW_IP", ipHash, 60L, 180, requestId, userId)
                ) {
                    return@get
                }
                val validated = when (val v = SocialSafetyValidator.validateImpersonatedUsername(call.parameters["username"])) {
                    is SocialValidationResult.Valid -> v.value
                    is SocialValidationResult.Invalid -> {
                        call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_USERNAME", "Invalid username."))
                        return@get
                    }
                }
                respondPublicProfileLookup(call, database.getPublicUserProfileByUsername(userId, validated), config.publicBaseUrl, avatarUrlSigner)
            }

            get("/{targetUserId}") {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@get
                val clientIp = resolveClientIp(call, config.trustProxyHeaders)
                val userHash = crypto.hmacSha256Hex("usr:$userId")
                val ipHash = crypto.hmacSha256Hex("ip:$clientIp")
                if (!enforceRateLimit(call, database, "PROFILE_VIEW_USER", userHash, 60L, 90, requestId, userId) ||
                    !enforceRateLimit(call, database, "PROFILE_VIEW_IP", ipHash, 60L, 180, requestId, userId)
                ) {
                    return@get
                }
                val targetId = runCatching {
                    UUID.fromString(call.parameters["targetUserId"]?.trim().orEmpty())
                }.getOrNull() ?: run {
                    call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Invalid user."))
                    return@get
                }
                respondPublicProfileLookup(call, database.getPublicUserProfile(userId, targetId), config.publicBaseUrl, avatarUrlSigner)
            }

            get("/{targetUserId}/connections") {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@get
                val clientIp = resolveClientIp(call, config.trustProxyHeaders)
                val userHash = crypto.hmacSha256Hex("usr:$userId")
                val ipHash = crypto.hmacSha256Hex("ip:$clientIp")
                if (!enforceRateLimit(call, database, "PROFILE_SOCIAL_LIST_USER", userHash, 60L, 60, requestId, userId) ||
                    !enforceRateLimit(call, database, "PROFILE_SOCIAL_LIST_IP", ipHash, 60L, 120, requestId, userId)
                ) {
                    return@get
                }
                val targetId = runCatching {
                    UUID.fromString(call.parameters["targetUserId"]?.trim().orEmpty())
                }.getOrNull() ?: run {
                    call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Invalid user."))
                    return@get
                }
                val type = SocialListType.fromWire(call.request.queryParameters["type"]) ?: SocialListType.FOLLOWERS
                val limit = ContactsValidator.clampLimit(call.request.queryParameters["limit"]?.toIntOrNull())
                val offset = ContactsValidator.clampOffset(call.request.queryParameters["offset"]?.toIntOrNull())

                val page = database.listUserConnections(userId, targetId, type, limit, offset) ?: run {
                    call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Unavailable."))
                    return@get
                }
                val items = page.items.map { record ->
                    val signed = record.avatarKey?.let { key ->
                        avatarUrlSigner.signAvatarUrl(config.publicBaseUrl, key)
                    }
                    ContactItemDto(
                        userId = record.userId.toString(),
                        displayName = record.displayName,
                        username = record.username,
                        avatarUrl = signed?.url,
                        avatarExpiresAtEpochSec = signed?.expiresAtEpochSec,
                        relationship = record.relationship.wireValue,
                        isNearby = record.isNearby,
                        nickname = record.nickname
                    )
                }
                call.respond(
                    HttpStatusCode.OK,
                    ContactsListResponse(items = items, nextOffset = page.nextOffset, hasMore = page.hasMore)
                )
            }

            put("/{targetUserId}/nickname") {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@put
                val userHash = crypto.hmacSha256Hex("usr:$userId")
                if (!enforceRateLimit(call, database, "NICKNAME_MUTATE_USER", userHash, 60L, 30, requestId, userId)) {
                    return@put
                }
                val targetId = runCatching {
                    UUID.fromString(call.parameters["targetUserId"]?.trim().orEmpty())
                }.getOrNull() ?: run {
                    call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Invalid user."))
                    return@put
                }
                val body = call.receive<NicknameUpdateRequest>()
                val cleaned = when (val v = SocialSafetyValidator.validateNickname(body.nickname)) {
                    is SocialValidationResult.Valid -> v.value
                    is SocialValidationResult.Invalid -> {
                        call.respond(HttpStatusCode.BadRequest, ApiErrorResponse(v.errorCode, v.message))
                        return@put
                    }
                }
                when (val decision = database.upsertNicknameWithRls(userId, targetId, cleaned)) {
                    is NicknameMutationDecision.Applied -> {
                        database.appendAuditLog("NICKNAME_SET", "SUCCESS", requestId, userId)
                        eventHub.publishToUsers(
                            userIds = listOf(userId),
                            event = "nickname_updated",
                            dataJson = buildJsonObject {
                                put("targetUserId", targetId.toString())
                                put("nickname", decision.nickname.orEmpty())
                            }.toString()
                        )
                        call.respond(
                            HttpStatusCode.OK,
                            NicknameUpdateResponse(targetUserId = targetId.toString(), nickname = decision.nickname)
                        )
                    }
                    NicknameMutationDecision.SelfActionNotAllowed -> {
                        call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Not allowed."))
                    }
                    NicknameMutationDecision.TargetNotFoundOrUnavailable -> {
                        call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "User unavailable."))
                    }
                }
            }

            delete("/{targetUserId}/nickname") {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@delete
                val userHash = crypto.hmacSha256Hex("usr:$userId")
                if (!enforceRateLimit(call, database, "NICKNAME_MUTATE_USER", userHash, 60L, 30, requestId, userId)) {
                    return@delete
                }
                val targetId = runCatching {
                    UUID.fromString(call.parameters["targetUserId"]?.trim().orEmpty())
                }.getOrNull() ?: run {
                    call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Invalid user."))
                    return@delete
                }
                when (database.deleteNicknameWithRls(userId, targetId)) {
                    is NicknameMutationDecision.Applied -> {
                        database.appendAuditLog("NICKNAME_CLEAR", "SUCCESS", requestId, userId)
                        eventHub.publishToUsers(
                            userIds = listOf(userId),
                            event = "nickname_updated",
                            dataJson = buildJsonObject {
                                put("targetUserId", targetId.toString())
                                put("nickname", "")
                            }.toString()
                        )
                        call.respond(
                            HttpStatusCode.OK,
                            NicknameUpdateResponse(targetUserId = targetId.toString(), nickname = null)
                        )
                    }
                    NicknameMutationDecision.SelfActionNotAllowed -> {
                        call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Not allowed."))
                    }
                    NicknameMutationDecision.TargetNotFoundOrUnavailable -> {
                        call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "User unavailable."))
                    }
                }
            }

            post("/{targetUserId}/block") {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@post
                val userHash = crypto.hmacSha256Hex("usr:$userId")
                if (!enforceRateLimit(call, database, "BLOCK_MUTATE_USER", userHash, 60L, 20, requestId, userId)) {
                    return@post
                }
                val targetId = runCatching {
                    UUID.fromString(call.parameters["targetUserId"]?.trim().orEmpty())
                }.getOrNull() ?: run {
                    call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Invalid user."))
                    return@post
                }
                when (val decision = database.blockUserAtomic(userId, targetId)) {
                    is BlockMutationDecision.Applied -> {
                        database.appendAuditLog("USER_BLOCK", "SUCCESS", requestId, userId)
                        eventHub.publishToUsers(
                            userIds = listOf(userId, targetId),
                            event = "block_changed",
                            dataJson = buildJsonObject {
                                put("blockerId", userId.toString())
                                put("targetUserId", targetId.toString())
                                put("blocked", true)
                            }.toString()
                        )
                        eventHub.publishBroadcast(
                            event = "counts_updated",
                            dataJson = buildJsonObject {
                                put("userId", userId.toString())
                                put("followersCount", decision.actorCounts.followersCount)
                                put("followingCount", decision.actorCounts.followingCount)
                                put("subscribersCount", decision.actorCounts.subscribersCount)
                            }.toString()
                        )
                        eventHub.publishBroadcast(
                            event = "counts_updated",
                            dataJson = buildJsonObject {
                                put("userId", targetId.toString())
                                put("followersCount", decision.targetCounts.followersCount)
                                put("followingCount", decision.targetCounts.followingCount)
                                put("subscribersCount", decision.targetCounts.subscribersCount)
                            }.toString()
                        )
                        call.respond(
                            HttpStatusCode.OK,
                            BlockMutationResponse(
                                targetUserId = targetId.toString(),
                                blocked = true,
                                followersCount = decision.targetCounts.followersCount,
                                followingCount = decision.targetCounts.followingCount
                            )
                        )
                    }
                    BlockMutationDecision.SelfActionNotAllowed -> {
                        call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Not allowed."))
                    }
                    BlockMutationDecision.TargetNotFound -> {
                        call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "User unavailable."))
                    }
                }
            }

            delete("/{targetUserId}/block") {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@delete
                val userHash = crypto.hmacSha256Hex("usr:$userId")
                if (!enforceRateLimit(call, database, "BLOCK_MUTATE_USER", userHash, 60L, 20, requestId, userId)) {
                    return@delete
                }
                val targetId = runCatching {
                    UUID.fromString(call.parameters["targetUserId"]?.trim().orEmpty())
                }.getOrNull() ?: run {
                    call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Invalid user."))
                    return@delete
                }
                when (val decision = database.unblockUserAtomic(userId, targetId)) {
                    is BlockMutationDecision.Applied -> {
                        database.appendAuditLog("USER_UNBLOCK", "SUCCESS", requestId, userId)
                        eventHub.publishToUsers(
                            userIds = listOf(userId, targetId),
                            event = "block_changed",
                            dataJson = buildJsonObject {
                                put("blockerId", userId.toString())
                                put("targetUserId", targetId.toString())
                                put("blocked", false)
                            }.toString()
                        )
                        call.respond(
                            HttpStatusCode.OK,
                            BlockMutationResponse(
                                targetUserId = targetId.toString(),
                                blocked = false,
                                followersCount = decision.targetCounts.followersCount,
                                followingCount = decision.targetCounts.followingCount
                            )
                        )
                    }
                    BlockMutationDecision.SelfActionNotAllowed -> {
                        call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Not allowed."))
                    }
                    BlockMutationDecision.TargetNotFound -> {
                        call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "User unavailable."))
                    }
                }
            }

            post("/{targetUserId}/report") {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@post
                val clientIp = resolveClientIp(call, config.trustProxyHeaders)
                val userHash = crypto.hmacSha256Hex("usr:$userId")
                val ipHash = crypto.hmacSha256Hex("ip:$clientIp")
                if (!enforceRateLimit(call, database, "REPORT_SUBMIT_USER", userHash, 3600L, 10, requestId, userId) ||
                    !enforceRateLimit(call, database, "REPORT_SUBMIT_IP", ipHash, 3600L, 25, requestId, userId)
                ) {
                    return@post
                }
                val targetId = runCatching {
                    UUID.fromString(call.parameters["targetUserId"]?.trim().orEmpty())
                }.getOrNull() ?: run {
                    logger.warn("request_id={} event=report_invalid_target actor={}", requestId, userId)
                    call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Invalid user."))
                    return@post
                }
                val idemKey = call.request.header("Idempotency-Key")?.trim().orEmpty()
                if (!ContactsValidator.isValidIdempotencyKey(idemKey)) {
                    logger.warn("request_id={} event=report_missing_idempotency actor={} target={}", requestId, userId, targetId)
                    call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("IDEMPOTENCY_REQUIRED", "Missing request key."))
                    return@post
                }
                val body = call.receive<ReportUserRequest>()
                val reason = ReportReason.fromWire(body.reason) ?: run {
                    logger.warn("request_id={} event=report_invalid_reason actor={} target={}", requestId, userId, targetId)
                    call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REASON", "Select a reason."))
                    return@post
                }
                val impersonatedUsername: String? = if (reason == ReportReason.IMPERSONATION) {
                    when (val v = SocialSafetyValidator.validateImpersonatedUsername(body.impersonatedUsername)) {
                        is SocialValidationResult.Valid -> v.value
                        is SocialValidationResult.Invalid -> {
                            call.respond(HttpStatusCode.BadRequest, ApiErrorResponse(v.errorCode, v.message))
                            return@post
                        }
                    }
                } else {
                    null
                }
                val details = SocialSafetyValidator.sanitizeReportDetails(body.details)

                when (
                    val decision = database.submitReportAtomic(
                        reporterId = userId,
                        targetUserId = targetId,
                        reason = reason,
                        impersonatedUsername = impersonatedUsername,
                        details = details,
                        idempotencyKey = idemKey
                    )
                ) {
                    is ReportSubmitDecision.Submitted -> {
                        database.appendAuditLog("USER_REPORT_${reason.wireValue}", "SUCCESS", requestId, userId)
                        call.respond(
                            if (decision.deduplicated) HttpStatusCode.OK else HttpStatusCode.Created,
                            ReportUserResponse(
                                reportId = decision.reportId.toString(),
                                status = decision.status,
                                deduplicated = decision.deduplicated
                            )
                        )
                    }
                    ReportSubmitDecision.SelfActionNotAllowed -> {
                        call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_REQUEST", "Not allowed."))
                    }
                    ReportSubmitDecision.TargetNotFound -> {
                        logger.warn("request_id={} event=report_target_not_found actor={} target={}", requestId, userId, targetId)
                        call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "User unavailable."))
                    }
                }
            }
        }

        route("/v1/events") {
            get("/stream") {
                val requestId = call.callId.orEmpty()
                val userId = authenticateUserId(call, jwtService, crypto) ?: return@get
                val userHash = crypto.hmacSha256Hex("usr:$userId")
                if (!enforceRateLimit(call, database, "EVENTS_STREAM_USER", userHash, 60L, 12, requestId, userId)) {
                    return@get
                }
                call.response.header(HttpHeaders.CacheControl, "no-cache, no-transform")
                call.response.header(HttpHeaders.Connection, "keep-alive")
                call.response.header("X-Accel-Buffering", "no")

                val channel = eventHub.subscribe(userId)
                try {
                    call.respondTextWriter(contentType = ContentType.Text.EventStream) {
                        write("event: connected\ndata: {\"ok\":true}\n\n")
                        flush()
                        while (!channel.isClosedForReceive) {
                            val evt = withTimeoutOrNull(25_000L) {
                                channel.receiveCatching().getOrNull()
                            }
                            if (evt != null) {
                                write("id: ${evt.id}\nevent: ${evt.event}\ndata: ${evt.dataJson}\n\n")
                                flush()
                            } else if (channel.isClosedForReceive) {
                                break
                            } else {
                                write("event: heartbeat\ndata: {}\n\n")
                                flush()
                            }
                        }
                    }
                } finally {
                    eventHub.unsubscribe(userId, channel)
                }
            }
        }

        val pushDb = PushDatabase(database)
        val pushDispatcher = PushDispatchService(
            pushDb = pushDb,
            avatarUrlSigner = avatarUrlSigner,
            publicBaseUrl = config.publicBaseUrl,
            fcmServiceAccountJson = config.fcmServiceAccountJson,
            apnsKeyP8 = config.apnsKeyP8,
            apnsKeyId = config.apnsKeyId,
            apnsTeamId = config.apnsTeamId,
            apnsBundleId = config.apnsBundleId,
            apnsUseSandbox = config.apnsUseSandbox
        )
        installPushRoutes(
            authDb = database,
            pushDb = pushDb,
            jwtService = jwtService,
            crypto = crypto
        )

        val chatDb = ChatDatabase(database)
        val chatHub = ChatWebSocketHub()
        installChatRoutes(
            authDb = database,
            chatDb = chatDb,
            chatHub = chatHub,
            jwtService = jwtService,
            crypto = crypto,
            publicBaseUrl = config.publicBaseUrl,
            avatarUrlSigner = avatarUrlSigner,
            pushDispatcher = pushDispatcher
        )

        val storyStorage = StoryStorageService(config)
        val storyDb = StoryDatabase(database)
        val storyWorker = StoryProcessingWorker(
            config = config,
            storyDb = storyDb,
            storage = storyStorage
        )
        storyWorker.start()
        installStoryRoutes(
            authDb = database,
            storyDb = storyDb,
            storage = storyStorage,
            jwtService = jwtService,
            crypto = crypto,
            publicBaseUrl = config.publicBaseUrl,
            avatarUrlSigner = avatarUrlSigner
        )

        val postStorage = PostStorageService(config)
        val postDb = PostDatabase(database)
        val postWorker = PostProcessingWorker(
            config = config,
            postDb = postDb,
            storage = postStorage
        )
        postWorker.start()
        installPostRoutes(
            authDb = database,
            postDb = postDb,
            storage = postStorage,
            jwtService = jwtService,
            crypto = crypto,
            publicBaseUrl = config.publicBaseUrl,
            avatarUrlSigner = avatarUrlSigner
        )

        val reelsDb = ReelsDatabase(database)
        val reelsWsHub = ReelsWebSocketHub()
        installReelsRoutes(
            authDb = database,
            reelsDb = reelsDb,
            storage = postStorage,
            wsHub = reelsWsHub,
            jwtService = jwtService,
            crypto = crypto,
            publicBaseUrl = config.publicBaseUrl,
            avatarUrlSigner = avatarUrlSigner
        )

        val commentsDb = CommentsDatabase(database)
        installCommentsRoutes(
            authDb = database,
            commentsDb = commentsDb,
            storage = postStorage,
            wsHub = reelsWsHub,
            jwtService = jwtService,
            crypto = crypto,
            publicBaseUrl = config.publicBaseUrl,
            avatarUrlSigner = avatarUrlSigner
        )
    }
}

private suspend fun respondPublicProfileLookup(
    call: ApplicationCall,
    lookup: PublicProfileLookupResult,
    publicBaseUrl: String,
    avatarUrlSigner: AvatarUrlSigner
) {
    when (lookup) {
        is PublicProfileLookupResult.Visible -> {
            call.respond(HttpStatusCode.OK, toPublicProfileDto(lookup.profile, publicBaseUrl, avatarUrlSigner))
        }
        is PublicProfileLookupResult.BlockedByViewer -> {
            call.respond(HttpStatusCode.OK, toPublicProfileDto(lookup.profile, publicBaseUrl, avatarUrlSigner))
        }
        is PublicProfileLookupResult.BlockedByTarget -> {
            call.respond(
                HttpStatusCode.Forbidden,
                PublicProfileDto(
                    userId = lookup.targetUserId.toString(),
                    displayName = "",
                    username = "",
                    isBlockedByTarget = true
                )
            )
        }
        PublicProfileLookupResult.NotFound -> {
            call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Profile unavailable."))
        }
    }
}

private fun toPublicProfileDto(
    record: PublicProfileRecord,
    publicBaseUrl: String,
    avatarUrlSigner: AvatarUrlSigner
): PublicProfileDto {
    val isBlocked = record.isBlockedByViewer || record.isBlockedByTarget
    val signedAvatar = if (isBlocked) null else record.avatarKey?.let { avatarUrlSigner.signAvatarUrl(publicBaseUrl, it) }
    val signedBackgrounds = if (isBlocked) {
        emptyList()
    } else {
        record.backgroundPhotos.mapNotNull {
            toBackgroundDto(it, publicBaseUrl, avatarUrlSigner)
        }
    }
    return PublicProfileDto(
        userId = record.userId.toString(),
        displayName = record.displayName,
        username = record.username,
        bio = if (record.isBlockedByViewer || record.isBlockedByTarget) "" else record.bio,
        avatarUrl = signedAvatar?.url,
        avatarExpiresAtEpochSec = signedAvatar?.expiresAtEpochSec,
        isVerified = record.isVerified,
        followersCount = if (record.isBlockedByViewer || record.isBlockedByTarget) 0L else record.followersCount,
        followingCount = if (record.isBlockedByViewer || record.isBlockedByTarget) 0L else record.followingCount,
        subscribersCount = if (record.isBlockedByViewer || record.isBlockedByTarget) 0L else record.subscribersCount,
        relationship = if (record.isBlockedByViewer || record.isBlockedByTarget) "NONE" else record.relationship.wireValue,
        nickname = record.nickname,
        isBlockedByViewer = record.isBlockedByViewer,
        isBlockedByTarget = record.isBlockedByTarget,
        backgroundPhotos = signedBackgrounds
    )
}

private suspend fun authenticateUserId(
    call: ApplicationCall,
    jwtService: JwtService,
    crypto: CryptoService
): UUID? {
    val authHeader = call.request.header(HttpHeaders.Authorization)?.trim().orEmpty()
    if (!authHeader.startsWith("Bearer ")) {
        call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Session expired. Please sign in again."))
        return null
    }
    val token = authHeader.removePrefix("Bearer ").trim()
    val claims = jwtService.verifyAccessClaims(token) ?: run {
        call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Session expired. Please sign in again."))
        return null
    }
    val deviceHeader = call.request.header("X-Device-Id")?.trim().orEmpty()
    if (deviceHeader.isNotEmpty() && !claims.devPrefix.isNullOrBlank()) {
        val expectedPrefix = crypto.hmacSha256Hex("dev:$deviceHeader").take(16)
        if (!crypto.constantTimeEqualsHex(claims.devPrefix, expectedPrefix)) {
            call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("SESSION_REVOKED", "Session expired. Please sign in again."))
            return null
        }
    }
    return claims.userId
}

private suspend fun enforceRateLimit(
    call: ApplicationCall,
    database: AuthDatabase,
    scope: String,
    keyHash: String,
    windowSeconds: Long,
    maxRequests: Int,
    requestId: String,
    actorUserId: UUID? = null
): Boolean {
    return when (val limit = database.consumeApiRateLimit(scope, keyHash, windowSeconds, maxRequests)) {
        RateLimitDecision.Allowed -> true
        is RateLimitDecision.Blocked -> {
            logger.warn(
                "request_id={} event=api_rate_limited scope={} retry_after={}",
                requestId, limit.scope, limit.retryAfterSeconds
            )
            database.appendAuditLog("API_RATE_LIMIT", "BLOCKED_${limit.scope}", requestId, actorUserId)
            call.response.header(HttpHeaders.RetryAfter, limit.retryAfterSeconds.toString())
            call.respond(
                HttpStatusCode.TooManyRequests,
                ApiErrorResponse(
                    errorCode = "RATE_LIMITED",
                    message = "Too many requests. Please try again later.",
                    retryAfterSeconds = limit.retryAfterSeconds
                )
            )
            false
        }
    }
}

private fun toBackgroundDto(
    record: ProfileBackgroundRecord,
    publicBaseUrl: String,
    avatarUrlSigner: AvatarUrlSigner
): ProfileBackgroundDto? {
    val signed = avatarUrlSigner.signBackgroundUrl(publicBaseUrl, record.imageKey) ?: return null
    return ProfileBackgroundDto(
        id = record.id.toString(),
        url = signed.url,
        expiresAtEpochSec = signed.expiresAtEpochSec,
        sortOrder = record.sortOrder
    )
}

private fun toProfileDto(
    record: ProfileRecord,
    publicBaseUrl: String,
    avatarUrlSigner: AvatarUrlSigner
): ProfileDto {
    val signed = record.avatarKey?.let { avatarUrlSigner.signAvatarUrl(publicBaseUrl, it) }
    val signedBackgrounds = record.backgroundPhotos.mapNotNull {
        toBackgroundDto(it, publicBaseUrl, avatarUrlSigner)
    }
    return ProfileDto(
        userId = record.userId.toString(),
        displayName = record.displayName,
        username = record.username,
        dateOfBirth = record.dateOfBirth,
        gender = record.gender,
        bio = record.bio,
        avatarUrl = signed?.url,
        profileCompleted = record.profileCompleted,
        isVerified = record.isBadgeVerified,
        followersCount = record.followersCount,
        followingCount = record.followingCount,
        backgroundPhotos = signedBackgrounds
    )
}

private fun resolveClientIp(call: ApplicationCall, trustProxyHeaders: Boolean): String {
    if (trustProxyHeaders) {
        val forwarded = call.request.header("X-Forwarded-For")
            ?.split(",")
            ?.firstOrNull()
            ?.trim()
        if (!forwarded.isNullOrBlank()) return forwarded
    }
    return call.request.origin.remoteAddress
}

private fun toSessionResponse(
    accessToken: String,
    refreshToken: String,
    expiresInSeconds: Long,
    user: AuthUserRecord
) = AuthSessionResponse(
    accessToken = accessToken,
    refreshToken = refreshToken,
    expiresInSeconds = expiresInSeconds,
    user = UserSummaryDto(
        userId = user.userId.toString(),
        maskedIdentifier = user.maskedIdentifier,
        authProvider = user.authProvider,
        verified = user.verified,
        profileCompleted = user.profileCompleted
    )
)
