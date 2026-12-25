package com.telefam.forrum

import com.telefam.forrum.data.chat.ChatConversationEntity
import com.telefam.forrum.data.chat.ChatPrivacyToggle
import com.telefam.forrum.data.chat.ChatPrivacyUiHelpers
import com.telefam.forrum.data.chat.MessageDeliveryState
import com.telefam.forrum.data.chat.MessageTickState
import com.telefam.forrum.data.chat.WhoCanMessageOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatPrivacyTest {

    @Test
    fun badgeCountFormatsBoundsCorrectly() {
        assertNull(ChatPrivacyUiHelpers.formatBadgeCount(-3))
        assertNull(ChatPrivacyUiHelpers.formatBadgeCount(0))
        assertEquals("1", ChatPrivacyUiHelpers.formatBadgeCount(1))
        assertEquals("99", ChatPrivacyUiHelpers.formatBadgeCount(99))
        assertEquals("99+", ChatPrivacyUiHelpers.formatBadgeCount(100))
        assertEquals("99+", ChatPrivacyUiHelpers.formatBadgeCount(245))
    }

    @Test
    fun tickStateRespectsDeliveryOrderAndReciprocalPrivacy() {
        assertEquals(
            MessageTickState.PENDING_OFFLINE,
            ChatPrivacyUiHelpers.resolveTickState(
                deliveryState = MessageDeliveryState.PENDING_OFFLINE.wireValue,
                timestampEpochMs = 1_000L,
                peerLastReadAtEpochMs = 2_000L,
                peerLastDeliveredAtEpochMs = 2_000L,
                showReadReceipts = true,
                showDeliveryStatus = true
            )
        )

        assertEquals(
            MessageTickState.FAILED,
            ChatPrivacyUiHelpers.resolveTickState(
                deliveryState = MessageDeliveryState.FAILED.wireValue,
                timestampEpochMs = 1_000L,
                peerLastReadAtEpochMs = 2_000L,
                peerLastDeliveredAtEpochMs = 2_000L,
                showReadReceipts = true,
                showDeliveryStatus = true
            )
        )

        assertEquals(
            MessageTickState.READ,
            ChatPrivacyUiHelpers.resolveTickState(
                deliveryState = MessageDeliveryState.SENT.wireValue,
                timestampEpochMs = 1_000L,
                peerLastReadAtEpochMs = 1_500L,
                peerLastDeliveredAtEpochMs = 1_500L,
                showReadReceipts = true,
                showDeliveryStatus = true
            )
        )

        // Turning off read receipts hides READ and falls back to DELIVERED when allowed.
        assertEquals(
            MessageTickState.DELIVERED,
            ChatPrivacyUiHelpers.resolveTickState(
                deliveryState = MessageDeliveryState.SENT.wireValue,
                timestampEpochMs = 1_000L,
                peerLastReadAtEpochMs = 1_500L,
                peerLastDeliveredAtEpochMs = 1_500L,
                showReadReceipts = false,
                showDeliveryStatus = true
            )
        )

        // Turning off both falls back to single SENT tick.
        assertEquals(
            MessageTickState.SENT,
            ChatPrivacyUiHelpers.resolveTickState(
                deliveryState = MessageDeliveryState.SENT.wireValue,
                timestampEpochMs = 1_000L,
                peerLastReadAtEpochMs = 1_500L,
                peerLastDeliveredAtEpochMs = 1_500L,
                showReadReceipts = false,
                showDeliveryStatus = false
            )
        )

        // Future message stays SENT even when older timestamps were delivered/read.
        assertEquals(
            MessageTickState.SENT,
            ChatPrivacyUiHelpers.resolveTickState(
                deliveryState = MessageDeliveryState.SENT.wireValue,
                timestampEpochMs = 3_000L,
                peerLastReadAtEpochMs = 1_500L,
                peerLastDeliveredAtEpochMs = 2_000L,
                showReadReceipts = true,
                showDeliveryStatus = true
            )
        )
    }

    @Test
    fun privacyEnumsParseCaseInsensitivelyWithSafeDefaults() {
        assertEquals(ChatPrivacyToggle.NO_ONE, ChatPrivacyToggle.fromWire("no_one"))
        assertEquals(ChatPrivacyToggle.ANYONE, ChatPrivacyToggle.fromWire("ANYONE"))
        assertEquals(ChatPrivacyToggle.ANYONE, ChatPrivacyToggle.fromWire(null))
        assertEquals(ChatPrivacyToggle.ANYONE, ChatPrivacyToggle.fromWire("unknown"))

        assertEquals(WhoCanMessageOption.FRIENDS, WhoCanMessageOption.fromWire("friends"))
        assertEquals(WhoCanMessageOption.NOBODY, WhoCanMessageOption.fromWire("NOBODY"))
        assertEquals(WhoCanMessageOption.ANYONE, WhoCanMessageOption.fromWire("invalid"))
        assertEquals(WhoCanMessageOption.ANYONE, WhoCanMessageOption.fromWire(null))
    }

    @Test
    fun incomingPendingRequestFlagMatchesOwnerAndStatus() {
        val base = ChatConversationEntity(
            conversationId = "c1",
            ownerUserId = "me",
            peerUserId = "peer",
            peerDisplayName = "Peer",
            peerUsername = "peer",
            peerAvatarUrl = null,
            peerNickname = null,
            peerOnline = false,
            peerLastActiveAtEpochMs = 0L,
            isBlockedByViewer = false,
            isBlockedByPeer = false,
            isMuted = false,
            disappearingTtlSec = 0,
            unreadCount = 1,
            lastMessagePreview = "hi",
            lastMessageKind = "text",
            lastMessageIsViewOnce = false,
            lastMessageIsOutgoing = false,
            lastMessageStatus = "sent",
            lastMessageTsEpochMs = 100L
        )

        assertTrue(base.copy(requestStatus = "PENDING", requestedById = "peer").isIncomingPendingRequest)
        assertTrue(base.copy(requestStatus = "pending", requestedById = "peer").isIncomingPendingRequest)
        assertFalse(base.copy(requestStatus = "PENDING", requestedById = "me").isIncomingPendingRequest)
        assertFalse(base.copy(requestStatus = "ACCEPTED", requestedById = "peer").isIncomingPendingRequest)
        assertFalse(base.copy(requestStatus = "DECLINED", requestedById = "peer").isIncomingPendingRequest)
    }
}
