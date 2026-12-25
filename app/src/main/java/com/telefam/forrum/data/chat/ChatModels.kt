package com.telefam.forrum.data.chat

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class ChatFilterTab(val label: String) {
    ALL("All"),
    GROUPS("Groups"),
    CHANNELS("Channels")
}

enum class MessageContentKind(val wireValue: String) {
    TEXT("text"),
    GIF("gif"),
    STICKER("sticker"),
    CLIP("clip"),
    VOICE("voice"),
    VOICE_VIEW_ONCE("voice_view_once");

    companion object {
        fun fromWire(raw: String?): MessageContentKind =
            entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) } ?: TEXT
    }
}

enum class MessageDeliveryState(val wireValue: String) {
    PENDING_OFFLINE("pending_offline"),
    SENT("sent"),
    FAILED("failed");

    companion object {
        fun fromWire(raw: String?): MessageDeliveryState =
            entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) } ?: SENT
    }
}

enum class ChatPrivacyToggle(val wireValue: String) {
    ANYONE("ANYONE"),
    NO_ONE("NO_ONE");

    val isEnabled: Boolean get() = this == ANYONE

    companion object {
        fun fromWire(raw: String?): ChatPrivacyToggle =
            if (raw.equals("NO_ONE", ignoreCase = true)) NO_ONE else ANYONE

        fun fromBoolean(enabled: Boolean): ChatPrivacyToggle =
            if (enabled) ANYONE else NO_ONE
    }
}

enum class WhoCanMessageOption(val wireValue: String, val label: String) {
    ANYONE("ANYONE", "Anyone"),
    FRIENDS("FRIENDS", "Friends"),
    NOBODY("NOBODY", "Nobody");

    companion object {
        fun fromWire(raw: String?): WhoCanMessageOption =
            entries.firstOrNull { it.wireValue.equals(raw, ignoreCase = true) } ?: ANYONE
    }
}

data class ChatPrivacySettings(
    val readReceipts: ChatPrivacyToggle = ChatPrivacyToggle.ANYONE,
    val deliveryStatus: ChatPrivacyToggle = ChatPrivacyToggle.ANYONE,
    val typingIndicators: ChatPrivacyToggle = ChatPrivacyToggle.ANYONE,
    val whoCanScreenshot: ChatPrivacyToggle = ChatPrivacyToggle.ANYONE,
    val whoCanShareChats: ChatPrivacyToggle = ChatPrivacyToggle.ANYONE,
    val whoCanSaveMedia: ChatPrivacyToggle = ChatPrivacyToggle.ANYONE,
    val whoCanCopyMessage: ChatPrivacyToggle = ChatPrivacyToggle.ANYONE,
    val onlineIndicators: ChatPrivacyToggle = ChatPrivacyToggle.ANYONE,
    val lastSeen: ChatPrivacyToggle = ChatPrivacyToggle.ANYONE,
    val whoCanMessage: WhoCanMessageOption = WhoCanMessageOption.ANYONE
)

enum class MessageTickState {
    PENDING_OFFLINE,
    FAILED,
    SENT,
    DELIVERED,
    READ
}

object ChatPrivacyUiHelpers {
    fun formatBadgeCount(count: Int): String? = when {
        count <= 0 -> null
        count > 99 -> "99+"
        else -> count.toString()
    }

    fun resolveTickState(
        deliveryState: String,
        timestampEpochMs: Long,
        peerLastReadAtEpochMs: Long,
        peerLastDeliveredAtEpochMs: Long,
        showReadReceipts: Boolean,
        showDeliveryStatus: Boolean
    ): MessageTickState = when (deliveryState) {
        MessageDeliveryState.PENDING_OFFLINE.wireValue -> MessageTickState.PENDING_OFFLINE
        MessageDeliveryState.FAILED.wireValue -> MessageTickState.FAILED
        else -> when {
            showReadReceipts && peerLastReadAtEpochMs > 0L && timestampEpochMs <= peerLastReadAtEpochMs -> MessageTickState.READ
            showDeliveryStatus && peerLastDeliveredAtEpochMs > 0L && timestampEpochMs <= peerLastDeliveredAtEpochMs -> MessageTickState.DELIVERED
            else -> MessageTickState.SENT
        }
    }
}

@Entity(tableName = "chat_conversations")
data class ChatConversationEntity(
    @PrimaryKey val conversationId: String,
    val ownerUserId: String,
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
    val lastMessagePreview: String,
    val lastMessageKind: String,
    val lastMessageIsViewOnce: Boolean,
    val lastMessageIsOutgoing: Boolean,
    val lastMessageStatus: String,
    val lastMessageTsEpochMs: Long,
    val requestStatus: String = "ACCEPTED",
    val requestedById: String? = null,
    val peerLastReadAtEpochMs: Long = 0L,
    val peerLastDeliveredAtEpochMs: Long = 0L,
    val showReadReceipts: Boolean = true,
    val showDeliveryStatus: Boolean = true,
    val showTyping: Boolean = true,
    val canScreenshot: Boolean = true,
    val canShareChats: Boolean = true,
    val canSaveMedia: Boolean = true,
    val canCopyMessage: Boolean = true,
    val showOnline: Boolean = true,
    val showLastSeen: Boolean = true
) {
    val effectiveDisplayName: String
        get() = peerNickname?.takeIf { it.isNotBlank() } ?: peerDisplayName.ifBlank { "@$peerUsername" }

    val isBlocked: Boolean
        get() = isBlockedByViewer || isBlockedByPeer

    val isIncomingPendingRequest: Boolean
        get() = requestStatus.equals("PENDING", ignoreCase = true) && requestedById != ownerUserId
}

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey val clientMessageId: String,
    val serverMessageId: String?,
    val conversationId: String,
    val ownerUserId: String,
    val senderId: String,
    val isOutgoing: Boolean,
    val contentKind: String,
    val bodyText: String,
    val mediaUrl: String?,
    val localMediaPath: String?,
    val durationMs: Long,
    val replyToId: String?,
    val replyPreview: String?,
    val isViewOnce: Boolean,
    val viewOnceConsumed: Boolean,
    val deliveryState: String,
    val expiresAtEpochMs: Long?,
    val timestampEpochMs: Long
)

@Entity(tableName = "chat_outbox")
data class ChatOutboxEntity(
    @PrimaryKey val clientMessageId: String,
    val ownerUserId: String,
    val conversationId: String,
    val recipientUserId: String,
    val contentKind: String,
    val plaintextJson: String,
    val localMediaPath: String?,
    val replyToId: String?,
    val isViewOnce: Boolean,
    val attempts: Int,
    val createdAtEpochMs: Long
)

@Entity(tableName = "klipdrop_cache")
data class KlipdropCacheEntity(
    @PrimaryKey val id: String,
    val category: String,
    val queryKey: String,
    val title: String,
    val previewUrl: String,
    val fullUrl: String,
    val isTransparent: Boolean,
    val cachedAtEpochMs: Long
)

data class KlipdropItem(
    val id: String,
    val category: String,
    val title: String,
    val previewUrl: String,
    val fullUrl: String,
    val isTransparent: Boolean = false
)

data class KlipdropSearchResponse(
    val items: List<KlipdropItem>,
    val fromCache: Boolean = false
)

sealed interface ChatRealtimeEvent {
    data class IncomingEnvelope(
        val conversationId: String,
        val messageId: String,
        val clientMessageId: String,
        val senderId: String,
        val senderDeviceId: String,
        val messageType: Int,
        val contentKind: String,
        val ciphertextB64: String,
        val replyToId: String?,
        val isViewOnce: Boolean,
        val serverTsEpochMs: Long
    ) : ChatRealtimeEvent

    data class Typing(val senderId: String, val isTyping: Boolean) : ChatRealtimeEvent
    data class ViewOnceConsumed(val messageId: String) : ChatRealtimeEvent
    data class MessageRequest(val conversationId: String, val pendingRequestCount: Int) : ChatRealtimeEvent
    data class MessageRequestResolved(val conversationId: String, val action: String, val pendingRequestCount: Int) : ChatRealtimeEvent
    data class RequestAccepted(val conversationId: String, val peerUserId: String) : ChatRealtimeEvent
    data class ReadReceipt(val conversationId: String, val readerId: String, val readUpToEpochMs: Long) : ChatRealtimeEvent
    data class DeliveryReceipt(val conversationId: String, val recipientId: String, val deliveredUpToEpochMs: Long) : ChatRealtimeEvent
    data object Connected : ChatRealtimeEvent
}

data class DecryptedPayload(
    val kind: String,
    val text: String = "",
    val mediaUrl: String? = null,
    val durationMs: Long = 0L,
    val voiceB64: String? = null,
    val replyPreview: String? = null
)

data class SafetyNumberInfo(
    val peerUserId: String,
    val peerDisplayName: String,
    val formattedGroups: List<String>
)
