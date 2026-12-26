package com.telefam.forrum.backend.chat

import java.util.UUID

/**
 * Pure, server-authoritative policy helpers for message actions:
 * - Emoji reaction validation & sanitization
 * - Transactional 3-pin cap constant
 * - Unread count decrement calculation on unsend (recipient-only, clamped >= 0)
 * - Transitive forwarding privacy enforcement
 */
object ChatMessageActionsPolicy {
    const val MAX_PINS_PER_CONVERSATION = 3
    const val MAX_FORWARD_RECIPIENTS = 10

    val DEFAULT_QUICK_EMOJIS: List<String> = listOf("❤️", "👍", "👎", "🔥", "🥰", "👏", "😀")

    fun isValidReactionEmoji(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed.length > 16) return false
        if (trimmed.any { it.isISOControl() || it.isWhitespace() }) return false
        // Reject ASCII word/punctuation-only spoofing; require at least one non-ASCII symbol/emoji codepoint.
        return trimmed.codePoints().anyMatch { it > 127 }
    }

    /**
     * Returns the updated unread count and delta for the recipient when a message is unsent.
     * Only decrements when the unsent message was strictly newer than recipient's last_read_ts.
     */
    fun computeRecipientUnreadAfterUnsend(
        currentRecipientUnreadCount: Int,
        messageServerTsEpochMs: Long,
        recipientLastReadTsEpochMs: Long,
        wasAlreadyUnsent: Boolean
    ): Pair<Int, Int> {
        val safeCurrent = currentRecipientUnreadCount.coerceAtLeast(0)
        if (wasAlreadyUnsent) return safeCurrent to 0
        return if (messageServerTsEpochMs > recipientLastReadTsEpochMs && safeCurrent > 0) {
            (safeCurrent - 1).coerceAtLeast(0) to -1
        } else {
            safeCurrent to 0
        }
    }

    fun isForwardingAllowed(
        originAuthorCanForward: Boolean,
        immediateSenderCanForward: Boolean,
        isViewOnce: Boolean
    ): Boolean = !isViewOnce && originAuthorCanForward && immediateSenderCanForward

    fun canPinWithCount(currentPinCount: Int, alreadyPinned: Boolean): Boolean =
        alreadyPinned || currentPinCount < MAX_PINS_PER_CONVERSATION

    fun canEditOrUnsend(actorId: UUID, messageSenderId: UUID, alreadyUnsent: Boolean): Boolean =
        !alreadyUnsent && actorId == messageSenderId
}

data class MessageReactionRecord(
    val userId: UUID,
    val emoji: String
)

data class PinnedMessageRecord(
    val conversationId: UUID,
    val clientMessageId: String,
    val contentKind: String,
    val pinnedByUserId: UUID?,
    val pinnedAtEpochMs: Long
)

data class ForwardedFromSummaryRecord(
    val userId: UUID,
    val displayName: String,
    val username: String,
    val avatarKey: String?
)

sealed interface ReactionToggleResult {
    data class Updated(
        val peerUserId: UUID?,
        val active: Boolean,
        val emoji: String,
        val reactions: List<MessageReactionRecord>
    ) : ReactionToggleResult
    data object NotFound : ReactionToggleResult
}

sealed interface EditMessageResult {
    data class Updated(
        val peerUserId: UUID,
        val conversationId: UUID,
        val clientMessageId: String,
        val editedAtEpochMs: Long,
        val envelopes: List<ChatMessageEnvelopeRecord>
    ) : EditMessageResult
    data object Forbidden : EditMessageResult
    data object NotFound : EditMessageResult
}

sealed interface PinMessageResult {
    data class Pinned(
        val peerUserId: UUID,
        val activePins: List<PinnedMessageRecord>
    ) : PinMessageResult
    data class LimitReached(
        val activePins: List<PinnedMessageRecord>
    ) : PinMessageResult
    data object NotFound : PinMessageResult
}

sealed interface UnpinMessageResult {
    data class Unpinned(
        val peerUserId: UUID,
        val activePins: List<PinnedMessageRecord>
    ) : UnpinMessageResult
    data object NotFound : UnpinMessageResult
}

sealed interface UnsendMessageResult {
    data class Unsent(
        val peerUserId: UUID,
        val recipientUnreadCount: Int,
        val unreadCountDelta: Int,
        val unsentAtEpochMs: Long,
        val activePins: List<PinnedMessageRecord>
    ) : UnsendMessageResult
    data object Forbidden : UnsendMessageResult
    data object NotFound : UnsendMessageResult
}
