package com.telefam.forrum.backend.chat

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ChatPrivacyPolicyTest {

    @Test
    fun `reciprocal visibility hides both sides when either user disables`() {
        val allOn = ChatPrivacyRecord()
        val off = ChatPrivacyRecord(
            readReceipts = "NO_ONE",
            deliveryStatus = "NO_ONE",
            typingIndicators = "NO_ONE",
            onlineIndicators = "NO_ONE",
            lastSeen = "NO_ONE"
        )

        val viewerOff = ChatPrivacyPolicyMath.computeEffective(viewer = off, peer = allOn, isBlocked = false)
        assertFalse(viewerOff.showReadReceipts)
        assertFalse(viewerOff.showDeliveryStatus)
        assertFalse(viewerOff.showTyping)
        assertFalse(viewerOff.showOnline)
        assertFalse(viewerOff.showLastSeen)

        val peerOff = ChatPrivacyPolicyMath.computeEffective(viewer = allOn, peer = off, isBlocked = false)
        assertFalse(peerOff.showReadReceipts)
        assertFalse(peerOff.showDeliveryStatus)
        assertFalse(peerOff.showTyping)
        assertFalse(peerOff.showOnline)
        assertFalse(peerOff.showLastSeen)
    }

    @Test
    fun `protection flags restrict screenshot share save and copy when either disables`() {
        val allOn = ChatPrivacyRecord()
        val lockedDown = ChatPrivacyRecord(
            whoCanScreenshot = "NO_ONE",
            whoCanShareChats = "NO_ONE",
            whoCanSaveMedia = "NO_ONE",
            whoCanCopyMessage = "NO_ONE"
        )

        val eff = ChatPrivacyPolicyMath.computeEffective(viewer = allOn, peer = lockedDown, isBlocked = false)
        assertFalse(eff.canScreenshot)
        assertFalse(eff.canShareChats)
        assertFalse(eff.canSaveMedia)
        assertFalse(eff.canCopyMessage)
        assertTrue(eff.showOnline)
    }

    @Test
    fun `blocked conversations deny all effective signals`() {
        val allOn = ChatPrivacyRecord()
        val eff = ChatPrivacyPolicyMath.computeEffective(allOn, allOn, isBlocked = true)
        assertFalse(eff.showReadReceipts)
        assertFalse(eff.showDeliveryStatus)
        assertFalse(eff.showTyping)
        assertFalse(eff.canScreenshot)
        assertFalse(eff.canShareChats)
        assertFalse(eff.canSaveMedia)
        assertFalse(eff.canCopyMessage)
        assertFalse(eff.showOnline)
        assertFalse(eff.showLastSeen)
    }

    @Test
    fun `new conversation send gate routes non-friends to requests or rejects per policy`() {
        assertEquals("ACCEPTED", ChatPrivacyPolicyMath.evaluateNewConversationSend("ANYONE", isMutualFriend = true))
        assertEquals("ACCEPTED", ChatPrivacyPolicyMath.evaluateNewConversationSend("FRIENDS", isMutualFriend = true))
        assertEquals("ACCEPTED", ChatPrivacyPolicyMath.evaluateNewConversationSend("NOBODY", isMutualFriend = true))
        assertEquals("PENDING", ChatPrivacyPolicyMath.evaluateNewConversationSend("ANYONE", isMutualFriend = false))
        assertNull(ChatPrivacyPolicyMath.evaluateNewConversationSend("FRIENDS", isMutualFriend = false))
        assertNull(ChatPrivacyPolicyMath.evaluateNewConversationSend("NOBODY", isMutualFriend = false))
    }

    @Test
    fun `validators accept only exact enum values`() {
        assertTrue(ChatPrivacyPolicyMath.isValidBinary("ANYONE"))
        assertTrue(ChatPrivacyPolicyMath.isValidBinary("NO_ONE"))
        assertFalse(ChatPrivacyPolicyMath.isValidBinary("FRIENDS"))
        assertTrue(ChatPrivacyPolicyMath.isValidWhoCanMessage("ANYONE"))
        assertTrue(ChatPrivacyPolicyMath.isValidWhoCanMessage("FRIENDS"))
        assertTrue(ChatPrivacyPolicyMath.isValidWhoCanMessage("NOBODY"))
        assertFalse(ChatPrivacyPolicyMath.isValidWhoCanMessage("EVERYONE"))
    }
}
