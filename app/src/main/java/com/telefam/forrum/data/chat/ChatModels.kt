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
    val whoCanMessage: WhoCanMessageOption = WhoCanMessageOption.ANYONE,
    val whoCanForward: ChatPrivacyToggle = ChatPrivacyToggle.ANYONE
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

data class MessageReactionItem(
    val userId: String,
    val emoji: String
)

data class PinnedMessageSummary(
    val conversationId: String,
    val clientMessageId: String,
    val contentKind: String = "text",
    val pinnedByUserId: String? = null,
    val pinnedAtEpochMs: Long = 0L
)

data class ForwardedFromInfo(
    val userId: String,
    val displayName: String,
    val username: String = "",
    val avatarUrl: String? = null
)

data class MessageContextActions(
    val showReply: Boolean,
    val showCopy: Boolean,
    val showForward: Boolean,
    val showPin: Boolean,
    val isPinned: Boolean,
    val showEdit: Boolean,
    val showDeleteForMe: Boolean,
    val showDeleteForEveryone: Boolean
)

object MessageActionPolicy {
    const val MAX_PINS = 3
    val QUICK_EMOJIS = listOf("❤️", "👍", "👎", "🔥", "🥰", "👏", "😀")
    val EXTENDED_EMOJIS = listOf(
        "😂", "😮", "😢", "🙏", "🎉", "💯", "😍", "🤔",
        "🤝", "✨", "😎", "🥳", "🤯", "😇", "👀", "🫡",
        "💪", "🙌", "🤩", "😘", "😤", "💔", "⭐", "🚀"
    )

    fun resolveActions(
        msg: ChatMessageEntity,
        canCopyMessage: Boolean,
        canForwardMessage: Boolean,
        isPinned: Boolean
    ): MessageContextActions {
        val isText = msg.contentKind.equals(MessageContentKind.TEXT.wireValue, ignoreCase = true)
        val hasText = msg.bodyText.isNotBlank()
        val isViewOnce = msg.isViewOnce
        val isSynced = !msg.clientMessageId.startsWith("local_")
        val isNotUnsent = msg.unsentAtEpochMs == null

        return MessageContextActions(
            showReply = isNotUnsent,
            showCopy = isNotUnsent && !isViewOnce && isText && hasText && canCopyMessage,
            showForward = isNotUnsent && !isViewOnce && canForwardMessage,
            showPin = isNotUnsent && !isViewOnce && isSynced,
            isPinned = isPinned,
            // Unlimited edit time for own text messages.
            showEdit = isNotUnsent && msg.isOutgoing && isText && !isViewOnce,
            showDeleteForMe = true,
            // Unlimited unsend time for own messages.
            showDeleteForEveryone = isNotUnsent && msg.isOutgoing
        )
    }

    fun decrementUnreadSafely(currentUnread: Int, delta: Int, authoritativeCount: Int?): Int {
        if (authoritativeCount != null && authoritativeCount >= 0) return authoritativeCount
        return (currentUnread + delta).coerceAtLeast(0)
    }

    fun serializeReactions(list: List<MessageReactionItem>): String {
        if (list.isEmpty()) return "[]"
        val arr = org.json.JSONArray()
        list.forEach {
            arr.put(org.json.JSONObject().put("u", it.userId).put("e", it.emoji))
        }
        return arr.toString()
    }

    fun parseReactions(raw: String?): List<MessageReactionItem> {
        if (raw.isNullOrBlank() || raw == "[]") return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val u = o.optString("u")
                    val e = o.optString("e")
                    if (u.isNotBlank() && e.isNotBlank()) add(MessageReactionItem(u, e))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun serializePins(list: List<PinnedMessageSummary>): String {
        if (list.isEmpty()) return "[]"
        val arr = org.json.JSONArray()
        list.take(MAX_PINS).forEach {
            arr.put(
                org.json.JSONObject()
                    .put("c", it.conversationId)
                    .put("m", it.clientMessageId)
                    .put("k", it.contentKind)
                    .put("p", it.pinnedByUserId ?: "")
                    .put("t", it.pinnedAtEpochMs)
            )
        }
        return arr.toString()
    }

    fun parsePins(raw: String?): List<PinnedMessageSummary> {
        if (raw.isNullOrBlank() || raw == "[]") return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val c = o.optString("c")
                    val m = o.optString("m")
                    if (m.isNotBlank()) {
                        add(
                            PinnedMessageSummary(
                                conversationId = c,
                                clientMessageId = m,
                                contentKind = o.optString("k", "text"),
                                pinnedByUserId = o.optString("p").takeIf { it.isNotBlank() },
                                pinnedAtEpochMs = o.optLong("t", 0L)
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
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
    val showLastSeen: Boolean = true,
    val canForward: Boolean = true,
    val pinnedMessagesJson: String = "[]"
) {
    val effectiveDisplayName: String
        get() = peerNickname?.takeIf { it.isNotBlank() } ?: peerDisplayName.ifBlank { "@$peerUsername" }

    val isBlocked: Boolean
        get() = isBlockedByViewer || isBlockedByPeer

    val isIncomingPendingRequest: Boolean
        get() = requestStatus.equals("PENDING", ignoreCase = true) && requestedById != ownerUserId

    val pinnedMessages: List<PinnedMessageSummary>
        get() = MessageActionPolicy.parsePins(pinnedMessagesJson)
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
    val timestampEpochMs: Long,
    val editedAtEpochMs: Long? = null,
    val unsentAtEpochMs: Long? = null,
    val forwardedFromUserId: String? = null,
    val forwardedFromName: String? = null,
    val forwardedFromAvatarUrl: String? = null,
    val reactionsJson: String = "[]"
) {
    val reactions: List<MessageReactionItem>
        get() = MessageActionPolicy.parseReactions(reactionsJson)

    val forwardedFrom: ForwardedFromInfo?
        get() = forwardedFromUserId?.takeIf { it.isNotBlank() }?.let {
            ForwardedFromInfo(
                userId = it,
                displayName = forwardedFromName.orEmpty(),
                avatarUrl = forwardedFromAvatarUrl
            )
        }
}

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
        val serverTsEpochMs: Long,
        val forwardedFromUserId: String? = null,
        val forwardedFromName: String? = null,
        val forwardedFromAvatarUrl: String? = null
    ) : ChatRealtimeEvent

    data class Typing(val senderId: String, val isTyping: Boolean) : ChatRealtimeEvent
    data class ViewOnceConsumed(val messageId: String) : ChatRealtimeEvent
    data class MessageRequest(val conversationId: String, val pendingRequestCount: Int) : ChatRealtimeEvent
    data class MessageRequestResolved(val conversationId: String, val action: String, val pendingRequestCount: Int) : ChatRealtimeEvent
    data class RequestAccepted(val conversationId: String, val peerUserId: String) : ChatRealtimeEvent
    data class ReadReceipt(val conversationId: String, val readerId: String, val readUpToEpochMs: Long) : ChatRealtimeEvent
    data class DeliveryReceipt(val conversationId: String, val recipientId: String, val deliveredUpToEpochMs: Long) : ChatRealtimeEvent
    data class MessageReaction(
        val conversationId: String,
        val clientMessageId: String,
        val reactions: List<MessageReactionItem>
    ) : ChatRealtimeEvent
    data class MessageEdited(
        val conversationId: String,
        val clientMessageId: String,
        val senderId: String,
        val senderDeviceId: String = "",
        val messageType: Int?,
        val ciphertextB64: String?,
        val editedAtEpochMs: Long
    ) : ChatRealtimeEvent
    data class MessagePinnedUpdate(
        val conversationId: String,
        val activePins: List<PinnedMessageSummary>
    ) : ChatRealtimeEvent
    data class MessageDeletedForMe(
        val conversationId: String,
        val clientMessageId: String
    ) : ChatRealtimeEvent
    data class MessageUnsent(
        val conversationId: String,
        val clientMessageId: String,
        val senderId: String,
        val unsentAtEpochMs: Long,
        val recipientUnreadCount: Int?,
        val unreadCountDelta: Int,
        val activePins: List<PinnedMessageSummary>
    ) : ChatRealtimeEvent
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
