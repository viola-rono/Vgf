package com.telefam.forrum.data.chat

import android.content.Context
import android.os.Build
import com.telefam.forrum.data.security.SecureSessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Base64
import java.util.UUID

enum class ChatSendOutcome {
    SENT,
    QUEUE_OFFLINE,
    FAIL_PERMANENT
}

object ChatSendPolicy {
    const val MAX_TRANSIENT_ATTEMPTS = 3

    fun classifyHttpStatus(httpCode: Int, attempt: Int): ChatSendOutcome {
        return when (httpCode) {
            429, 502, 503, 504 -> {
                if (attempt < MAX_TRANSIENT_ATTEMPTS) ChatSendOutcome.QUEUE_OFFLINE
                else ChatSendOutcome.FAIL_PERMANENT
            }
            else -> ChatSendOutcome.FAIL_PERMANENT
        }
    }

    fun classifyMissingRecipientKeys(attempt: Int): ChatSendOutcome {
        return if (attempt < 2) ChatSendOutcome.QUEUE_OFFLINE else ChatSendOutcome.FAIL_PERMANENT
    }
}

/**
 * Coordinates offline-first E2EE chats:
 * - Real libsignal PQXDH encryption/decryption
 * - Room cache of decrypted messages (instant offline reads, zero spinner flash)
 * - Persistent offline outbox + WorkManager background retry
 * - Klipdrop GIFs/Stickers/Clips catalog
 * - Encrypted PIN backup & recovery
 * - QR Linked Devices ephemeral ECDH transfer
 */
class ChatRepository(
    private val context: Context,
    private val chatApi: TelefamChatApi,
    private val db: TelefamChatDatabase,
    private val signal: SignalProtocolManager,
    private val sessionStore: SecureSessionStore,
    wsBaseUrl: String
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    val klipdrop = KlipdropRepository(db.klipdropDao())
    val voiceController = VoiceAudioController(context)

    val wsClient = ChatWebSocketClient(
        baseUrl = wsBaseUrl,
        tokenProvider = { sessionStore.currentSession()?.accessToken },
        deviceIdProvider = { sessionStore.getOrCreateDeviceId() },
        scope = scope
    )

    val realtimeEvents: SharedFlow<ChatRealtimeEvent> = wsClient.events

    private val _typingPeerIds = MutableStateFlow<Set<String>>(emptySet())
    val typingPeerIds: StateFlow<Set<String>> = _typingPeerIds.asStateFlow()

    private val _pendingRequestCount = MutableStateFlow(0)
    val pendingRequestCount: StateFlow<Int> = _pendingRequestCount.asStateFlow()

    @Volatile
    private var keysRegisteredForUserId: String? = null

    init {
        scope.launch {
            wsClient.events.collect { event ->
                val ownerId = sessionStore.currentSession()?.userId ?: return@collect
                when (event) {
                    is ChatRealtimeEvent.IncomingEnvelope -> {
                        val stored = handleIncomingEnvelope(
                            ownerId = ownerId,
                            conversationId = event.conversationId,
                            serverId = event.messageId,
                            clientMessageId = event.clientMessageId,
                            senderId = event.senderId,
                            senderDeviceId = event.senderDeviceId,
                            messageType = event.messageType,
                            contentKind = event.contentKind,
                            ciphertextB64 = event.ciphertextB64,
                            replyToId = event.replyToId,
                            isViewOnce = event.isViewOnce,
                            viewOnceConsumed = false,
                            expiresAtEpochMs = null,
                            serverTsEpochMs = event.serverTsEpochMs
                        )
                        if (stored != null && !stored.isOutgoing && !event.conversationId.startsWith("local_")) {
                            runCatching {
                                chatApi.markDelivered(event.conversationId, MarkDeliveredWireRequest(event.serverTsEpochMs))
                            }
                        }
                    }
                    is ChatRealtimeEvent.Typing -> {
                        _typingPeerIds.value = if (event.isTyping) {
                            _typingPeerIds.value + event.senderId
                        } else {
                            _typingPeerIds.value - event.senderId
                        }
                    }
                    is ChatRealtimeEvent.ViewOnceConsumed -> {
                        db.messageDao().shredViewOnce(event.messageId)
                    }
                    is ChatRealtimeEvent.MessageRequest -> {
                        _pendingRequestCount.value = event.pendingRequestCount.coerceAtLeast(0)
                        refreshMessageRequests(ownerId)
                    }
                    is ChatRealtimeEvent.MessageRequestResolved -> {
                        _pendingRequestCount.value = event.pendingRequestCount.coerceAtLeast(0)
                        when (event.action) {
                            "accepted" -> db.conversationDao().updateRequestStatus(ownerId, event.conversationId, "ACCEPTED")
                            "deleted", "blocked" -> db.conversationDao().deleteById(ownerId, event.conversationId)
                        }
                    }
                    is ChatRealtimeEvent.RequestAccepted -> {
                        db.conversationDao().updateRequestStatus(ownerId, event.conversationId, "ACCEPTED")
                        refreshConversations(ownerId)
                    }
                    is ChatRealtimeEvent.ReadReceipt -> {
                        if (event.readerId != ownerId && event.readUpToEpochMs > 0L) {
                            db.conversationDao().updatePeerReadTs(ownerId, event.conversationId, event.readUpToEpochMs)
                        }
                    }
                    is ChatRealtimeEvent.DeliveryReceipt -> {
                        if (event.recipientId != ownerId && event.deliveredUpToEpochMs > 0L) {
                            db.conversationDao().updatePeerDeliveredTs(ownerId, event.conversationId, event.deliveredUpToEpochMs)
                        }
                    }
                    ChatRealtimeEvent.Connected -> {
                        flushOutboxBlocking(ownerId)
                        refreshPendingRequestCount()
                    }
                }
            }
        }
    }

    fun observeConversations(ownerUserId: String): Flow<List<ChatConversationEntity>> =
        db.conversationDao().observeAll(ownerUserId)

    fun observeIncomingRequests(ownerUserId: String): Flow<List<ChatConversationEntity>> =
        db.conversationDao().observeIncomingRequests(ownerUserId)

    fun observeTotalUnread(ownerUserId: String): Flow<Int> =
        db.conversationDao().observeTotalUnread(ownerUserId)

    fun observeMessages(ownerUserId: String, conversationId: String): Flow<List<ChatMessageEntity>> =
        db.messageDao().observeMessages(ownerUserId, conversationId)

    suspend fun ensureDeviceKeysUploaded(ownerUserId: String) = withContext(Dispatchers.IO) {
        if (keysRegisteredForUserId == ownerUserId) return@withContext
        val deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".trim().take(60)
        val payload = signal.buildRegistrationPayload(ownerUserId, deviceName)
        runCatching {
            val resp = chatApi.registerDeviceKeys(payload)
            if (resp.isSuccessful) {
                keysRegisteredForUserId = ownerUserId
            }
        }
    }

    suspend fun refreshConversations(ownerUserId: String): Result<Unit> = withContext(Dispatchers.IO) {
        ensureDeviceKeysUploaded(ownerUserId)
        db.messageDao().pruneExpired(System.currentTimeMillis())
        runCatching {
            val resp = chatApi.listConversations()
            if (!resp.isSuccessful) error("HTTP ${resp.code()}")
            val body = resp.body()
            if (body != null) {
                _pendingRequestCount.value = body.pendingRequestCount.coerceAtLeast(0)
            }
            val items = body?.items.orEmpty()
            val mapped = items.map { dto ->
                val existing = db.conversationDao().getById(ownerUserId, dto.conversationId)
                dto.toEntity(ownerUserId, existing)
            }
            db.conversationDao().upsertAll(mapped)
        }
    }

    suspend fun refreshPendingRequestCount() = withContext(Dispatchers.IO) {
        runCatching {
            val resp = chatApi.getPendingRequestCount()
            if (resp.isSuccessful) {
                resp.body()?.let { _pendingRequestCount.value = it.count.coerceAtLeast(0) }
            }
        }
    }

    suspend fun refreshMessageRequests(ownerUserId: String): Result<List<ChatConversationEntity>> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = chatApi.listMessageRequests()
            if (!resp.isSuccessful) error("HTTP ${resp.code()}")
            val body = resp.body()
            if (body != null) {
                _pendingRequestCount.value = body.pendingRequestCount.coerceAtLeast(0)
            }
            val items = body?.items.orEmpty()
            val mapped = items.map { dto ->
                val existing = db.conversationDao().getById(ownerUserId, dto.conversationId)
                dto.toEntity(ownerUserId, existing)
            }
            if (mapped.isNotEmpty()) db.conversationDao().upsertAll(mapped)
            mapped
        }
    }

    suspend fun acceptMessageRequest(ownerUserId: String, conversationId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = chatApi.acceptMessageRequest(conversationId)
            if (!resp.isSuccessful) error("HTTP ${resp.code()}")
            resp.body()?.let { _pendingRequestCount.value = it.count.coerceAtLeast(0) }
            db.conversationDao().updateRequestStatus(ownerUserId, conversationId, "ACCEPTED")
            refreshConversations(ownerUserId)
            Unit
        }
    }

    suspend fun deleteMessageRequest(ownerUserId: String, conversationId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = chatApi.deleteMessageRequest(conversationId)
            if (!resp.isSuccessful) error("HTTP ${resp.code()}")
            resp.body()?.let { _pendingRequestCount.value = it.count.coerceAtLeast(0) }
            db.conversationDao().deleteById(ownerUserId, conversationId)
        }
    }

    suspend fun blockMessageRequest(ownerUserId: String, conversationId: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = chatApi.blockMessageRequest(conversationId)
            if (!resp.isSuccessful) error("HTTP ${resp.code()}")
            resp.body()?.let { _pendingRequestCount.value = it.count.coerceAtLeast(0) }
            db.conversationDao().deleteById(ownerUserId, conversationId)
        }
    }

    suspend fun fetchPrivacySettings(): Result<ChatPrivacySettings> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = chatApi.getPrivacy()
            if (!resp.isSuccessful) error("HTTP ${resp.code()}")
            val dto = resp.body() ?: error("Empty response")
            dto.toDomain()
        }
    }

    suspend fun updatePrivacySettings(settings: ChatPrivacySettings): Result<ChatPrivacySettings> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = chatApi.updatePrivacy(settings.toWireDto())
            if (!resp.isSuccessful) error("HTTP ${resp.code()}")
            (resp.body() ?: error("Empty response")).toDomain()
        }
    }

    private fun ConversationSummaryWireDto.toEntity(
        ownerUserId: String,
        existing: ChatConversationEntity?
    ): ChatConversationEntity {
        val defaultPreview = when {
            lastMessageIsViewOnce -> "View once voice"
            lastMessageContentKind == "gif" -> "GIF"
            lastMessageContentKind == "sticker" -> "Sticker"
            lastMessageContentKind == "clip" -> "Clip"
            lastMessageContentKind == "voice" -> "Voice message"
            else -> existing?.lastMessagePreview.orEmpty()
        }
        return ChatConversationEntity(
            conversationId = conversationId,
            ownerUserId = ownerUserId,
            peerUserId = peerUserId,
            peerDisplayName = peerDisplayName,
            peerUsername = peerUsername,
            peerAvatarUrl = if (isBlockedByViewer || isBlockedByPeer) null else peerAvatarUrl,
            peerNickname = peerNickname,
            peerOnline = effectivePrivacy.showOnline && peerOnline,
            peerLastActiveAtEpochMs = if (effectivePrivacy.showLastSeen) peerLastActiveAtEpochMs else 0L,
            isBlockedByViewer = isBlockedByViewer,
            isBlockedByPeer = isBlockedByPeer,
            isMuted = isMuted,
            disappearingTtlSec = disappearingTtlSec,
            unreadCount = unreadCount,
            lastMessagePreview = existing?.lastMessagePreview?.takeIf { it.isNotBlank() && lastMessageContentKind == "text" } ?: defaultPreview,
            lastMessageKind = lastMessageContentKind ?: "text",
            lastMessageIsViewOnce = lastMessageIsViewOnce,
            lastMessageIsOutgoing = lastMessageSenderId == ownerUserId,
            lastMessageStatus = existing?.lastMessageStatus ?: MessageDeliveryState.SENT.wireValue,
            lastMessageTsEpochMs = lastMessageAtEpochMs ?: existing?.lastMessageTsEpochMs ?: 0L,
            requestStatus = requestStatus,
            requestedById = requestedById,
            peerLastReadAtEpochMs = if (effectivePrivacy.showReadReceipts) peerLastReadAtEpochMs else 0L,
            peerLastDeliveredAtEpochMs = if (effectivePrivacy.showDeliveryStatus) peerLastDeliveredAtEpochMs else 0L,
            showReadReceipts = effectivePrivacy.showReadReceipts,
            showDeliveryStatus = effectivePrivacy.showDeliveryStatus,
            showTyping = effectivePrivacy.showTyping,
            canScreenshot = effectivePrivacy.canScreenshot,
            canShareChats = effectivePrivacy.canShareChats,
            canSaveMedia = effectivePrivacy.canSaveMedia,
            canCopyMessage = effectivePrivacy.canCopyMessage,
            showOnline = effectivePrivacy.showOnline,
            showLastSeen = effectivePrivacy.showLastSeen
        )
    }

    private fun ChatPrivacyWireDto.toDomain() = ChatPrivacySettings(
        readReceipts = ChatPrivacyToggle.fromWire(readReceipts),
        deliveryStatus = ChatPrivacyToggle.fromWire(deliveryStatus),
        typingIndicators = ChatPrivacyToggle.fromWire(typingIndicators),
        whoCanScreenshot = ChatPrivacyToggle.fromWire(whoCanScreenshot),
        whoCanShareChats = ChatPrivacyToggle.fromWire(whoCanShareChats),
        whoCanSaveMedia = ChatPrivacyToggle.fromWire(whoCanSaveMedia),
        whoCanCopyMessage = ChatPrivacyToggle.fromWire(whoCanCopyMessage),
        onlineIndicators = ChatPrivacyToggle.fromWire(onlineIndicators),
        lastSeen = ChatPrivacyToggle.fromWire(lastSeen),
        whoCanMessage = WhoCanMessageOption.fromWire(whoCanMessage)
    )

    private fun ChatPrivacySettings.toWireDto() = ChatPrivacyWireDto(
        readReceipts = readReceipts.wireValue,
        deliveryStatus = deliveryStatus.wireValue,
        typingIndicators = typingIndicators.wireValue,
        whoCanScreenshot = whoCanScreenshot.wireValue,
        whoCanShareChats = whoCanShareChats.wireValue,
        whoCanSaveMedia = whoCanSaveMedia.wireValue,
        whoCanCopyMessage = whoCanCopyMessage.wireValue,
        onlineIndicators = onlineIndicators.wireValue,
        lastSeen = lastSeen.wireValue,
        whoCanMessage = whoCanMessage.wireValue
    )

    suspend fun openOrCreateConversation(
        ownerUserId: String,
        peerUserId: String,
        peerDisplayName: String,
        peerUsername: String,
        peerAvatarUrl: String?,
        peerNickname: String?,
        isBlockedByViewer: Boolean,
        isBlockedByPeer: Boolean
    ): ChatConversationEntity = withContext(Dispatchers.IO) {
        val local = db.conversationDao().getByPeerId(ownerUserId, peerUserId)
        val serverId = runCatching {
            val resp = chatApi.ensureConversation(EnsureConversationWireRequest(peerUserId))
            if (resp.isSuccessful) resp.body()?.conversationId else null
        }.getOrNull()

        val convId = serverId ?: local?.conversationId ?: "local_${peerUserId}"
        val entity = ChatConversationEntity(
            conversationId = convId,
            ownerUserId = ownerUserId,
            peerUserId = peerUserId,
            peerDisplayName = peerDisplayName.ifBlank { local?.peerDisplayName.orEmpty() },
            peerUsername = peerUsername.ifBlank { local?.peerUsername.orEmpty() },
            peerAvatarUrl = if (isBlockedByViewer || isBlockedByPeer) null else (peerAvatarUrl ?: local?.peerAvatarUrl),
            peerNickname = peerNickname ?: local?.peerNickname,
            peerOnline = local?.peerOnline ?: false,
            peerLastActiveAtEpochMs = local?.peerLastActiveAtEpochMs ?: 0L,
            isBlockedByViewer = isBlockedByViewer,
            isBlockedByPeer = isBlockedByPeer,
            isMuted = local?.isMuted ?: false,
            disappearingTtlSec = local?.disappearingTtlSec ?: 0,
            unreadCount = 0,
            lastMessagePreview = local?.lastMessagePreview.orEmpty(),
            lastMessageKind = local?.lastMessageKind ?: "text",
            lastMessageIsViewOnce = local?.lastMessageIsViewOnce ?: false,
            lastMessageIsOutgoing = local?.lastMessageIsOutgoing ?: false,
            lastMessageStatus = local?.lastMessageStatus ?: MessageDeliveryState.SENT.wireValue,
            lastMessageTsEpochMs = local?.lastMessageTsEpochMs ?: 0L
        )
        db.conversationDao().upsert(entity)
        entity
    }

    suspend fun syncMessagesPage(
        ownerUserId: String,
        conversationId: String,
        beforeEpochMs: Long? = null,
        limit: Int = 40
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        if (conversationId.startsWith("local_")) return@withContext Result.success(false)
        runCatching {
            val resp = chatApi.listMessages(conversationId, beforeEpochMs, limit)
            if (!resp.isSuccessful) error("HTTP ${resp.code()}")
            val body = resp.body() ?: return@runCatching false
            for (env in body.items) {
                handleIncomingEnvelope(
                    ownerId = ownerUserId,
                    conversationId = env.conversationId,
                    serverId = env.id,
                    clientMessageId = env.clientMessageId,
                    senderId = env.senderId,
                    senderDeviceId = env.senderDeviceId,
                    messageType = env.messageType,
                    contentKind = env.contentKind,
                    ciphertextB64 = env.ciphertextB64,
                    replyToId = env.replyToId,
                    isViewOnce = env.isViewOnce,
                    viewOnceConsumed = env.viewOnceConsumed,
                    expiresAtEpochMs = env.expiresAtEpochMs,
                    serverTsEpochMs = env.serverTsEpochMs
                )
            }
            body.hasMore
        }
    }

    suspend fun markConversationRead(ownerUserId: String, conversationId: String) = withContext(Dispatchers.IO) {
        db.conversationDao().clearUnread(ownerUserId, conversationId)
        if (!conversationId.startsWith("local_")) {
            runCatching {
                chatApi.markRead(conversationId, MarkReadWireRequest(System.currentTimeMillis()))
            }
        }
    }

    suspend fun sendMessageOfflineFirst(
        ownerUserId: String,
        conversation: ChatConversationEntity,
        kind: MessageContentKind,
        text: String = "",
        mediaUrl: String? = null,
        localMediaPath: String? = null,
        durationMs: Long = 0L,
        replyToId: String? = null,
        replyPreview: String? = null,
        isViewOnce: Boolean = false
    ): ChatMessageEntity = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val clientMessageId = UUID.randomUUID().toString()
        val expiresAt = if (conversation.disappearingTtlSec > 0) {
            now + conversation.disappearingTtlSec * 1000L
        } else null

        val voiceB64 = if (!localMediaPath.isNullOrBlank()) {
            runCatching {
                val f = File(localMediaPath)
                if (f.exists() && f.length() <= 1_400_000L) Base64.getEncoder().encodeToString(f.readBytes()) else null
            }.getOrNull()
        } else null

        val payloadJson = JSONObject()
            .put("kind", kind.wireValue)
            .put("text", text)
            .put("mediaUrl", mediaUrl ?: JSONObject.NULL)
            .put("durationMs", durationMs)
            .put("voiceB64", voiceB64 ?: JSONObject.NULL)
            .put("replyPreview", replyPreview ?: JSONObject.NULL)
            .toString()

        val msgEntity = ChatMessageEntity(
            clientMessageId = clientMessageId,
            serverMessageId = null,
            conversationId = conversation.conversationId,
            ownerUserId = ownerUserId,
            senderId = ownerUserId,
            isOutgoing = true,
            contentKind = kind.wireValue,
            bodyText = text,
            mediaUrl = mediaUrl,
            localMediaPath = localMediaPath,
            durationMs = durationMs,
            replyToId = replyToId,
            replyPreview = replyPreview,
            isViewOnce = isViewOnce,
            viewOnceConsumed = false,
            deliveryState = MessageDeliveryState.PENDING_OFFLINE.wireValue,
            expiresAtEpochMs = expiresAt,
            timestampEpochMs = now
        )
        db.messageDao().upsert(msgEntity)
        db.conversationDao().upsert(
            conversation.copy(
                lastMessagePreview = when {
                    isViewOnce -> "View once voice"
                    kind == MessageContentKind.GIF -> "GIF"
                    kind == MessageContentKind.STICKER -> "Sticker"
                    kind == MessageContentKind.CLIP -> "Clip"
                    kind == MessageContentKind.VOICE -> "Voice message"
                    else -> text
                },
                lastMessageKind = kind.wireValue,
                lastMessageIsViewOnce = isViewOnce,
                lastMessageIsOutgoing = true,
                lastMessageStatus = MessageDeliveryState.PENDING_OFFLINE.wireValue,
                lastMessageTsEpochMs = now
            )
        )
        db.outboxDao().enqueue(
            ChatOutboxEntity(
                clientMessageId = clientMessageId,
                ownerUserId = ownerUserId,
                conversationId = conversation.conversationId,
                recipientUserId = conversation.peerUserId,
                contentKind = kind.wireValue,
                plaintextJson = payloadJson,
                localMediaPath = localMediaPath,
                replyToId = replyToId,
                isViewOnce = isViewOnce,
                attempts = 0,
                createdAtEpochMs = now
            )
        )

        val remaining = flushOutboxBlocking(ownerUserId)
        if (remaining > 0) {
            ChatOutboxWorker.enqueue(context, ownerUserId)
        }
        db.messageDao().getByClientId(clientMessageId) ?: msgEntity
    }

    suspend fun retryMessage(ownerUserId: String, clientMessageId: String): ChatMessageEntity? = withContext(Dispatchers.IO) {
        val msg = db.messageDao().getByClientId(clientMessageId) ?: return@withContext null
        if (msg.ownerUserId != ownerUserId || !msg.isOutgoing) return@withContext null
        val conv = db.conversationDao().getById(ownerUserId, msg.conversationId) ?: return@withContext null
        val payloadJson = JSONObject().apply {
            put("kind", msg.contentKind)
            put("text", msg.bodyText)
            if (!msg.mediaUrl.isNullOrBlank()) put("mediaUrl", msg.mediaUrl)
            if (msg.durationMs > 0L) put("durationMs", msg.durationMs)
            if (!msg.replyPreview.isNullOrBlank()) put("replyPreview", msg.replyPreview)
        }.toString()

        db.messageDao().updateDelivery(
            clientMessageId = clientMessageId,
            state = MessageDeliveryState.PENDING_OFFLINE.wireValue,
            serverId = null,
            serverTs = null
        )
        db.conversationDao().upsert(
            conv.copy(lastMessageStatus = MessageDeliveryState.PENDING_OFFLINE.wireValue)
        )
        db.outboxDao().enqueue(
            ChatOutboxEntity(
                clientMessageId = clientMessageId,
                ownerUserId = ownerUserId,
                conversationId = conv.conversationId,
                recipientUserId = conv.peerUserId,
                contentKind = msg.contentKind,
                plaintextJson = payloadJson,
                localMediaPath = msg.localMediaPath,
                replyToId = msg.replyToId,
                isViewOnce = msg.isViewOnce,
                attempts = 0,
                createdAtEpochMs = System.currentTimeMillis()
            )
        )
        val remaining = flushOutboxBlocking(ownerUserId)
        if (remaining > 0) {
            ChatOutboxWorker.enqueue(context, ownerUserId)
        }
        db.messageDao().getByClientId(clientMessageId)
    }

    suspend fun flushOutboxBlocking(ownerUserId: String): Int = withContext(Dispatchers.IO) {
        val pending = db.outboxDao().listPending(ownerUserId)
        if (pending.isEmpty()) return@withContext 0
        runCatching { ensureDeviceKeysUploaded(ownerUserId) }
        val localDeviceId = sessionStore.getOrCreateDeviceId()
        var pendingRetryCount = 0

        for (entry in pending) {
            val outcome = try {
                val bundleResp = chatApi.fetchPreKeyBundles(entry.recipientUserId)
                if (!bundleResp.isSuccessful) {
                    val code = bundleResp.code()
                    android.util.Log.w("TelefamChatOutbox", "prekey_failed code=$code attempt=${entry.attempts + 1}")
                    ChatSendPolicy.classifyHttpStatus(code, entry.attempts + 1)
                } else {
                    val bundles = bundleResp.body()?.devices.orEmpty()
                    if (bundles.isEmpty()) {
                        android.util.Log.w("TelefamChatOutbox", "recipient_no_device_keys attempt=${entry.attempts + 1}")
                        ChatSendPolicy.classifyMissingRecipientKeys(entry.attempts + 1)
                    } else {
                        val plainBytes = entry.plaintextJson.encodeToByteArray()
                        val envelopes = bundles.map { bundle ->
                            val (msgType, ctB64) = signal.encryptForBundle(ownerUserId, localDeviceId, bundle, plainBytes)
                            OutgoingEnvelopeWireDto(
                                clientMessageId = entry.clientMessageId,
                                recipientDeviceId = bundle.deviceId,
                                messageType = msgType,
                                contentKind = entry.contentKind,
                                ciphertextB64 = ctB64,
                                replyToId = entry.replyToId,
                                isViewOnce = entry.isViewOnce
                            )
                        }

                        val sendResp = chatApi.sendMessages(
                            SendMessagesWireRequest(
                                recipientUserId = entry.recipientUserId,
                                envelopes = envelopes
                            )
                        )
                        if (sendResp.isSuccessful) {
                            val first = sendResp.body()?.stored?.firstOrNull()
                            db.messageDao().updateDelivery(
                                clientMessageId = entry.clientMessageId,
                                state = MessageDeliveryState.SENT.wireValue,
                                serverId = first?.id,
                                serverTs = first?.serverTsEpochMs
                            )
                            db.conversationDao().getById(ownerUserId, entry.conversationId)?.let { conv ->
                                db.conversationDao().upsert(conv.copy(lastMessageStatus = MessageDeliveryState.SENT.wireValue))
                            }
                            db.outboxDao().remove(entry.clientMessageId)
                            ChatSendOutcome.SENT
                        } else {
                            val code = sendResp.code()
                            android.util.Log.w("TelefamChatOutbox", "send_failed code=$code attempt=${entry.attempts + 1}")
                            ChatSendPolicy.classifyHttpStatus(code, entry.attempts + 1)
                        }
                    }
                }
            } catch (io: java.io.IOException) {
                android.util.Log.w("TelefamChatOutbox", "network_queued type=${io::class.simpleName}")
                ChatSendOutcome.QUEUE_OFFLINE
            } catch (t: Throwable) {
                android.util.Log.w("TelefamChatOutbox", "send_exception type=${t::class.simpleName} attempt=${entry.attempts + 1}")
                ChatSendOutcome.FAIL_PERMANENT
            }

            when (outcome) {
                ChatSendOutcome.SENT -> Unit
                ChatSendOutcome.QUEUE_OFFLINE -> {
                    db.outboxDao().incrementAttempts(entry.clientMessageId)
                    pendingRetryCount++
                }
                ChatSendOutcome.FAIL_PERMANENT -> {
                    db.messageDao().updateDelivery(
                        clientMessageId = entry.clientMessageId,
                        state = MessageDeliveryState.FAILED.wireValue,
                        serverId = null,
                        serverTs = null
                    )
                    db.conversationDao().getById(ownerUserId, entry.conversationId)?.let { conv ->
                        db.conversationDao().upsert(conv.copy(lastMessageStatus = MessageDeliveryState.FAILED.wireValue))
                    }
                    db.outboxDao().remove(entry.clientMessageId)
                }
            }
        }
        pendingRetryCount
    }

    suspend fun toggleMuted(ownerUserId: String, conversationId: String, muted: Boolean) = withContext(Dispatchers.IO) {
        db.conversationDao().setMuted(ownerUserId, conversationId, muted)
        if (!conversationId.startsWith("local_")) {
            runCatching {
                chatApi.updateSettings(conversationId, UpdateConversationSettingsWireRequest(isMuted = muted))
            }
        }
    }

    suspend fun setDisappearingTtl(ownerUserId: String, conversationId: String, ttlSec: Int) = withContext(Dispatchers.IO) {
        db.conversationDao().setDisappearingTtl(ownerUserId, conversationId, ttlSec)
        if (!conversationId.startsWith("local_")) {
            runCatching {
                chatApi.updateSettings(conversationId, UpdateConversationSettingsWireRequest(disappearingTtlSec = ttlSec))
            }
        }
    }

    suspend fun setBlockedByViewerLocal(ownerUserId: String, peerUserId: String, blocked: Boolean) = withContext(Dispatchers.IO) {
        db.conversationDao().setBlockedByViewer(ownerUserId, peerUserId, blocked)
    }

    suspend fun consumeViewOnceMessage(message: ChatMessageEntity) = withContext(Dispatchers.IO) {
        voiceController.shredFile(message.localMediaPath)
        db.messageDao().shredViewOnce(message.clientMessageId)
        val serverId = message.serverMessageId
        if (!serverId.isNullOrBlank()) {
            runCatching { chatApi.markViewOnceConsumed(serverId) }
        }
    }

    suspend fun getSafetyNumber(ownerUserId: String, peerUserId: String, peerDisplayName: String): SafetyNumberInfo =
        withContext(Dispatchers.IO) {
            val peerKey = runCatching {
                chatApi.fetchPreKeyBundles(peerUserId).body()?.devices?.firstOrNull()?.identityKeyPub
            }.getOrNull()
            signal.computeSafetyNumber(ownerUserId, peerUserId, peerDisplayName, peerKey)
        }

    suspend fun savePinBackup(ownerUserId: String, pin: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val snapshot = exportHistoryJson(ownerUserId).encodeToByteArray()
            val blob = PinBackupCrypto.encrypt(pin, snapshot)
            val resp = chatApi.savePinBackup(
                PinBackupWireDto(
                    saltB64 = blob.saltB64,
                    iterations = blob.iterations,
                    nonceB64 = blob.nonceB64,
                    ciphertextB64 = blob.ciphertextB64,
                    version = 1
                )
            )
            if (!resp.isSuccessful) error("Backup failed (${resp.code()})")
        }
    }

    suspend fun checkHasPinBackup(): Boolean = withContext(Dispatchers.IO) {
        runCatching { chatApi.getPinBackup().isSuccessful }.getOrDefault(false)
    }

    suspend fun restoreFromPinBackup(ownerUserId: String, pin: String): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = chatApi.getPinBackup()
            if (!resp.isSuccessful) error("No backup found")
            val dto = resp.body() ?: error("Empty backup")
            val plaintext = PinBackupCrypto.decrypt(
                pin,
                PinBackupCrypto.EncryptedBackupBlob(dto.saltB64, dto.iterations, dto.nonceB64, dto.ciphertextB64)
            ).getOrThrow()
            importHistoryJson(ownerUserId, plaintext.decodeToString())
        }
    }

    suspend fun resetPinBackup(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = chatApi.deletePinBackup()
            if (!resp.isSuccessful && resp.code() != 404) error("Reset failed")
        }
    }

    suspend fun exportHistoryJson(ownerUserId: String): String = withContext(Dispatchers.IO) {
        val messages = db.messageDao().exportRecent(ownerUserId)
        val arr = JSONArray()
        for (m in messages) {
            arr.put(
                JSONObject()
                    .put("id", m.clientMessageId)
                    .put("convId", m.conversationId)
                    .put("senderId", m.senderId)
                    .put("out", m.isOutgoing)
                    .put("kind", m.contentKind)
                    .put("text", m.bodyText)
                    .put("mediaUrl", m.mediaUrl ?: JSONObject.NULL)
                    .put("ts", m.timestampEpochMs)
            )
        }
        JSONObject().put("messages", arr).toString()
    }

    suspend fun importHistoryJson(ownerUserId: String, rawJson: String): Int = withContext(Dispatchers.IO) {
        val obj = JSONObject(rawJson)
        val arr = obj.optJSONArray("messages") ?: return@withContext 0
        val imported = mutableListOf<ChatMessageEntity>()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            imported.add(
                ChatMessageEntity(
                    clientMessageId = m.getString("id"),
                    serverMessageId = null,
                    conversationId = m.getString("convId"),
                    ownerUserId = ownerUserId,
                    senderId = m.getString("senderId"),
                    isOutgoing = m.optBoolean("out", false),
                    contentKind = m.optString("kind", "text"),
                    bodyText = m.optString("text", ""),
                    mediaUrl = m.optString("mediaUrl").takeIf { it.isNotBlank() && it != "null" },
                    localMediaPath = null,
                    durationMs = 0L,
                    replyToId = null,
                    replyPreview = null,
                    isViewOnce = false,
                    viewOnceConsumed = false,
                    deliveryState = MessageDeliveryState.SENT.wireValue,
                    expiresAtEpochMs = null,
                    timestampEpochMs = m.optLong("ts", System.currentTimeMillis())
                )
            )
        }
        if (imported.isNotEmpty()) db.messageDao().upsertAll(imported)
        imported.size
    }

    suspend fun createLinkSession(): Result<Pair<String, java.security.KeyPair>> = withContext(Dispatchers.IO) {
        runCatching {
            val kp = QrCodeHelper.generateEphemeralKeyPair()
            val pub = QrCodeHelper.encodePublicKey(kp)
            val resp = chatApi.createDeviceLinkSession(DeviceLinkCreateWireRequest(pub))
            if (!resp.isSuccessful) error("Could not start link session")
            val token = resp.body()?.sessionToken ?: error("Missing token")
            QrCodeHelper.buildQrPayload(token, pub) to kp
        }
    }

    suspend fun approveScannedQr(ownerUserId: String, rawQr: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val (token, peerPub) = QrCodeHelper.parseQrPayload(rawQr) ?: error("Invalid QR code")
            val historyBytes = exportHistoryJson(ownerUserId).encodeToByteArray()
            val payload = QrCodeHelper.encryptForPeer(peerPub, historyBytes)
            val resp = chatApi.approveDeviceLinkSession(
                DeviceLinkApproveWireRequest(
                    sessionToken = token,
                    primaryEphemeralPub = payload.primaryPublicKeyB64,
                    transferNonceB64 = payload.nonceB64,
                    encryptedTransferBlobB64 = payload.ciphertextB64
                )
            )
            if (!resp.isSuccessful) error("QR expired")
        }
    }

    suspend fun pollLinkSession(
        ownerUserId: String,
        token: String,
        localKeyPair: java.security.KeyPair
    ): Result<Int?> = withContext(Dispatchers.IO) {
        runCatching {
            val resp = chatApi.pollDeviceLinkSession(token)
            if (!resp.isSuccessful) error("Expired")
            val body = resp.body() ?: return@runCatching null
            if (body.status != "APPROVED") return@runCatching null
            val payload = QrCodeHelper.EphemeralHandoffPayload(
                primaryPublicKeyB64 = body.primaryEphemeralPub.orEmpty(),
                nonceB64 = body.transferNonceB64.orEmpty(),
                ciphertextB64 = body.encryptedTransferBlobB64.orEmpty()
            )
            val decrypted = QrCodeHelper.decryptFromPeer(localKeyPair, payload).getOrThrow()
            importHistoryJson(ownerUserId, decrypted.decodeToString())
        }
    }

    suspend fun wipeAccountData(ownerUserId: String) = withContext(Dispatchers.IO) {
        ChatOutboxWorker.cancel(context)
        wsClient.stop()
        voiceController.stopPlayback()
        voiceController.stopRecording(discard = true)
        voiceController.shredOwnerVoiceNotes(ownerUserId)
        _typingPeerIds.value = emptySet()
        _pendingRequestCount.value = 0
        db.conversationDao().deleteForOwner(ownerUserId)
        db.messageDao().deleteForOwner(ownerUserId)
        db.outboxDao().deleteForOwner(ownerUserId)
        signal.wipeAccountKeys(ownerUserId)
        keysRegisteredForUserId = null
    }

    suspend fun processIncomingEnvelopeFromPush(
        ownerId: String,
        conversationId: String,
        serverId: String,
        clientMessageId: String,
        senderId: String,
        senderDeviceId: String,
        messageType: Int,
        contentKind: String,
        ciphertextB64: String,
        replyToId: String?,
        isViewOnce: Boolean,
        serverTsEpochMs: Long
    ): ChatMessageEntity? = withContext(Dispatchers.IO) {
        handleIncomingEnvelope(
            ownerId = ownerId,
            conversationId = conversationId,
            serverId = serverId,
            clientMessageId = clientMessageId,
            senderId = senderId,
            senderDeviceId = senderDeviceId,
            messageType = messageType,
            contentKind = contentKind,
            ciphertextB64 = ciphertextB64,
            replyToId = replyToId,
            isViewOnce = isViewOnce,
            viewOnceConsumed = false,
            expiresAtEpochMs = null,
            serverTsEpochMs = serverTsEpochMs
        )
    }

    private suspend fun handleIncomingEnvelope(
        ownerId: String,
        conversationId: String,
        serverId: String,
        clientMessageId: String,
        senderId: String,
        senderDeviceId: String,
        messageType: Int,
        contentKind: String,
        ciphertextB64: String,
        replyToId: String?,
        isViewOnce: Boolean,
        viewOnceConsumed: Boolean,
        expiresAtEpochMs: Long?,
        serverTsEpochMs: Long
    ): ChatMessageEntity? {
        db.messageDao().getByClientId(clientMessageId)?.let { return it }
        if (viewOnceConsumed) {
            db.messageDao().upsert(
                ChatMessageEntity(
                    clientMessageId = clientMessageId,
                    serverMessageId = serverId,
                    conversationId = conversationId,
                    ownerUserId = ownerId,
                    senderId = senderId,
                    isOutgoing = senderId == ownerId,
                    contentKind = contentKind,
                    bodyText = "",
                    mediaUrl = null,
                    localMediaPath = null,
                    durationMs = 0L,
                    replyToId = replyToId,
                    replyPreview = null,
                    isViewOnce = isViewOnce,
                    viewOnceConsumed = true,
                    deliveryState = MessageDeliveryState.SENT.wireValue,
                    expiresAtEpochMs = expiresAtEpochMs,
                    timestampEpochMs = serverTsEpochMs
                )
            )
            return null
        }

        val localDeviceId = sessionStore.getOrCreateDeviceId()
        val decrypted = signal.decryptEnvelope(ownerId, localDeviceId, senderId, senderDeviceId, messageType, ciphertextB64)
            .getOrNull()
            ?.decodeToString()
            ?.let { raw ->
                runCatching {
                    val obj = JSONObject(raw)
                    DecryptedPayload(
                        kind = obj.optString("kind", contentKind),
                        text = obj.optString("text", ""),
                        mediaUrl = obj.optString("mediaUrl").takeIf { it.isNotBlank() && it != "null" },
                        durationMs = obj.optLong("durationMs", 0L),
                        voiceB64 = obj.optString("voiceB64").takeIf { it.isNotBlank() && it != "null" },
                        replyPreview = obj.optString("replyPreview").takeIf { it.isNotBlank() && it != "null" }
                    )
                }.getOrNull()
            } ?: DecryptedPayload(kind = contentKind, text = "Encrypted message")

        val localVoicePath = decrypted.voiceB64?.let { b64 ->
            runCatching {
                val dir = VoiceAudioController.voiceDirFor(context, ownerId)
                val f = File(dir, "in_${clientMessageId}.m4a")
                f.writeBytes(Base64.getDecoder().decode(b64))
                f.absolutePath
            }.getOrNull()
        }

        val safeMediaUrl = decrypted.mediaUrl?.takeIf { KlipdropRepository.isAllowedMediaUrl(it) }
        val msg = ChatMessageEntity(
            clientMessageId = clientMessageId,
            serverMessageId = serverId,
            conversationId = conversationId,
            ownerUserId = ownerId,
            senderId = senderId,
            isOutgoing = senderId == ownerId,
            contentKind = decrypted.kind,
            bodyText = decrypted.text,
            mediaUrl = safeMediaUrl,
            localMediaPath = localVoicePath,
            durationMs = decrypted.durationMs,
            replyToId = replyToId,
            replyPreview = decrypted.replyPreview,
            isViewOnce = isViewOnce,
            viewOnceConsumed = false,
            deliveryState = MessageDeliveryState.SENT.wireValue,
            expiresAtEpochMs = expiresAtEpochMs,
            timestampEpochMs = serverTsEpochMs
        )
        db.messageDao().upsert(msg)

        db.conversationDao().getById(ownerId, conversationId)?.let { conv ->
            val preview = when {
                isViewOnce -> "View once voice"
                decrypted.kind == "gif" -> "GIF"
                decrypted.kind == "sticker" -> "Sticker"
                decrypted.kind == "clip" -> "Clip"
                decrypted.kind == "voice" -> "Voice message"
                else -> decrypted.text
            }
            db.conversationDao().upsert(
                conv.copy(
                    lastMessagePreview = preview,
                    lastMessageKind = decrypted.kind,
                    lastMessageIsViewOnce = isViewOnce,
                    lastMessageIsOutgoing = false,
                    lastMessageStatus = MessageDeliveryState.SENT.wireValue,
                    lastMessageTsEpochMs = serverTsEpochMs,
                    unreadCount = conv.unreadCount + 1
                )
            )
        }
        return msg
    }
}
