package com.telefam.forrum.backend.chat

import com.telefam.forrum.backend.ApiErrorResponse
import com.telefam.forrum.backend.auth.AuthDatabase
import com.telefam.forrum.backend.auth.RateLimitDecision
import com.telefam.forrum.backend.contacts.AvatarUrlSigner
import com.telefam.forrum.backend.push.PushDispatchService
import com.telefam.forrum.backend.security.CryptoService
import com.telefam.forrum.backend.security.JwtService
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.plugins.callid.callId
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Routing
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.CloseReason
import io.ktor.websocket.Frame
import io.ktor.websocket.close
import io.ktor.websocket.readText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.slf4j.LoggerFactory
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

private val chatLogger = LoggerFactory.getLogger("TelefamChatRoutes")

@Serializable
data class SignedPreKeyWireDto(val keyId: Int, val publicKey: String, val signature: String)

@Serializable
data class OneTimePreKeyWireDto(val keyId: Int, val publicKey: String)

@Serializable
data class RegisterDeviceKeysRequest(
    val deviceName: String = "",
    val platform: String = "android",
    val registrationId: Int,
    val identityKeyPub: String,
    val signedPreKey: SignedPreKeyWireDto,
    val kyberPreKey: SignedPreKeyWireDto? = null,
    val oneTimePreKeys: List<OneTimePreKeyWireDto> = emptyList()
)

@Serializable
data class RegisterDeviceKeysResponse(val remainingOneTimePreKeys: Int)

@Serializable
data class PreKeyBundleWireDto(
    val userId: String,
    val deviceId: String,
    val registrationId: Int,
    val identityKeyPub: String,
    val signedPreKey: SignedPreKeyWireDto,
    val kyberPreKey: SignedPreKeyWireDto? = null,
    val oneTimePreKey: OneTimePreKeyWireDto? = null
)

@Serializable
data class PreKeyBundleListResponse(val devices: List<PreKeyBundleWireDto>)

@Serializable
data class ChatPrivacyWireDto(
    val readReceipts: String = "ANYONE",
    val deliveryStatus: String = "ANYONE",
    val typingIndicators: String = "ANYONE",
    val whoCanScreenshot: String = "ANYONE",
    val whoCanShareChats: String = "ANYONE",
    val whoCanSaveMedia: String = "ANYONE",
    val whoCanCopyMessage: String = "ANYONE",
    val onlineIndicators: String = "ANYONE",
    val lastSeen: String = "ANYONE",
    val whoCanMessage: String = "ANYONE"
)

@Serializable
data class EffectiveChatPrivacyWireDto(
    val showReadReceipts: Boolean = true,
    val showDeliveryStatus: Boolean = true,
    val showTyping: Boolean = true,
    val canScreenshot: Boolean = true,
    val canShareChats: Boolean = true,
    val canSaveMedia: Boolean = true,
    val canCopyMessage: Boolean = true,
    val showOnline: Boolean = true,
    val showLastSeen: Boolean = true
)

@Serializable
data class PendingRequestCountResponse(val count: Int)

@Serializable
data class ConversationSummaryWireDto(
    val conversationId: String,
    val peerUserId: String,
    val peerDisplayName: String,
    val peerUsername: String,
    val peerAvatarUrl: String?,
    val peerNickname: String?,
    val peerOnline: Boolean,
    val peerLastActiveAtEpochMs: Long,
    val isBlockedByViewer: Boolean,
    val isBlockedByPeer: Boolean,
    val isMuted: Boolean,
    val disappearingTtlSec: Int,
    val unreadCount: Int,
    val lastMessageId: String?,
    val lastMessageAtEpochMs: Long?,
    val lastMessageContentKind: String?,
    val lastMessageIsViewOnce: Boolean,
    val lastMessageSenderId: String?,
    val requestStatus: String = "ACCEPTED",
    val requestedById: String? = null,
    val peerLastReadAtEpochMs: Long = 0L,
    val peerLastDeliveredAtEpochMs: Long = 0L,
    val effectivePrivacy: EffectiveChatPrivacyWireDto = EffectiveChatPrivacyWireDto()
)

@Serializable
data class ConversationsListResponse(
    val items: List<ConversationSummaryWireDto>,
    val pendingRequestCount: Int = 0
)

@Serializable
data class EnsureConversationRequest(val peerUserId: String)

@Serializable
data class EnsureConversationResponse(val conversationId: String)

@Serializable
data class OutgoingEnvelopeDto(
    val clientMessageId: String,
    val recipientDeviceId: String,
    val messageType: Int,
    val contentKind: String = "text",
    val ciphertextB64: String,
    val replyToId: String? = null,
    val isViewOnce: Boolean = false
)

@Serializable
data class SendMessagesRequest(
    val recipientUserId: String,
    val envelopes: List<OutgoingEnvelopeDto>
)

@Serializable
data class ChatMessageWireDto(
    val id: String,
    val conversationId: String,
    val clientMessageId: String,
    val senderId: String,
    val senderDeviceId: String,
    val recipientId: String,
    val recipientDeviceId: String,
    val messageType: Int,
    val contentKind: String,
    val ciphertextB64: String,
    val replyToId: String?,
    val isViewOnce: Boolean,
    val viewOnceConsumed: Boolean,
    val expiresAtEpochMs: Long?,
    val serverTsEpochMs: Long
)

@Serializable
data class SendMessagesResponse(val conversationId: String, val stored: List<ChatMessageWireDto>)

@Serializable
data class MessagesPageResponse(val items: List<ChatMessageWireDto>, val hasMore: Boolean)

@Serializable
data class MarkReadRequest(val readUpToEpochMs: Long)

@Serializable
data class MarkDeliveredRequest(val deliveredUpToEpochMs: Long)

@Serializable
data class UpdateConversationSettingsRequest(
    val isMuted: Boolean? = null,
    val disappearingTtlSec: Int? = null
)

@Serializable
data class PinBackupWireDto(
    val saltB64: String,
    val iterations: Int,
    val nonceB64: String,
    val ciphertextB64: String,
    val version: Int = 1,
    val updatedAtEpochMs: Long = 0L
)

@Serializable
data class DeviceLinkCreateRequest(val newDeviceEphemeralPub: String)

@Serializable
data class DeviceLinkCreateResponse(val sessionToken: String, val expiresAtEpochMs: Long)

@Serializable
data class DeviceLinkApproveRequest(
    val sessionToken: String,
    val primaryEphemeralPub: String,
    val transferNonceB64: String,
    val encryptedTransferBlobB64: String
)

@Serializable
data class DeviceLinkStatusResponse(
    val status: String,
    val primaryEphemeralPub: String? = null,
    val transferNonceB64: String? = null,
    val encryptedTransferBlobB64: String? = null
)

private val chatJson = Json { ignoreUnknownKeys = true; encodeDefaults = true }
private val chatRandom = SecureRandom()

fun Routing.installChatRoutes(
    authDb: AuthDatabase,
    chatDb: ChatDatabase,
    chatHub: ChatWebSocketHub,
    jwtService: JwtService,
    crypto: CryptoService,
    publicBaseUrl: String,
    avatarUrlSigner: AvatarUrlSigner,
    pushDispatcher: PushDispatchService? = null
) {
    suspend fun authAndDevice(call: ApplicationCall): Pair<UUID, String>? {
        val header = call.request.header(HttpHeaders.Authorization)?.trim().orEmpty()
        if (!header.startsWith("Bearer ")) {
            call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Session expired."))
            return null
        }
        val claims = jwtService.verifyAccessClaims(header.removePrefix("Bearer ").trim()) ?: run {
            call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Session expired."))
            return null
        }
        val deviceId = call.request.header("X-Device-Id")?.trim().orEmpty()
        if (deviceId.length < 16 || deviceId.length > 128) {
            call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_DEVICE", "Invalid device."))
            return null
        }
        if (!claims.devPrefix.isNullOrBlank()) {
            val expected = crypto.hmacSha256Hex("dev:$deviceId").take(16)
            if (!crypto.constantTimeEqualsHex(claims.devPrefix, expected)) {
                call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("SESSION_REVOKED", "Session expired."))
                return null
            }
        }
        return claims.userId to deviceId
    }

    suspend fun rateLimit(call: ApplicationCall, scope: String, key: String, windowSec: Long, max: Int): Boolean {
        val keyHash = crypto.hmacSha256Hex("$scope:$key")
        return when (val d = authDb.consumeApiRateLimit(scope, keyHash, windowSec, max)) {
            RateLimitDecision.Allowed -> true
            is RateLimitDecision.Blocked -> {
                call.response.header(HttpHeaders.RetryAfter, d.retryAfterSeconds.toString())
                call.respond(HttpStatusCode.TooManyRequests, ApiErrorResponse("RATE_LIMITED", "Too many requests.", d.retryAfterSeconds))
                false
            }
        }
    }

    route("/v1/devices") {
        post("/keys") {
            val (userId, deviceId) = authAndDevice(call) ?: return@post
            if (!rateLimit(call, "CHAT_KEYS_USER", userId.toString(), 60L, 20)) return@post
            val body = call.receive<RegisterDeviceKeysRequest>()
            if (body.identityKeyPub.length !in 32..256 ||
                body.signedPreKey.publicKey.length !in 32..256 ||
                body.signedPreKey.signature.length !in 32..256
            ) {
                call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_KEYS", "Invalid cryptographic keys."))
                return@post
            }
            val remaining = chatDb.registerDeviceKeys(
                userId = userId,
                deviceId = deviceId,
                deviceName = body.deviceName,
                platform = body.platform,
                registrationId = body.registrationId,
                identityKeyPub = body.identityKeyPub,
                signedPreKey = SignedPreKeyRecord(body.signedPreKey.keyId, body.signedPreKey.publicKey, body.signedPreKey.signature),
                kyberPreKey = body.kyberPreKey?.let { SignedPreKeyRecord(it.keyId, it.publicKey, it.signature) },
                oneTimePreKeys = body.oneTimePreKeys.map { OneTimePreKeyRecord(it.keyId, it.publicKey) }
            )
            call.respond(HttpStatusCode.OK, RegisterDeviceKeysResponse(remaining))
        }

        get("/{targetUserId}/prekeys") {
            val (userId, _) = authAndDevice(call) ?: return@get
            if (!rateLimit(call, "CHAT_PREKEYS_USER", userId.toString(), 60L, 60)) return@get
            val targetId = runCatching { UUID.fromString(call.parameters["targetUserId"]) }.getOrNull() ?: run {
                call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_USER", "Invalid user."))
                return@get
            }
            val bundles = chatDb.fetchPreKeyBundles(targetId).map { b ->
                PreKeyBundleWireDto(
                    userId = b.userId.toString(),
                    deviceId = b.deviceId,
                    registrationId = b.registrationId,
                    identityKeyPub = b.identityKeyPub,
                    signedPreKey = SignedPreKeyWireDto(b.signedPreKey.keyId, b.signedPreKey.publicKey, b.signedPreKey.signature),
                    kyberPreKey = b.kyberPreKey?.let { SignedPreKeyWireDto(it.keyId, it.publicKey, it.signature) },
                    oneTimePreKey = b.oneTimePreKey?.let { OneTimePreKeyWireDto(it.keyId, it.publicKey) }
                )
            }
            if (bundles.isEmpty()) {
                chatLogger.warn("request_id={} event=chat_prekeys_empty actor={} target={}", call.callId.orEmpty(), userId, targetId)
            }
            call.respond(HttpStatusCode.OK, PreKeyBundleListResponse(bundles))
        }
    }

    route("/v1/chats") {
        get("/privacy") {
            val (userId, _) = authAndDevice(call) ?: return@get
            if (!rateLimit(call, "CHAT_PRIVACY_USER", userId.toString(), 60L, 60)) return@get
            val record = chatDb.getPrivacySettings(userId)
            call.respond(HttpStatusCode.OK, record.toWireDto())
        }

        put("/privacy") {
            val (userId, _) = authAndDevice(call) ?: return@put
            if (!rateLimit(call, "CHAT_PRIVACY_USER", userId.toString(), 60L, 40)) return@put
            val body = call.receive<ChatPrivacyWireDto>()
            val binaryFields = listOf(
                body.readReceipts, body.deliveryStatus, body.typingIndicators,
                body.whoCanScreenshot, body.whoCanShareChats, body.whoCanSaveMedia,
                body.whoCanCopyMessage, body.onlineIndicators, body.lastSeen
            )
            if (binaryFields.any { !ChatPrivacyPolicyMath.isValidBinary(it) } ||
                !ChatPrivacyPolicyMath.isValidWhoCanMessage(body.whoCanMessage)
            ) {
                call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_PRIVACY", "Invalid privacy option."))
                return@put
            }
            val saved = chatDb.upsertPrivacySettings(
                userId,
                ChatPrivacyRecord(
                    readReceipts = body.readReceipts.uppercase(),
                    deliveryStatus = body.deliveryStatus.uppercase(),
                    typingIndicators = body.typingIndicators.uppercase(),
                    whoCanScreenshot = body.whoCanScreenshot.uppercase(),
                    whoCanShareChats = body.whoCanShareChats.uppercase(),
                    whoCanSaveMedia = body.whoCanSaveMedia.uppercase(),
                    whoCanCopyMessage = body.whoCanCopyMessage.uppercase(),
                    onlineIndicators = body.onlineIndicators.uppercase(),
                    lastSeen = body.lastSeen.uppercase(),
                    whoCanMessage = body.whoCanMessage.uppercase()
                )
            )
            call.respond(HttpStatusCode.OK, saved.toWireDto())
        }

        get("/requests") {
            val (userId, deviceId) = authAndDevice(call) ?: return@get
            if (!rateLimit(call, "CHAT_REQUESTS_USER", userId.toString(), 60L, 60)) return@get
            val (items, pendingCount) = chatDb.listMessageRequests(userId, deviceId)
            call.respond(
                HttpStatusCode.OK,
                ConversationsListResponse(
                    items = items.map { it.toSummaryWireDto(chatHub, publicBaseUrl, avatarUrlSigner) },
                    pendingRequestCount = pendingCount
                )
            )
        }

        get("/requests/count") {
            val (userId, _) = authAndDevice(call) ?: return@get
            if (!rateLimit(call, "CHAT_REQUESTS_USER", userId.toString(), 60L, 90)) return@get
            call.respond(HttpStatusCode.OK, PendingRequestCountResponse(chatDb.getPendingRequestCount(userId)))
        }

        post("/requests/{conversationId}/accept") {
            val (userId, _) = authAndDevice(call) ?: return@post
            if (!rateLimit(call, "CHAT_REQUESTS_USER", userId.toString(), 60L, 40)) return@post
            val convId = runCatching { UUID.fromString(call.parameters["conversationId"]) }.getOrNull() ?: run {
                call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_CONVERSATION", "Invalid chat."))
                return@post
            }
            val result = chatDb.acceptMessageRequest(userId, convId)
            if (!result.success) {
                call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Request unavailable."))
                return@post
            }
            val resolvedEvt = buildJsonObject {
                put("event", "message_request_resolved")
                put("conversationId", convId.toString())
                put("action", "accepted")
                put("pendingRequestCount", result.remainingPendingCount)
            }.toString()
            chatHub.sendToUser(userId, resolvedEvt)
            result.peerUserId?.let { peer ->
                val acceptedEvt = buildJsonObject {
                    put("event", "request_accepted")
                    put("conversationId", convId.toString())
                    put("peerUserId", userId.toString())
                }.toString()
                chatHub.sendToUser(peer, acceptedEvt)
            }
            call.respond(HttpStatusCode.OK, PendingRequestCountResponse(result.remainingPendingCount))
        }

        post("/requests/{conversationId}/delete") {
            val (userId, _) = authAndDevice(call) ?: return@post
            if (!rateLimit(call, "CHAT_REQUESTS_USER", userId.toString(), 60L, 40)) return@post
            val convId = runCatching { UUID.fromString(call.parameters["conversationId"]) }.getOrNull() ?: run {
                call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_CONVERSATION", "Invalid chat."))
                return@post
            }
            val result = chatDb.deleteMessageRequest(userId, convId)
            if (!result.success) {
                call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Request unavailable."))
                return@post
            }
            val resolvedEvt = buildJsonObject {
                put("event", "message_request_resolved")
                put("conversationId", convId.toString())
                put("action", "deleted")
                put("pendingRequestCount", result.remainingPendingCount)
            }.toString()
            chatHub.sendToUser(userId, resolvedEvt)
            call.respond(HttpStatusCode.OK, PendingRequestCountResponse(result.remainingPendingCount))
        }

        post("/requests/{conversationId}/block") {
            val (userId, _) = authAndDevice(call) ?: return@post
            if (!rateLimit(call, "CHAT_REQUESTS_USER", userId.toString(), 60L, 30)) return@post
            val convId = runCatching { UUID.fromString(call.parameters["conversationId"]) }.getOrNull() ?: run {
                call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_CONVERSATION", "Invalid chat."))
                return@post
            }
            val result = chatDb.blockMessageRequest(userId, convId)
            if (!result.success) {
                call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Request unavailable."))
                return@post
            }
            val resolvedEvt = buildJsonObject {
                put("event", "message_request_resolved")
                put("conversationId", convId.toString())
                put("action", "blocked")
                put("pendingRequestCount", result.remainingPendingCount)
            }.toString()
            chatHub.sendToUser(userId, resolvedEvt)
            call.respond(HttpStatusCode.OK, PendingRequestCountResponse(result.remainingPendingCount))
        }

        get {
            val (userId, deviceId) = authAndDevice(call) ?: return@get
            if (!rateLimit(call, "CHAT_LIST_USER", userId.toString(), 60L, 60)) return@get
            val (records, pendingCount) = chatDb.listConversations(userId, deviceId)
            val items = records.map { it.toSummaryWireDto(chatHub, publicBaseUrl, avatarUrlSigner) }
            call.respond(HttpStatusCode.OK, ConversationsListResponse(items, pendingCount))
        }

        post("/conversations") {
            val (userId, _) = authAndDevice(call) ?: return@post
            val body = call.receive<EnsureConversationRequest>()
            val peerId = runCatching { UUID.fromString(body.peerUserId) }.getOrNull() ?: run {
                call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_USER", "Invalid user."))
                return@post
            }
            if (peerId == userId) {
                call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_USER", "Invalid user."))
                return@post
            }
            val convId = chatDb.getOrCreateConversation(userId, peerId)
            call.respond(HttpStatusCode.OK, EnsureConversationResponse(convId.toString()))
        }

        post("/messages") {
            val (userId, deviceId) = authAndDevice(call) ?: return@post
            if (!rateLimit(call, "CHAT_SEND_USER", userId.toString(), 60L, 120)) return@post
            val body = call.receive<SendMessagesRequest>()
            val recipientId = runCatching { UUID.fromString(body.recipientUserId) }.getOrNull() ?: run {
                chatLogger.warn("request_id={} event=chat_send_invalid_recipient actor={}", call.callId.orEmpty(), userId)
                call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_USER", "Invalid recipient."))
                return@post
            }
            if (body.envelopes.isEmpty() || body.envelopes.any { it.ciphertextB64.isBlank() || it.ciphertextB64.length > 2_000_000 }) {
                chatLogger.warn(
                    "request_id={} event=chat_send_invalid_payload actor={} recipient={} count={}",
                    call.callId.orEmpty(), userId, recipientId, body.envelopes.size
                )
                call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_PAYLOAD", "Invalid message envelope."))
                return@post
            }
            val result = chatDb.storeEnvelopes(
                senderId = userId,
                senderDeviceId = deviceId,
                recipientId = recipientId,
                envelopes = body.envelopes.map {
                    ChatDatabase.OutgoingEnvelopeInput(
                        clientMessageId = it.clientMessageId.take(64),
                        recipientDeviceId = it.recipientDeviceId.take(128),
                        messageType = it.messageType,
                        contentKind = it.contentKind.take(32),
                        ciphertextB64 = it.ciphertextB64,
                        replyToId = it.replyToId?.take(64),
                        isViewOnce = it.isViewOnce
                    )
                }
            )
            when (result) {
                SendMessageResult.Blocked -> {
                    chatLogger.info("request_id={} event=chat_send_blocked actor={} recipient={}", call.callId.orEmpty(), userId, recipientId)
                    call.respond(HttpStatusCode.Forbidden, ApiErrorResponse("USER_BLOCKED", "Message blocked."))
                }
                SendMessageResult.InvalidRecipient -> {
                    chatLogger.warn("request_id={} event=chat_send_recipient_unavailable actor={} recipient={}", call.callId.orEmpty(), userId, recipientId)
                    call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Recipient unavailable."))
                }
                is SendMessageResult.MessagingRestricted -> {
                    val code = when (result.reason) {
                        "NOBODY" -> "MESSAGING_DISABLED"
                        "FRIENDS" -> "MESSAGING_FRIENDS_ONLY"
                        else -> "MESSAGE_DECLINED"
                    }
                    chatLogger.info("request_id={} event=chat_send_restricted reason={} actor={} recipient={}", call.callId.orEmpty(), result.reason, userId, recipientId)
                    call.respond(HttpStatusCode.Forbidden, ApiErrorResponse(code, "Message not allowed."))
                }
                is SendMessageResult.Stored -> {
                    val wireList = result.messages.map { it.toWireDto() }
                    for (env in wireList) {
                        val push = buildJsonObject {
                            put("event", "chat_message")
                            put("conversationId", env.conversationId)
                            put("messageId", env.id)
                            put("clientMessageId", env.clientMessageId)
                            put("senderId", env.senderId)
                            put("senderDeviceId", env.senderDeviceId)
                            put("messageType", env.messageType)
                            put("contentKind", env.contentKind)
                            put("ciphertextB64", env.ciphertextB64)
                            if (env.replyToId != null) put("replyToId", env.replyToId)
                            put("isViewOnce", env.isViewOnce)
                            put("serverTsEpochMs", env.serverTsEpochMs)
                            put("requestStatus", result.requestStatus)
                        }.toString()
                        chatHub.sendToDevice(recipientId, env.recipientDeviceId, push)
                        if (!result.isPendingRequestForRecipient) {
                            pushDispatcher?.dispatchChatEnvelopeAsync(env)
                        }
                    }
                    if (result.isPendingRequestForRecipient) {
                        val reqEvt = buildJsonObject {
                            put("event", "message_request")
                            put("conversationId", result.conversationId.toString())
                            put("pendingRequestCount", chatDb.getPendingRequestCount(recipientId))
                        }.toString()
                        chatHub.sendToUser(recipientId, reqEvt)
                    }
                    call.respond(HttpStatusCode.OK, SendMessagesResponse(result.conversationId.toString(), wireList))
                }
            }
        }

        get("/{conversationId}/messages") {
            val (userId, deviceId) = authAndDevice(call) ?: return@get
            if (!rateLimit(call, "CHAT_HISTORY_USER", userId.toString(), 60L, 60)) return@get
            val convId = runCatching { UUID.fromString(call.parameters["conversationId"]) }.getOrNull() ?: run {
                call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_CONVERSATION", "Invalid chat."))
                return@get
            }
            val before = call.request.queryParameters["before"]?.toLongOrNull()
            val limit = (call.request.queryParameters["limit"]?.toIntOrNull() ?: 40).coerceIn(1, 100)
            val rows = chatDb.listMessages(userId, deviceId, convId, before, limit + 1)
            val hasMore = rows.size > limit
            val trimmed = if (hasMore) rows.take(limit) else rows
            call.respond(HttpStatusCode.OK, MessagesPageResponse(trimmed.map { it.toWireDto() }, hasMore))
        }

        post("/{conversationId}/read") {
            val (userId, _) = authAndDevice(call) ?: return@post
            val convId = runCatching { UUID.fromString(call.parameters["conversationId"]) }.getOrNull() ?: return@post call.respond(HttpStatusCode.BadRequest)
            val body = call.receive<MarkReadRequest>()
            val outcome = chatDb.markConversationRead(userId, convId, body.readUpToEpochMs)
            if (outcome.allowedToNotifyPeer && outcome.peerUserId != null) {
                val evt = buildJsonObject {
                    put("event", "read_receipt")
                    put("conversationId", convId.toString())
                    put("readerId", userId.toString())
                    put("readUpToEpochMs", body.readUpToEpochMs)
                }.toString()
                chatHub.sendToUser(outcome.peerUserId, evt)
            }
            call.respond(HttpStatusCode.NoContent)
        }

        post("/{conversationId}/delivered") {
            val (userId, _) = authAndDevice(call) ?: return@post
            val convId = runCatching { UUID.fromString(call.parameters["conversationId"]) }.getOrNull() ?: return@post call.respond(HttpStatusCode.BadRequest)
            val body = call.receive<MarkDeliveredRequest>()
            val outcome = chatDb.markConversationDelivered(userId, convId, body.deliveredUpToEpochMs)
            if (outcome.allowedToNotifyPeer && outcome.peerUserId != null) {
                val evt = buildJsonObject {
                    put("event", "delivery_receipt")
                    put("conversationId", convId.toString())
                    put("recipientId", userId.toString())
                    put("deliveredUpToEpochMs", body.deliveredUpToEpochMs)
                }.toString()
                chatHub.sendToUser(outcome.peerUserId, evt)
            }
            call.respond(HttpStatusCode.NoContent)
        }

        put("/{conversationId}/settings") {
            val (userId, _) = authAndDevice(call) ?: return@put
            val convId = runCatching { UUID.fromString(call.parameters["conversationId"]) }.getOrNull() ?: return@put call.respond(HttpStatusCode.BadRequest)
            val body = call.receive<UpdateConversationSettingsRequest>()
            val ok = chatDb.updateConversationSettings(userId, convId, body.isMuted, body.disappearingTtlSec)
            if (ok) call.respond(HttpStatusCode.NoContent) else call.respond(HttpStatusCode.NotFound)
        }

        get("/messages/{messageId}") {
            val (userId, deviceId) = authAndDevice(call) ?: return@get
            if (!rateLimit(call, "CHAT_ENVELOPE_USER", userId.toString(), 60L, 120)) return@get
            val msgId = runCatching { UUID.fromString(call.parameters["messageId"]) }.getOrNull() ?: run {
                call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_MESSAGE", "Invalid message."))
                return@get
            }
            val env = chatDb.getMessageEnvelope(userId, deviceId, msgId) ?: run {
                call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "Message unavailable."))
                return@get
            }
            call.respond(HttpStatusCode.OK, env.toWireDto())
        }

        post("/messages/{messageId}/view-once-consumed") {
            val (userId, _) = authAndDevice(call) ?: return@post
            val msgId = runCatching { UUID.fromString(call.parameters["messageId"]) }.getOrNull() ?: return@post call.respond(HttpStatusCode.BadRequest)
            val senderId = chatDb.consumeViewOnce(userId, msgId)
            if (senderId != null) {
                val evt = buildJsonObject {
                    put("event", "view_once_consumed")
                    put("messageId", msgId.toString())
                }.toString()
                chatHub.sendToUser(senderId, evt)
            }
            call.respond(HttpStatusCode.NoContent)
        }
    }

    route("/v1/chat-backups") {
        put("/pin") {
            val (userId, _) = authAndDevice(call) ?: return@put
            if (!rateLimit(call, "CHAT_PIN_USER", userId.toString(), 60L, 10)) return@put
            val body = call.receive<PinBackupWireDto>()
            if (body.ciphertextB64.isBlank() || body.ciphertextB64.length > 5_000_000 || body.saltB64.length !in 16..128) {
                call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_BACKUP", "Invalid backup."))
                return@put
            }
            chatDb.upsertPinBackup(userId, body.saltB64, body.iterations, body.nonceB64, body.ciphertextB64, body.version)
            call.respond(HttpStatusCode.NoContent)
        }

        get("/pin") {
            val (userId, _) = authAndDevice(call) ?: return@get
            if (!rateLimit(call, "CHAT_PIN_USER", userId.toString(), 60L, 15)) return@get
            val backup = chatDb.getPinBackup(userId) ?: run {
                call.respond(HttpStatusCode.NotFound, ApiErrorResponse("NOT_FOUND", "No backup found."))
                return@get
            }
            call.respond(
                HttpStatusCode.OK,
                PinBackupWireDto(
                    saltB64 = backup.saltB64,
                    iterations = backup.iterations,
                    nonceB64 = backup.nonceB64,
                    ciphertextB64 = backup.ciphertextB64,
                    version = backup.version,
                    updatedAtEpochMs = backup.updatedAtEpochMs
                )
            )
        }

        delete("/pin") {
            val (userId, _) = authAndDevice(call) ?: return@delete
            chatDb.deletePinBackup(userId)
            call.respond(HttpStatusCode.NoContent)
        }
    }

    route("/v1/device-link") {
        post("/session") {
            val (userId, _) = authAndDevice(call) ?: return@post
            if (!rateLimit(call, "CHAT_LINK_USER", userId.toString(), 60L, 10)) return@post
            val body = call.receive<DeviceLinkCreateRequest>()
            if (body.newDeviceEphemeralPub.length !in 32..512) {
                call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_KEY", "Invalid key."))
                return@post
            }
            val tokenBytes = ByteArray(24).also { chatRandom.nextBytes(it) }
            val sessionToken = Base64.getUrlEncoder().withoutPadding().encodeToString(tokenBytes)
            val created = chatDb.createDeviceLinkSession(userId, sessionToken, body.newDeviceEphemeralPub)
            call.respond(HttpStatusCode.Created, DeviceLinkCreateResponse(created.sessionToken, created.expiresAtEpochMs))
        }

        post("/approve") {
            val (userId, _) = authAndDevice(call) ?: return@post
            if (!rateLimit(call, "CHAT_LINK_USER", userId.toString(), 60L, 10)) return@post
            val body = call.receive<DeviceLinkApproveRequest>()
            val ok = chatDb.approveDeviceLinkSession(
                userId = userId,
                sessionToken = body.sessionToken,
                primaryEphemeralPub = body.primaryEphemeralPub,
                transferNonceB64 = body.transferNonceB64,
                encryptedTransferBlobB64 = body.encryptedTransferBlobB64
            )
            if (ok) call.respond(HttpStatusCode.NoContent) else call.respond(HttpStatusCode.NotFound, ApiErrorResponse("EXPIRED", "QR expired."))
        }

        get("/session/{token}") {
            val (userId, _) = authAndDevice(call) ?: return@get
            val token = call.parameters["token"]?.trim().orEmpty()
            val session = chatDb.pollAndConsumeDeviceLinkSession(userId, token) ?: run {
                call.respond(HttpStatusCode.NotFound, ApiErrorResponse("EXPIRED", "QR expired."))
                return@get
            }
            call.respond(
                HttpStatusCode.OK,
                DeviceLinkStatusResponse(
                    status = session.status,
                    primaryEphemeralPub = session.primaryEphemeralPub,
                    transferNonceB64 = session.transferNonceB64,
                    encryptedTransferBlobB64 = session.encryptedTransferBlobB64
                )
            )
        }
    }

    webSocket("/v1/ws/chat") {
        val header = call.request.header(HttpHeaders.Authorization)?.trim().orEmpty()
        val token = header.removePrefix("Bearer ").trim()
        val claims = if (header.startsWith("Bearer ")) jwtService.verifyAccessClaims(token) else null
        val deviceId = call.request.header("X-Device-Id")?.trim().orEmpty()
        if (claims == null || deviceId.length < 16) {
            close(CloseReason(CloseReason.Codes.VIOLATED_POLICY, "Unauthorized"))
            return@webSocket
        }
        val userId = claims.userId
        val socketId = chatHub.register(userId, deviceId, this)
        try {
            send(Frame.Text("""{"event":"connected","ok":true}"""))
            for (frame in incoming) {
                if (frame is Frame.Text) {
                    val text = frame.readText()
                    runCatching {
                        val obj = chatJson.parseToJsonElement(text).jsonObject
                        when (obj["type"]?.jsonPrimitive?.content) {
                            "typing" -> {
                                val targetId = UUID.fromString(obj["recipientUserId"]?.jsonPrimitive?.content.orEmpty())
                                val isTyping = obj["isTyping"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: true
                                if (chatDb.canForwardTyping(userId, targetId)) {
                                    val payload = buildJsonObject {
                                        put("event", "typing")
                                        put("senderId", userId.toString())
                                        put("isTyping", isTyping)
                                    }.toString()
                                    chatHub.sendToUser(targetId, payload)
                                }
                            }
                            "ping" -> send(Frame.Text("""{"event":"pong"}"""))
                        }
                    }
                }
            }
        } finally {
            chatHub.unregister(userId, socketId)
        }
    }
}

private fun ChatMessageEnvelopeRecord.toWireDto() = ChatMessageWireDto(
    id = id.toString(),
    conversationId = conversationId.toString(),
    clientMessageId = clientMessageId,
    senderId = senderId.toString(),
    senderDeviceId = senderDeviceId,
    recipientId = recipientId.toString(),
    recipientDeviceId = recipientDeviceId,
    messageType = messageType,
    contentKind = contentKind,
    ciphertextB64 = ciphertextB64,
    replyToId = replyToId,
    isViewOnce = isViewOnce,
    viewOnceConsumed = viewOnceConsumed,
    expiresAtEpochMs = expiresAtEpochMs,
    serverTsEpochMs = serverTsEpochMs
)

private fun ChatPrivacyRecord.toWireDto() = ChatPrivacyWireDto(
    readReceipts = readReceipts,
    deliveryStatus = deliveryStatus,
    typingIndicators = typingIndicators,
    whoCanScreenshot = whoCanScreenshot,
    whoCanShareChats = whoCanShareChats,
    whoCanSaveMedia = whoCanSaveMedia,
    whoCanCopyMessage = whoCanCopyMessage,
    onlineIndicators = onlineIndicators,
    lastSeen = lastSeen,
    whoCanMessage = whoCanMessage
)

private fun EffectiveChatPrivacyRecord.toWireDto() = EffectiveChatPrivacyWireDto(
    showReadReceipts = showReadReceipts,
    showDeliveryStatus = showDeliveryStatus,
    showTyping = showTyping,
    canScreenshot = canScreenshot,
    canShareChats = canShareChats,
    canSaveMedia = canSaveMedia,
    canCopyMessage = canCopyMessage,
    showOnline = showOnline,
    showLastSeen = showLastSeen
)

private fun ChatConversationSummaryRecord.toSummaryWireDto(
    chatHub: ChatWebSocketHub,
    publicBaseUrl: String,
    avatarUrlSigner: AvatarUrlSigner
): ConversationSummaryWireDto {
    val signed = peerAvatarKey?.let { avatarUrlSigner.signAvatarUrl(publicBaseUrl, it)?.url }
    return ConversationSummaryWireDto(
        conversationId = conversationId.toString(),
        peerUserId = peerUserId.toString(),
        peerDisplayName = peerDisplayName,
        peerUsername = peerUsername,
        peerAvatarUrl = signed,
        peerNickname = peerNickname,
        peerOnline = effectivePrivacy.showOnline && chatHub.isUserOnline(peerUserId),
        peerLastActiveAtEpochMs = if (effectivePrivacy.showLastSeen) peerLastActiveAtEpochMs else 0L,
        isBlockedByViewer = isBlockedByViewer,
        isBlockedByPeer = isBlockedByPeer,
        isMuted = isMuted,
        disappearingTtlSec = disappearingTtlSec,
        unreadCount = unreadCount,
        lastMessageId = lastMessageId?.toString(),
        lastMessageAtEpochMs = lastMessageAtEpochMs,
        lastMessageContentKind = lastMessageContentKind,
        lastMessageIsViewOnce = lastMessageIsViewOnce,
        lastMessageSenderId = lastMessageSenderId?.toString(),
        requestStatus = requestStatus,
        requestedById = requestedById?.toString(),
        peerLastReadAtEpochMs = if (effectivePrivacy.showReadReceipts) peerLastReadAtEpochMs else 0L,
        peerLastDeliveredAtEpochMs = if (effectivePrivacy.showDeliveryStatus) peerLastDeliveredAtEpochMs else 0L,
        effectivePrivacy = effectivePrivacy.toWireDto()
    )
}
