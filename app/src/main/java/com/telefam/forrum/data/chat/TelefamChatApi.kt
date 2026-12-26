package com.telefam.forrum.data.chat

import com.squareup.moshi.JsonClass
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path
import retrofit2.http.Query

@JsonClass(generateAdapter = true)
data class SignedPreKeyWireDto(
    val keyId: Int,
    val publicKey: String,
    val signature: String
)

@JsonClass(generateAdapter = true)
data class OneTimePreKeyWireDto(
    val keyId: Int,
    val publicKey: String
)

@JsonClass(generateAdapter = true)
data class RegisterDeviceKeysWireRequest(
    val deviceName: String,
    val platform: String = "android",
    val registrationId: Int,
    val identityKeyPub: String,
    val signedPreKey: SignedPreKeyWireDto,
    val kyberPreKey: SignedPreKeyWireDto? = null,
    val oneTimePreKeys: List<OneTimePreKeyWireDto>
)

@JsonClass(generateAdapter = true)
data class RegisterDeviceKeysWireResponse(val remainingOneTimePreKeys: Int)

@JsonClass(generateAdapter = true)
data class PreKeyBundleWireDto(
    val userId: String,
    val deviceId: String,
    val registrationId: Int,
    val identityKeyPub: String,
    val signedPreKey: SignedPreKeyWireDto,
    val kyberPreKey: SignedPreKeyWireDto? = null,
    val oneTimePreKey: OneTimePreKeyWireDto? = null
)

@JsonClass(generateAdapter = true)
data class PreKeyBundleListWireResponse(val devices: List<PreKeyBundleWireDto>)

@JsonClass(generateAdapter = true)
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
    val whoCanMessage: String = "ANYONE",
    val whoCanForward: String = "ANYONE"
)

@JsonClass(generateAdapter = true)
data class EffectiveChatPrivacyWireDto(
    val showReadReceipts: Boolean = true,
    val showDeliveryStatus: Boolean = true,
    val showTyping: Boolean = true,
    val canScreenshot: Boolean = true,
    val canShareChats: Boolean = true,
    val canSaveMedia: Boolean = true,
    val canCopyMessage: Boolean = true,
    val showOnline: Boolean = true,
    val showLastSeen: Boolean = true,
    val canForward: Boolean = true
)

@JsonClass(generateAdapter = true)
data class MessageReactionWireDto(
    val userId: String,
    val emoji: String
)

@JsonClass(generateAdapter = true)
data class PinnedMessageWireDto(
    val conversationId: String,
    val clientMessageId: String,
    val contentKind: String = "text",
    val pinnedByUserId: String? = null,
    val pinnedAtEpochMs: Long = 0L
)

@JsonClass(generateAdapter = true)
data class ForwardedFromWireDto(
    val userId: String,
    val displayName: String,
    val username: String = "",
    val avatarUrl: String? = null
)

@JsonClass(generateAdapter = true)
data class ToggleReactionWireRequest(val emoji: String)

@JsonClass(generateAdapter = true)
data class ToggleReactionWireResponse(
    val active: Boolean,
    val emoji: String,
    val reactions: List<MessageReactionWireDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class EditMessageEnvelopeWireDto(
    val recipientDeviceId: String,
    val messageType: Int,
    val ciphertextB64: String
)

@JsonClass(generateAdapter = true)
data class EditMessageWireRequest(val envelopes: List<EditMessageEnvelopeWireDto>)

@JsonClass(generateAdapter = true)
data class EditMessageWireResponse(
    val conversationId: String,
    val clientMessageId: String,
    val editedAtEpochMs: Long
)

@JsonClass(generateAdapter = true)
data class PinsListWireResponse(val items: List<PinnedMessageWireDto> = emptyList())

@JsonClass(generateAdapter = true)
data class PinLimitConflictWireResponse(
    val error: String = "PIN_LIMIT_REACHED",
    val activePins: List<PinnedMessageWireDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class UnsendMessageWireResponse(
    val conversationId: String,
    val clientMessageId: String,
    val unsentAtEpochMs: Long,
    val recipientUnreadCount: Int = 0,
    val unreadCountDelta: Int = 0
)

@JsonClass(generateAdapter = true)
data class ForwardRecipientBatchWireDto(
    val recipientUserId: String,
    val envelopes: List<OutgoingEnvelopeWireDto>
)

@JsonClass(generateAdapter = true)
data class ForwardMessagesWireRequest(
    val sourceConversationId: String,
    val sourceClientMessageId: String,
    val recipients: List<ForwardRecipientBatchWireDto>
)

@JsonClass(generateAdapter = true)
data class ForwardMessagesWireResponse(
    val forwardedCount: Int = 0,
    val forwardedFrom: ForwardedFromWireDto? = null
)

@JsonClass(generateAdapter = true)
data class PendingRequestCountWireResponse(val count: Int = 0)

@JsonClass(generateAdapter = true)
data class MarkDeliveredWireRequest(val deliveredUpToEpochMs: Long)

@JsonClass(generateAdapter = true)
data class ConversationSummaryWireDto(
    val conversationId: String,
    val peerUserId: String,
    val peerDisplayName: String,
    val peerUsername: String,
    val peerAvatarUrl: String? = null,
    val peerNickname: String? = null,
    val peerOnline: Boolean = false,
    val peerLastActiveAtEpochMs: Long = 0L,
    val isBlockedByViewer: Boolean = false,
    val isBlockedByPeer: Boolean = false,
    val isMuted: Boolean = false,
    val disappearingTtlSec: Int = 0,
    val unreadCount: Int = 0,
    val lastMessageId: String? = null,
    val lastMessageAtEpochMs: Long? = null,
    val lastMessageContentKind: String? = null,
    val lastMessageIsViewOnce: Boolean = false,
    val lastMessageSenderId: String? = null,
    val requestStatus: String = "ACCEPTED",
    val requestedById: String? = null,
    val peerLastReadAtEpochMs: Long = 0L,
    val peerLastDeliveredAtEpochMs: Long = 0L,
    val effectivePrivacy: EffectiveChatPrivacyWireDto = EffectiveChatPrivacyWireDto(),
    val pinnedMessages: List<PinnedMessageWireDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class ConversationsListWireResponse(
    val items: List<ConversationSummaryWireDto>,
    val pendingRequestCount: Int = 0
)

@JsonClass(generateAdapter = true)
data class EnsureConversationWireRequest(val peerUserId: String)

@JsonClass(generateAdapter = true)
data class EnsureConversationWireResponse(val conversationId: String)

@JsonClass(generateAdapter = true)
data class OutgoingEnvelopeWireDto(
    val clientMessageId: String,
    val recipientDeviceId: String,
    val messageType: Int,
    val contentKind: String,
    val ciphertextB64: String,
    val replyToId: String? = null,
    val isViewOnce: Boolean = false
)

@JsonClass(generateAdapter = true)
data class SendMessagesWireRequest(
    val recipientUserId: String,
    val envelopes: List<OutgoingEnvelopeWireDto>
)

@JsonClass(generateAdapter = true)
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
    val replyToId: String? = null,
    val isViewOnce: Boolean = false,
    val viewOnceConsumed: Boolean = false,
    val expiresAtEpochMs: Long? = null,
    val serverTsEpochMs: Long,
    val editedAtEpochMs: Long? = null,
    val unsentAtEpochMs: Long? = null,
    val forwardedFrom: ForwardedFromWireDto? = null,
    val reactions: List<MessageReactionWireDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class SendMessagesWireResponse(
    val conversationId: String,
    val stored: List<ChatMessageWireDto>
)

@JsonClass(generateAdapter = true)
data class MessagesPageWireResponse(
    val items: List<ChatMessageWireDto>,
    val hasMore: Boolean
)

@JsonClass(generateAdapter = true)
data class MarkReadWireRequest(val readUpToEpochMs: Long)

@JsonClass(generateAdapter = true)
data class UpdateConversationSettingsWireRequest(
    val isMuted: Boolean? = null,
    val disappearingTtlSec: Int? = null
)

@JsonClass(generateAdapter = true)
data class PinBackupWireDto(
    val saltB64: String,
    val iterations: Int,
    val nonceB64: String,
    val ciphertextB64: String,
    val version: Int = 1,
    val updatedAtEpochMs: Long = 0L
)

@JsonClass(generateAdapter = true)
data class DeviceLinkCreateWireRequest(val newDeviceEphemeralPub: String)

@JsonClass(generateAdapter = true)
data class DeviceLinkCreateWireResponse(val sessionToken: String, val expiresAtEpochMs: Long)

@JsonClass(generateAdapter = true)
data class DeviceLinkApproveWireRequest(
    val sessionToken: String,
    val primaryEphemeralPub: String,
    val transferNonceB64: String,
    val encryptedTransferBlobB64: String
)

@JsonClass(generateAdapter = true)
data class DeviceLinkStatusWireResponse(
    val status: String,
    val primaryEphemeralPub: String? = null,
    val transferNonceB64: String? = null,
    val encryptedTransferBlobB64: String? = null
)

interface TelefamChatApi {
    @POST("v1/devices/keys")
    suspend fun registerDeviceKeys(@Body body: RegisterDeviceKeysWireRequest): Response<RegisterDeviceKeysWireResponse>

    @GET("v1/devices/{targetUserId}/prekeys")
    suspend fun fetchPreKeyBundles(@Path("targetUserId") targetUserId: String): Response<PreKeyBundleListWireResponse>

    @GET("v1/chats/privacy")
    suspend fun getPrivacy(): Response<ChatPrivacyWireDto>

    @PUT("v1/chats/privacy")
    suspend fun updatePrivacy(@Body body: ChatPrivacyWireDto): Response<ChatPrivacyWireDto>

    @GET("v1/chats/requests")
    suspend fun listMessageRequests(): Response<ConversationsListWireResponse>

    @GET("v1/chats/requests/count")
    suspend fun getPendingRequestCount(): Response<PendingRequestCountWireResponse>

    @POST("v1/chats/requests/{conversationId}/accept")
    suspend fun acceptMessageRequest(@Path("conversationId") conversationId: String): Response<PendingRequestCountWireResponse>

    @POST("v1/chats/requests/{conversationId}/delete")
    suspend fun deleteMessageRequest(@Path("conversationId") conversationId: String): Response<PendingRequestCountWireResponse>

    @POST("v1/chats/requests/{conversationId}/block")
    suspend fun blockMessageRequest(@Path("conversationId") conversationId: String): Response<PendingRequestCountWireResponse>

    @GET("v1/chats")
    suspend fun listConversations(): Response<ConversationsListWireResponse>

    @POST("v1/chats/conversations")
    suspend fun ensureConversation(@Body body: EnsureConversationWireRequest): Response<EnsureConversationWireResponse>

    @POST("v1/chats/messages")
    suspend fun sendMessages(@Body body: SendMessagesWireRequest): Response<SendMessagesWireResponse>

    @GET("v1/chats/{conversationId}/messages")
    suspend fun listMessages(
        @Path("conversationId") conversationId: String,
        @Query("before") before: Long? = null,
        @Query("limit") limit: Int = 40
    ): Response<MessagesPageWireResponse>

    @POST("v1/chats/{conversationId}/read")
    suspend fun markRead(
        @Path("conversationId") conversationId: String,
        @Body body: MarkReadWireRequest
    ): Response<Unit>

    @POST("v1/chats/{conversationId}/delivered")
    suspend fun markDelivered(
        @Path("conversationId") conversationId: String,
        @Body body: MarkDeliveredWireRequest
    ): Response<Unit>

    @PUT("v1/chats/{conversationId}/settings")
    suspend fun updateSettings(
        @Path("conversationId") conversationId: String,
        @Body body: UpdateConversationSettingsWireRequest
    ): Response<Unit>

    @GET("v1/chats/messages/{messageId}")
    suspend fun getMessageEnvelope(@Path("messageId") messageId: String): Response<ChatMessageWireDto>

    @POST("v1/chats/messages/{messageId}/view-once-consumed")
    suspend fun markViewOnceConsumed(@Path("messageId") messageId: String): Response<Unit>

    @PUT("v1/chats/{conversationId}/messages/{clientMessageId}/reaction")
    suspend fun toggleReaction(
        @Path("conversationId") conversationId: String,
        @Path("clientMessageId") clientMessageId: String,
        @Body body: ToggleReactionWireRequest
    ): Response<ToggleReactionWireResponse>

    @PUT("v1/chats/{conversationId}/messages/{clientMessageId}")
    suspend fun editMessage(
        @Path("conversationId") conversationId: String,
        @Path("clientMessageId") clientMessageId: String,
        @Body body: EditMessageWireRequest
    ): Response<EditMessageWireResponse>

    @GET("v1/chats/{conversationId}/pins")
    suspend fun listPinnedMessages(@Path("conversationId") conversationId: String): Response<PinsListWireResponse>

    @POST("v1/chats/{conversationId}/messages/{clientMessageId}/pin")
    suspend fun pinMessage(
        @Path("conversationId") conversationId: String,
        @Path("clientMessageId") clientMessageId: String
    ): Response<PinsListWireResponse>

    @DELETE("v1/chats/{conversationId}/messages/{clientMessageId}/pin")
    suspend fun unpinMessage(
        @Path("conversationId") conversationId: String,
        @Path("clientMessageId") clientMessageId: String
    ): Response<PinsListWireResponse>

    @DELETE("v1/chats/{conversationId}/messages/{clientMessageId}/me")
    suspend fun deleteMessageForMe(
        @Path("conversationId") conversationId: String,
        @Path("clientMessageId") clientMessageId: String
    ): Response<Unit>

    @DELETE("v1/chats/{conversationId}/messages/{clientMessageId}")
    suspend fun unsendMessageForEveryone(
        @Path("conversationId") conversationId: String,
        @Path("clientMessageId") clientMessageId: String
    ): Response<UnsendMessageWireResponse>

    @POST("v1/chats/messages/forward")
    suspend fun forwardMessages(@Body body: ForwardMessagesWireRequest): Response<ForwardMessagesWireResponse>

    @PUT("v1/chat-backups/pin")
    suspend fun savePinBackup(@Body body: PinBackupWireDto): Response<Unit>

    @GET("v1/chat-backups/pin")
    suspend fun getPinBackup(): Response<PinBackupWireDto>

    @DELETE("v1/chat-backups/pin")
    suspend fun deletePinBackup(): Response<Unit>

    @POST("v1/device-link/session")
    suspend fun createDeviceLinkSession(@Body body: DeviceLinkCreateWireRequest): Response<DeviceLinkCreateWireResponse>

    @POST("v1/device-link/approve")
    suspend fun approveDeviceLinkSession(@Body body: DeviceLinkApproveWireRequest): Response<Unit>

    @GET("v1/device-link/session/{token}")
    suspend fun pollDeviceLinkSession(@Path("token") token: String): Response<DeviceLinkStatusWireResponse>
}
