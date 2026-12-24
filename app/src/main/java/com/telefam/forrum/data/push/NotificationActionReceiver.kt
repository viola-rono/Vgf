package com.telefam.forrum.data.push

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import com.telefam.forrum.data.chat.ChatRepository
import com.telefam.forrum.data.chat.MessageContentKind
import com.telefam.forrum.data.chat.MessageDeliveryState
import com.telefam.forrum.data.chat.SignalProtocolManager
import com.telefam.forrum.data.chat.TelefamChatDatabase
import com.telefam.forrum.data.network.TelefamApiClient
import com.telefam.forrum.data.security.SecureSessionStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles inline notification actions strictly bound to the active authenticated account:
 * - Reply: encrypts text client-side via Signal PQXDH/Double Ratchet, sends immediately,
 *   or queues in ChatOutboxWorker when offline.
 * - Mark as Read: clears local unread, cancels notification group, posts read watermark to server.
 */
class NotificationActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val conversationId = intent.getStringExtra(TelefamNotificationManager.EXTRA_DEEP_LINK_CONVERSATION_ID)
            ?.trim().orEmpty()
        val ownerUserId = intent.getStringExtra(TelefamNotificationManager.EXTRA_DEEP_LINK_OWNER_USER_ID)
            ?.trim().orEmpty()
        if (conversationId.isEmpty() || ownerUserId.isEmpty()) return

        val appCtx = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val sessionStore = SecureSessionStore.getInstance(appCtx)
                val session = sessionStore.reloadFromDisk() ?: run {
                    TelefamNotificationManager.cancelConversation(appCtx, conversationId)
                    return@launch
                }
                if (session.userId != ownerUserId) {
                    // Reject stale notification actions after account switch/logout.
                    TelefamNotificationManager.cancelConversation(appCtx, conversationId)
                    return@launch
                }

                val db = TelefamChatDatabase.getInstance(appCtx)
                val apiClient = TelefamApiClient(sessionStore)
                val signal = SignalProtocolManager(appCtx)
                val chatRepo = ChatRepository(
                    context = appCtx,
                    chatApi = apiClient.chatApi,
                    db = db,
                    signal = signal,
                    sessionStore = sessionStore,
                    wsBaseUrl = apiClient.apiBaseUrl
                )

                when (action) {
                    TelefamNotificationManager.ACTION_MARK_READ -> {
                        chatRepo.markConversationRead(session.userId, conversationId)
                        TelefamNotificationManager.cancelConversation(appCtx, conversationId)
                    }

                    TelefamNotificationManager.ACTION_REPLY -> {
                        val replyText = RemoteInput.getResultsFromIntent(intent)
                            ?.getCharSequence(TelefamNotificationManager.KEY_REPLY_TEXT)
                            ?.toString()
                            ?.trim()
                            .orEmpty()
                        if (replyText.isEmpty() || replyText.length > 4000) return@launch

                        var conv = db.conversationDao().getById(session.userId, conversationId)
                        if (conv == null) {
                            chatRepo.refreshConversations(session.userId)
                            conv = db.conversationDao().getById(session.userId, conversationId)
                        }
                        if (conv == null || conv.isBlocked) return@launch

                        val sent = chatRepo.sendMessageOfflineFirst(
                            ownerUserId = session.userId,
                            conversation = conv,
                            kind = MessageContentKind.TEXT,
                            text = replyText
                        )
                        chatRepo.markConversationRead(session.userId, conversationId)
                        TelefamNotificationManager.appendSentReplyFeedback(
                            context = appCtx,
                            ownerUserId = session.userId,
                            conversationId = conversationId,
                            replyText = replyText,
                            queuedOffline = sent.deliveryState == MessageDeliveryState.PENDING_OFFLINE.wireValue
                        )
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
