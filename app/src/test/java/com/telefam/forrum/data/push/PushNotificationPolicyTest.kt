package com.telefam.forrum.data.push

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PushNotificationPolicyTest {

    @Test
    fun parsePayloadMap_validChatEnvelope_parsesAllFieldsAndRejectsHttpAvatar() {
        val parsed = PushNotificationPolicy.parsePayloadMap(
            mapOf(
                "event" to "chat_message",
                "recipientUserId" to "user-1",
                "conversationId" to "conv-1",
                "messageId" to "msg-1",
                "clientMessageId" to "cid-1",
                "senderId" to "peer-1",
                "senderDeviceId" to "dev-peer",
                "senderName" to "Alex",
                "senderAvatarUrl" to "http://insecure.example/a.png",
                "messageType" to "3",
                "contentKind" to "text",
                "ciphertextB64" to "AAAA",
                "isViewOnce" to "false",
                "showPreview" to "true",
                "soundEnabled" to "false",
                "vibrateEnabled" to "true",
                "unreadCount" to "4"
            )
        )
        assertNotNull(parsed)
        assertEquals("user-1", parsed!!.recipientUserId)
        assertEquals("Alex", parsed.senderName)
        assertNull(parsed.senderAvatarUrl) // Non-HTTPS avatar rejected
        assertEquals(3, parsed.messageType)
        assertEquals("AAAA", parsed.ciphertextB64)
        assertFalse(parsed.soundEnabled)
        assertTrue(parsed.vibrateEnabled)
        assertEquals(4, parsed.unreadCount)
    }

    @Test
    fun parsePayloadMap_missingRequiredIdsOrWrongEvent_returnsNull() {
        assertNull(PushNotificationPolicy.parsePayloadMap(mapOf("event" to "other")))
        assertNull(
            PushNotificationPolicy.parsePayloadMap(
                mapOf(
                    "event" to "chat_message",
                    "recipientUserId" to "user-1",
                    "conversationId" to "conv-1"
                )
            )
        )
    }

    @Test
    fun shouldDisplayNotification_rejectsCrossAccountAndSignedOut() {
        val prefs = NotificationPreferences()
        assertFalse(
            PushNotificationPolicy.shouldDisplayNotification(
                activeSessionUserId = null,
                recipientUserId = "user-1",
                activeConversationId = null,
                targetConversationId = "conv-1",
                conversationMuted = false,
                isBlocked = false,
                preferences = prefs
            )
        )
        assertFalse(
            PushNotificationPolicy.shouldDisplayNotification(
                activeSessionUserId = "user-2",
                recipientUserId = "user-1",
                activeConversationId = null,
                targetConversationId = "conv-1",
                conversationMuted = false,
                isBlocked = false,
                preferences = prefs
            )
        )
    }

    @Test
    fun shouldDisplayNotification_suppressesBlockedMutedAndActiveConversation() {
        val prefs = NotificationPreferences()
        assertFalse(
            PushNotificationPolicy.shouldDisplayNotification(
                activeSessionUserId = "user-1",
                recipientUserId = "user-1",
                activeConversationId = null,
                targetConversationId = "conv-1",
                conversationMuted = false,
                isBlocked = true,
                preferences = prefs
            )
        )
        assertFalse(
            PushNotificationPolicy.shouldDisplayNotification(
                activeSessionUserId = "user-1",
                recipientUserId = "user-1",
                activeConversationId = null,
                targetConversationId = "conv-1",
                conversationMuted = true,
                isBlocked = false,
                preferences = prefs
            )
        )
        assertFalse(
            PushNotificationPolicy.shouldDisplayNotification(
                activeSessionUserId = "user-1",
                recipientUserId = "user-1",
                activeConversationId = null,
                targetConversationId = "conv-1",
                conversationMuted = false,
                isBlocked = false,
                preferences = prefs.copy(muted = true)
            )
        )
        assertFalse(
            PushNotificationPolicy.shouldDisplayNotification(
                activeSessionUserId = "user-1",
                recipientUserId = "user-1",
                activeConversationId = "conv-1",
                targetConversationId = "conv-1",
                conversationMuted = false,
                isBlocked = false,
                preferences = prefs
            )
        )
        assertTrue(
            PushNotificationPolicy.shouldDisplayNotification(
                activeSessionUserId = "user-1",
                recipientUserId = "user-1",
                activeConversationId = "conv-2",
                targetConversationId = "conv-1",
                conversationMuted = false,
                isBlocked = false,
                preferences = prefs
            )
        )
    }

    @Test
    fun formatDisplayPreview_respectsShowPreviewAndRedactsViewOnce() {
        assertEquals(
            "Hello there",
            PushNotificationPolicy.formatDisplayPreview("text", "Hello there", isViewOnce = false, showPreview = true)
        )
        assertEquals(
            "New message",
            PushNotificationPolicy.formatDisplayPreview("text", "Secret text", isViewOnce = false, showPreview = false)
        )
        assertEquals(
            "View once voice",
            PushNotificationPolicy.formatDisplayPreview("voice", "secret audio meta", isViewOnce = true, showPreview = true)
        )
        assertEquals(
            "GIF",
            PushNotificationPolicy.formatDisplayPreview("gif", "", isViewOnce = false, showPreview = true)
        )
    }

    @Test
    fun channelIdFor_selectsExpectedChannelForEverySoundVibrateCombo() {
        assertEquals(
            PushNotificationPolicy.CHANNEL_MESSAGES_SOUND_VIBRATE,
            PushNotificationPolicy.channelIdFor(soundEnabled = true, vibrateEnabled = true)
        )
        assertEquals(
            PushNotificationPolicy.CHANNEL_MESSAGES_SOUND_ONLY,
            PushNotificationPolicy.channelIdFor(soundEnabled = true, vibrateEnabled = false)
        )
        assertEquals(
            PushNotificationPolicy.CHANNEL_MESSAGES_VIBRATE_ONLY,
            PushNotificationPolicy.channelIdFor(soundEnabled = false, vibrateEnabled = true)
        )
        assertEquals(
            PushNotificationPolicy.CHANNEL_MESSAGES_SILENT,
            PushNotificationPolicy.channelIdFor(soundEnabled = false, vibrateEnabled = false)
        )
    }
}
