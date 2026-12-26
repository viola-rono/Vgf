package com.telefam.forrum.backend.chat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.UUID

class ChatMessageActionsPolicyTest {

    @Test
    fun `default quick emojis match Telegram reaction bar exactly`() {
        assertEquals(
            listOf("❤️", "👍", "👎", "🔥", "🥰", "👏", "😀"),
            ChatMessageActionsPolicy.DEFAULT_QUICK_EMOJIS
        )
    }

    @Test
    fun `reaction emoji validator accepts unicode emojis and rejects invalid input`() {
        assertTrue(ChatMessageActionsPolicy.isValidReactionEmoji("❤️"))
        assertTrue(ChatMessageActionsPolicy.isValidReactionEmoji("👍"))
        assertTrue(ChatMessageActionsPolicy.isValidReactionEmoji("🔥"))
        assertTrue(ChatMessageActionsPolicy.isValidReactionEmoji("  😀  "))

        assertFalse(ChatMessageActionsPolicy.isValidReactionEmoji(""))
        assertFalse(ChatMessageActionsPolicy.isValidReactionEmoji("   "))
        assertFalse(ChatMessageActionsPolicy.isValidReactionEmoji("ok"))
        assertFalse(ChatMessageActionsPolicy.isValidReactionEmoji("<script>"))
        assertFalse(ChatMessageActionsPolicy.isValidReactionEmoji("👍 🔥"))
        assertFalse(ChatMessageActionsPolicy.isValidReactionEmoji("👍\n"))
        assertFalse(ChatMessageActionsPolicy.isValidReactionEmoji("🔥".repeat(20)))
    }

    @Test
    fun `pin cap allows up to 3 messages and allows re-pinning an already pinned item`() {
        assertEquals(3, ChatMessageActionsPolicy.MAX_PINS_PER_CONVERSATION)
        assertTrue(ChatMessageActionsPolicy.canPinWithCount(currentPinCount = 0, alreadyPinned = false))
        assertTrue(ChatMessageActionsPolicy.canPinWithCount(currentPinCount = 1, alreadyPinned = false))
        assertTrue(ChatMessageActionsPolicy.canPinWithCount(currentPinCount = 2, alreadyPinned = false))
        assertFalse(ChatMessageActionsPolicy.canPinWithCount(currentPinCount = 3, alreadyPinned = false))
        assertFalse(ChatMessageActionsPolicy.canPinWithCount(currentPinCount = 4, alreadyPinned = false))
        assertTrue(ChatMessageActionsPolicy.canPinWithCount(currentPinCount = 3, alreadyPinned = true))
    }

    @Test
    fun `edit and unsend require ownership and non-unsent state with unlimited time`() {
        val owner = UUID.randomUUID()
        val other = UUID.randomUUID()

        assertTrue(ChatMessageActionsPolicy.canEditOrUnsend(owner, owner, alreadyUnsent = false))
        assertFalse(ChatMessageActionsPolicy.canEditOrUnsend(other, owner, alreadyUnsent = false))
        assertFalse(ChatMessageActionsPolicy.canEditOrUnsend(owner, owner, alreadyUnsent = true))
    }

    @Test
    fun `recipient unread decrement applies only when newer than last read and clamps at zero`() {
        assertEquals(
            2 to -1,
            ChatMessageActionsPolicy.computeRecipientUnreadAfterUnsend(
                currentRecipientUnreadCount = 3,
                messageServerTsEpochMs = 2_000L,
                recipientLastReadTsEpochMs = 1_000L,
                wasAlreadyUnsent = false
            )
        )

        // Already read message does not decrement unread.
        assertEquals(
            3 to 0,
            ChatMessageActionsPolicy.computeRecipientUnreadAfterUnsend(
                currentRecipientUnreadCount = 3,
                messageServerTsEpochMs = 1_000L,
                recipientLastReadTsEpochMs = 1_000L,
                wasAlreadyUnsent = false
            )
        )

        // Already unsent message is idempotent and does not decrement again.
        assertEquals(
            3 to 0,
            ChatMessageActionsPolicy.computeRecipientUnreadAfterUnsend(
                currentRecipientUnreadCount = 3,
                messageServerTsEpochMs = 2_000L,
                recipientLastReadTsEpochMs = 1_000L,
                wasAlreadyUnsent = true
            )
        )

        // Clamps safely at zero.
        assertEquals(
            0 to 0,
            ChatMessageActionsPolicy.computeRecipientUnreadAfterUnsend(
                currentRecipientUnreadCount = 0,
                messageServerTsEpochMs = 2_000L,
                recipientLastReadTsEpochMs = 1_000L,
                wasAlreadyUnsent = false
            )
        )
        assertEquals(
            0 to 0,
            ChatMessageActionsPolicy.computeRecipientUnreadAfterUnsend(
                currentRecipientUnreadCount = -2,
                messageServerTsEpochMs = 2_000L,
                recipientLastReadTsEpochMs = 1_000L,
                wasAlreadyUnsent = false
            )
        )
    }

    @Test
    fun `forwarding enforces privacy transitively and blocks view-once media`() {
        assertTrue(
            ChatMessageActionsPolicy.isForwardingAllowed(
                originAuthorCanForward = true,
                immediateSenderCanForward = true,
                isViewOnce = false
            )
        )
        assertFalse(
            ChatMessageActionsPolicy.isForwardingAllowed(
                originAuthorCanForward = false,
                immediateSenderCanForward = true,
                isViewOnce = false
            )
        )
        assertFalse(
            ChatMessageActionsPolicy.isForwardingAllowed(
                originAuthorCanForward = true,
                immediateSenderCanForward = false,
                isViewOnce = false
            )
        )
        assertFalse(
            ChatMessageActionsPolicy.isForwardingAllowed(
                originAuthorCanForward = true,
                immediateSenderCanForward = true,
                isViewOnce = true
            )
        )
    }
}
