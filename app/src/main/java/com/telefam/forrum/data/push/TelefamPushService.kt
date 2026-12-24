package com.telefam.forrum.data.push

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.telefam.forrum.data.chat.ChatRepository
import com.telefam.forrum.data.chat.SignalProtocolManager
import com.telefam.forrum.data.chat.TelefamChatDatabase
import com.telefam.forrum.data.network.TelefamApiClient
import com.telefam.forrum.data.preferences.AppPreferences
import com.telefam.forrum.data.security.SecureSessionStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/**
 * Receives high-priority data-only FCM HTTP v1 encrypted wake-up pushes.
 * Strictly decrypts locally using libsignal PQXDH / Double Ratchet before showing any notification.
 */
class TelefamPushService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        runBlocking {
            PushTokenRegistrar.uploadToken(applicationContext, token)
        }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        super.onMessageReceived(message)
        val payload = PushNotificationPolicy.parsePayloadMap(message.data) ?: return

        val sessionStore = SecureSessionStore.getInstance(applicationContext)
        val session = sessionStore.reloadFromDisk() ?: return
        if (session.userId != payload.recipientUserId) {
            // Never process or display alerts addressed to a different account.
            return
        }

        runBlocking {
            val prefsStore = AppPreferences(applicationContext)
            val localPrefs = prefsStore.getNotificationPreferences(session.userId).first()
            val mergedPrefs = NotificationPreferences(
                muted = localPrefs.muted,
                showPreview = localPrefs.showPreview,
                soundEnabled = localPrefs.soundEnabled,
                vibrateEnabled = localPrefs.vibrateEnabled
            )

            val db = TelefamChatDatabase.getInstance(applicationContext)
            val localConv = db.conversationDao().getById(session.userId, payload.conversationId)
            val isMuted = localConv?.isMuted ?: false
            val isBlocked = localConv?.isBlocked ?: false

            val apiClient = TelefamApiClient(sessionStore)
            val signal = SignalProtocolManager(applicationContext)
            val chatRepo = ChatRepository(
                context = applicationContext,
                chatApi = apiClient.chatApi,
                db = db,
                signal = signal,
                sessionStore = sessionStore,
                wsBaseUrl = apiClient.apiBaseUrl
            )

            val ciphertextB64 = if (!payload.requiresFetch && !payload.ciphertextB64.isNullOrBlank()) {
                payload.ciphertextB64
            } else {
                runCatching {
                    val resp = apiClient.chatApi.getMessageEnvelope(payload.messageId)
                    if (resp.isSuccessful) resp.body()?.ciphertextB64 else null
                }.getOrNull()
            }

            var decryptedMessage = if (!ciphertextB64.isNullOrBlank()) {
                chatRepo.processIncomingEnvelopeFromPush(
                    ownerId = session.userId,
                    conversationId = payload.conversationId,
                    serverId = payload.messageId,
                    clientMessageId = payload.clientMessageId,
                    senderId = payload.senderId,
                    senderDeviceId = payload.senderDeviceId,
                    messageType = payload.messageType,
                    contentKind = payload.contentKind,
                    ciphertextB64 = ciphertextB64,
                    replyToId = payload.replyToId,
                    isViewOnce = payload.isViewOnce,
                    serverTsEpochMs = payload.serverTsEpochMs
                )
            } else {
                null
            }

            if (decryptedMessage == null && localConv == null) {
                // Keep conversation summary fresh so reply/open works immediately.
                runCatching { chatRepo.refreshConversations(session.userId) }
            }

            val shouldShow = PushNotificationPolicy.shouldDisplayNotification(
                activeSessionUserId = session.userId,
                recipientUserId = payload.recipientUserId,
                activeConversationId = TelefamNotificationManager.activeConversationId,
                targetConversationId = payload.conversationId,
                conversationMuted = isMuted,
                isBlocked = isBlocked,
                preferences = mergedPrefs
            )
            if (!shouldShow) return@runBlocking

            val displayText = PushNotificationPolicy.formatDisplayPreview(
                contentKind = decryptedMessage?.contentKind ?: payload.contentKind,
                decryptedText = decryptedMessage?.bodyText.orEmpty(),
                isViewOnce = decryptedMessage?.isViewOnce ?: payload.isViewOnce,
                showPreview = mergedPrefs.showPreview
            )
            val senderLabel = localConv?.effectiveDisplayName?.takeIf { it.isNotBlank() } ?: payload.senderName

            TelefamNotificationManager.showChatNotification(
                context = applicationContext,
                ownerUserId = session.userId,
                conversationId = payload.conversationId,
                senderName = senderLabel,
                messageText = displayText,
                timestampMs = decryptedMessage?.timestampEpochMs ?: payload.serverTsEpochMs,
                showPreview = mergedPrefs.showPreview,
                soundEnabled = mergedPrefs.soundEnabled,
                vibrateEnabled = mergedPrefs.vibrateEnabled
            )
        }
    }
}
