package com.telefam.forrum.data.push

data class NotificationPreferences(
    val muted: Boolean = false,
    val showPreview: Boolean = true,
    val soundEnabled: Boolean = true,
    val vibrateEnabled: Boolean = true
)

data class IncomingPushEnvelopeData(
    val recipientUserId: String,
    val conversationId: String,
    val messageId: String,
    val clientMessageId: String,
    val senderId: String,
    val senderDeviceId: String,
    val senderName: String,
    val senderAvatarUrl: String?,
    val messageType: Int,
    val contentKind: String,
    val ciphertextB64: String?,
    val requiresFetch: Boolean,
    val replyToId: String?,
    val isViewOnce: Boolean,
    val serverTsEpochMs: Long,
    val showPreview: Boolean,
    val soundEnabled: Boolean,
    val vibrateEnabled: Boolean,
    val unreadCount: Int
)

/**
 * Pure policy layer governing E2EE notification visibility, redaction, and cross-account isolation.
 * Unit-tested directly on the JVM without requiring Android runtime dependencies.
 */
object PushNotificationPolicy {

    fun parsePayloadMap(data: Map<String, String>): IncomingPushEnvelopeData? {
        if (data["event"] != "chat_message") return null
        val recipientUserId = data["recipientUserId"].orEmpty().trim()
        val conversationId = data["conversationId"].orEmpty().trim()
        val messageId = data["messageId"].orEmpty().trim()
        val clientMessageId = data["clientMessageId"].orEmpty().trim()
        val senderId = data["senderId"].orEmpty().trim()
        val senderDeviceId = data["senderDeviceId"].orEmpty().trim()
        if (recipientUserId.isEmpty() || conversationId.isEmpty() || messageId.isEmpty() ||
            clientMessageId.isEmpty() || senderId.isEmpty() || senderDeviceId.isEmpty()
        ) {
            return null
        }
        return IncomingPushEnvelopeData(
            recipientUserId = recipientUserId,
            conversationId = conversationId,
            messageId = messageId,
            clientMessageId = clientMessageId,
            senderId = senderId,
            senderDeviceId = senderDeviceId,
            senderName = data["senderName"]?.trim()?.ifBlank { "Telefam" } ?: "Telefam",
            senderAvatarUrl = data["senderAvatarUrl"]?.takeIf { it.startsWith("https://") },
            messageType = data["messageType"]?.toIntOrNull() ?: 2,
            contentKind = data["contentKind"]?.trim()?.ifBlank { "text" } ?: "text",
            ciphertextB64 = data["ciphertextB64"]?.takeIf { it.isNotBlank() },
            requiresFetch = data["requiresFetch"]?.equals("true", ignoreCase = true) == true,
            replyToId = data["replyToId"]?.takeIf { it.isNotBlank() },
            isViewOnce = data["isViewOnce"]?.equals("true", ignoreCase = true) == true,
            serverTsEpochMs = data["serverTsEpochMs"]?.toLongOrNull() ?: System.currentTimeMillis(),
            showPreview = data["showPreview"]?.toBooleanStrictOrNull() ?: true,
            soundEnabled = data["soundEnabled"]?.toBooleanStrictOrNull() ?: true,
            vibrateEnabled = data["vibrateEnabled"]?.toBooleanStrictOrNull() ?: true,
            unreadCount = (data["unreadCount"]?.toIntOrNull() ?: 1).coerceAtLeast(1)
        )
    }

    fun shouldDisplayNotification(
        activeSessionUserId: String?,
        recipientUserId: String,
        activeConversationId: String?,
        targetConversationId: String,
        conversationMuted: Boolean,
        isBlocked: Boolean,
        preferences: NotificationPreferences
    ): Boolean {
        if (activeSessionUserId.isNullOrBlank()) return false
        // Strict multi-account guard: never display pushes addressed to another account.
        if (activeSessionUserId != recipientUserId) return false
        if (isBlocked) return false
        if (conversationMuted || preferences.muted) return false
        // Suppress banners for the exact conversation currently open on screen.
        if (!activeConversationId.isNullOrBlank() && activeConversationId == targetConversationId) return false
        return true
    }

    fun formatDisplayPreview(
        contentKind: String,
        decryptedText: String,
        isViewOnce: Boolean,
        showPreview: Boolean
    ): String {
        if (!showPreview) return "New message"
        if (isViewOnce) return "View once voice"
        return when (contentKind.lowercase()) {
            "gif" -> "GIF"
            "sticker" -> "Sticker"
            "clip" -> "Clip"
            "voice" -> "Voice message"
            "voice_view_once" -> "View once voice"
            else -> decryptedText.trim().ifBlank { "New message" }.take(240)
        }
    }

    fun channelIdFor(soundEnabled: Boolean, vibrateEnabled: Boolean): String = when {
        soundEnabled && vibrateEnabled -> CHANNEL_MESSAGES_SOUND_VIBRATE
        soundEnabled && !vibrateEnabled -> CHANNEL_MESSAGES_SOUND_ONLY
        !soundEnabled && vibrateEnabled -> CHANNEL_MESSAGES_VIBRATE_ONLY
        else -> CHANNEL_MESSAGES_SILENT
    }

    const val CHANNEL_MESSAGES_SOUND_VIBRATE = "telefam_messages_sv_v1"
    const val CHANNEL_MESSAGES_SOUND_ONLY = "telefam_messages_s_v1"
    const val CHANNEL_MESSAGES_VIBRATE_ONLY = "telefam_messages_v_v1"
    const val CHANNEL_MESSAGES_SILENT = "telefam_messages_silent_v1"
}
