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
    val lastMessageTsEpochMs: Long
) {
    val effectiveDisplayName: String
        get() = peerNickname?.takeIf { it.isNotBlank() } ?: peerDisplayName.ifBlank { "@$peerUsername" }

    val isBlocked: Boolean
        get() = isBlockedByViewer || isBlockedByPeer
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
