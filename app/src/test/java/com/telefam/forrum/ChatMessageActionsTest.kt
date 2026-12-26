package com.telefam.forrum

import com.telefam.forrum.data.chat.ChatMessageEntity
import com.telefam.forrum.data.chat.MessageActionPolicy
import com.telefam.forrum.data.chat.MessageContentKind
import com.telefam.forrum.data.chat.MessageReactionItem
import com.telefam.forrum.data.chat.PinnedMessageSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ChatMessageActionsTest {

    private fun baseMessage(
        clientMessageId: String = "msg_1",
        isOutgoing: Boolean = true,
        contentKind: String = MessageContentKind.TEXT.wireValue,
        bodyText: String = "Hello",
        isViewOnce: Boolean = false,
        unsentAtEpochMs: Long? = null
    ) = ChatMessageEntity(
        clientMessageId = clientMessageId,
        serverMessageId = "srv_1",
        conversationId = "conv_1",
        ownerUserId = "me",
        senderId = if (isOutgoing) "me" else "peer",
        isOutgoing = isOutgoing,
        contentKind = contentKind,
        bodyText = bodyText,
        mediaUrl = if (contentKind == MessageContentKind.TEXT.wireValue) null else "https://cdn.example/m",
        localMediaPath = null,
        durationMs = if (contentKind.startsWith("voice")) 4_200L else 0L,
        replyToId = null,
        replyPreview = null,
        isViewOnce = isViewOnce,
        viewOnceConsumed = false,
        deliveryState = "sent",
        expiresAtEpochMs = null,
        timestampEpochMs = 1_000L,
        unsentAtEpochMs = unsentAtEpochMs
    )

    @Test
    fun quickEmojisMatchTelegramReferenceOrder() {
        assertEquals(
            listOf("❤️", "👍", "👎", "🔥", "🥰", "👏", "😀"),
            MessageActionPolicy.QUICK_EMOJIS
        )
        assertEquals(3, MessageActionPolicy.MAX_PINS)
    }

    @Test
    fun resolveActionsForOutgoingAndIncomingTextRespectsPrivacy() {
        val outgoingAllowed = MessageActionPolicy.resolveActions(
            msg = baseMessage(isOutgoing = true),
            canCopyMessage = true,
            canForwardMessage = true,
            isPinned = false
        )
        assertTrue(outgoingAllowed.showReply)
        assertTrue(outgoingAllowed.showCopy)
        assertTrue(outgoingAllowed.showForward)
        assertTrue(outgoingAllowed.showPin)
        assertFalse(outgoingAllowed.isPinned)
        assertTrue(outgoingAllowed.showEdit)
        assertTrue(outgoingAllowed.showDeleteForMe)
        assertTrue(outgoingAllowed.showDeleteForEveryone)

        val incomingRestricted = MessageActionPolicy.resolveActions(
            msg = baseMessage(isOutgoing = false),
            canCopyMessage = false,
            canForwardMessage = false,
            isPinned = true
        )
        assertTrue(incomingRestricted.showReply)
        assertFalse(incomingRestricted.showCopy)
        assertFalse(incomingRestricted.showForward)
        assertTrue(incomingRestricted.showPin)
        assertTrue(incomingRestricted.isPinned)
        assertFalse(incomingRestricted.showEdit)
        assertTrue(incomingRestricted.showDeleteForMe)
        assertFalse(incomingRestricted.showDeleteForEveryone)
    }

    @Test
    fun resolveActionsForMediaStickerVoiceAndViewOnce() {
        val sticker = MessageActionPolicy.resolveActions(
            msg = baseMessage(isOutgoing = true, contentKind = MessageContentKind.STICKER.wireValue, bodyText = ""),
            canCopyMessage = true,
            canForwardMessage = true,
            isPinned = false
        )
        assertTrue(sticker.showReply)
        assertFalse(sticker.showCopy)
        assertTrue(sticker.showForward)
        assertTrue(sticker.showPin)
        assertFalse(sticker.showEdit)
        assertTrue(sticker.showDeleteForEveryone)

        val voice = MessageActionPolicy.resolveActions(
            msg = baseMessage(isOutgoing = true, contentKind = MessageContentKind.VOICE.wireValue, bodyText = ""),
            canCopyMessage = true,
            canForwardMessage = true,
            isPinned = false
        )
        assertFalse(voice.showCopy)
        assertTrue(voice.showForward)
        assertFalse(voice.showEdit)
        assertTrue(voice.showDeleteForEveryone)

        val viewOnce = MessageActionPolicy.resolveActions(
            msg = baseMessage(isOutgoing = true, contentKind = MessageContentKind.VOICE_VIEW_ONCE.wireValue, isViewOnce = true),
            canCopyMessage = true,
            canForwardMessage = true,
            isPinned = false
        )
        assertTrue(viewOnce.showReply)
        assertFalse(viewOnce.showCopy)
        assertFalse(viewOnce.showForward)
        assertFalse(viewOnce.showPin)
        assertFalse(viewOnce.showEdit)
        assertTrue(viewOnce.showDeleteForMe)
        assertTrue(viewOnce.showDeleteForEveryone)
    }

    @Test
    fun resolveActionsDisablesPinForLocalUnsyncedAndHidesMostActionsWhenUnsent() {
        val local = MessageActionPolicy.resolveActions(
            msg = baseMessage(clientMessageId = "local_123", isOutgoing = true),
            canCopyMessage = true,
            canForwardMessage = true,
            isPinned = false
        )
        assertFalse(local.showPin)

        val unsent = MessageActionPolicy.resolveActions(
            msg = baseMessage(isOutgoing = true, unsentAtEpochMs = 5_000L),
            canCopyMessage = true,
            canForwardMessage = true,
            isPinned = false
        )
        assertFalse(unsent.showReply)
        assertFalse(unsent.showCopy)
        assertFalse(unsent.showForward)
        assertFalse(unsent.showPin)
        assertFalse(unsent.showEdit)
        assertTrue(unsent.showDeleteForMe)
        assertFalse(unsent.showDeleteForEveryone)
    }

    @Test
    fun decrementUnreadSafelyPrefersAuthoritativeAndClampsAtZero() {
        assertEquals(4, MessageActionPolicy.decrementUnreadSafely(currentUnread = 2, delta = -1, authoritativeCount = 4))
        assertEquals(0, MessageActionPolicy.decrementUnreadSafely(currentUnread = 2, delta = -1, authoritativeCount = 0))
        assertEquals(1, MessageActionPolicy.decrementUnreadSafely(currentUnread = 2, delta = -1, authoritativeCount = null))
        assertEquals(0, MessageActionPolicy.decrementUnreadSafely(currentUnread = 0, delta = -1, authoritativeCount = null))
        assertEquals(0, MessageActionPolicy.decrementUnreadSafely(currentUnread = 1, delta = -5, authoritativeCount = -1))
    }

    @Test
    fun reactionsAndPinsSerializeAndParseRoundTrip() {
        val reactions = listOf(
            MessageReactionItem(userId = "u1", emoji = "❤️"),
            MessageReactionItem(userId = "u2", emoji = "🔥")
        )
        assertEquals(reactions, MessageActionPolicy.parseReactions(MessageActionPolicy.serializeReactions(reactions)))
        assertTrue(MessageActionPolicy.parseReactions("not-json").isEmpty())
        assertEquals("[]", MessageActionPolicy.serializeReactions(emptyList()))

        val pins = listOf(
            PinnedMessageSummary("c1", "m1", "text", "u1", 100L),
            PinnedMessageSummary("c1", "m2", "sticker", "u2", 200L),
            PinnedMessageSummary("c1", "m3", "voice", null, 300L),
            PinnedMessageSummary("c1", "m4", "gif", "u1", 400L)
        )
        val parsedPins = MessageActionPolicy.parsePins(MessageActionPolicy.serializePins(pins))
        assertEquals(3, parsedPins.size)
        assertEquals("m1", parsedPins[0].clientMessageId)
        assertEquals("sticker", parsedPins[1].contentKind)
        assertEquals(null, parsedPins[2].pinnedByUserId)
        assertTrue(MessageActionPolicy.parsePins("broken").isEmpty())
    }
}
