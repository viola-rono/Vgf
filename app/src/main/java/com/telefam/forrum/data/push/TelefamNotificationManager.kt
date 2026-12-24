package com.telefam.forrum.data.push

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

data class ChatDeepLinkTarget(
    val ownerUserId: String,
    val conversationId: String
)

/**
 * Manages grouped E2EE chat notifications on Android:
 * - Distinct channels matching Sound & Vibrate toggles across all OEMs
 * - MessagingStyle grouped by conversation with RemoteInput Reply + Mark as Read actions
 * - Lock-screen VISIBILITY_PUBLIC when Previews is on (user preference), VISIBILITY_PRIVATE when off
 * - View-Once content always redacted
 * - Complete cancellation on read, open, or logout
 */
object TelefamNotificationManager {

    const val EXTRA_DEEP_LINK_CONVERSATION_ID = "extra_chat_conversation_id"
    const val EXTRA_DEEP_LINK_OWNER_USER_ID = "extra_chat_owner_user_id"

    const val ACTION_REPLY = "com.telefam.forrum.action.NOTIFICATION_REPLY"
    const val ACTION_MARK_READ = "com.telefam.forrum.action.NOTIFICATION_MARK_READ"
    const val KEY_REPLY_TEXT = "key_telefam_reply_text"

    private const val SUMMARY_NOTIFICATION_ID = 900_001
    private const val GROUP_KEY_CHATS = "telefam_chats_group"
    private const val MAX_MESSAGES_PER_CONVERSATION = 6

    @Volatile
    var activeConversationId: String? = null

    private val _pendingDeepLink = MutableStateFlow<ChatDeepLinkTarget?>(null)
    val pendingDeepLink: StateFlow<ChatDeepLinkTarget?> = _pendingDeepLink.asStateFlow()

    private val conversationHistory = ConcurrentHashMap<String, MutableList<NotificationLine>>()

    private data class NotificationLine(
        val senderName: String,
        val text: String,
        val timestampMs: Long,
        val isSelf: Boolean
    )

    fun publishDeepLink(ownerUserId: String, conversationId: String) {
        if (ownerUserId.isNotBlank() && conversationId.isNotBlank()) {
            _pendingDeepLink.value = ChatDeepLinkTarget(ownerUserId, conversationId)
        }
    }

    fun consumeDeepLink() {
        _pendingDeepLink.value = null
    }

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = context.getSystemService(NotificationManager::class.java) ?: return
        val defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_COMMUNICATION_INSTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val channels = listOf(
            NotificationChannel(
                PushNotificationPolicy.CHANNEL_MESSAGES_SOUND_VIBRATE,
                context.getString(R.string.notif_channel_messages),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                setSound(defaultSound, audioAttrs)
                enableVibration(true)
                enableLights(true)
            },
            NotificationChannel(
                PushNotificationPolicy.CHANNEL_MESSAGES_SOUND_ONLY,
                context.getString(R.string.notif_channel_messages_sound),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                setSound(defaultSound, audioAttrs)
                enableVibration(false)
            },
            NotificationChannel(
                PushNotificationPolicy.CHANNEL_MESSAGES_VIBRATE_ONLY,
                context.getString(R.string.notif_channel_messages_vibrate),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                setSound(null, null)
                enableVibration(true)
            },
            NotificationChannel(
                PushNotificationPolicy.CHANNEL_MESSAGES_SILENT,
                context.getString(R.string.notif_channel_messages_silent),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setSound(null, null)
                enableVibration(false)
            }
        )
        mgr.createNotificationChannels(channels)
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return NotificationManagerCompat.from(context).areNotificationsEnabled()
        }
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun showChatNotification(
        context: Context,
        ownerUserId: String,
        conversationId: String,
        senderName: String,
        messageText: String,
        timestampMs: Long,
        showPreview: Boolean,
        soundEnabled: Boolean,
        vibrateEnabled: Boolean
    ) {
        if (!hasNotificationPermission(context)) return
        ensureChannels(context)

        val channelId = PushNotificationPolicy.channelIdFor(soundEnabled, vibrateEnabled)
        val notificationId = notificationIdFor(conversationId)

        val lines = conversationHistory.getOrPut(conversationId) { mutableListOf() }
        synchronized(lines) {
            lines.add(NotificationLine(senderName, messageText, timestampMs, isSelf = false))
            if (lines.size > MAX_MESSAGES_PER_CONVERSATION) {
                lines.removeAt(0)
            }
        }

        val selfPerson = Person.Builder().setName(context.getString(R.string.notif_you)).build()
        val style = NotificationCompat.MessagingStyle(selfPerson)
            .setConversationTitle(if (showPreview) senderName else context.getString(R.string.app_name))
        synchronized(lines) {
            for (line in lines) {
                val p = if (line.isSelf) selfPerson else Person.Builder().setName(
                    if (showPreview) line.senderName else context.getString(R.string.app_name)
                ).build()
                style.addMessage(line.text, line.timestampMs, p)
            }
        }

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_DEEP_LINK_CONVERSATION_ID, conversationId)
            putExtra(EXTRA_DEEP_LINK_OWNER_USER_ID, ownerUserId)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val replyRemoteInput = RemoteInput.Builder(KEY_REPLY_TEXT)
            .setLabel(context.getString(R.string.notif_action_reply))
            .build()
        val replyIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_REPLY
            putExtra(EXTRA_DEEP_LINK_CONVERSATION_ID, conversationId)
            putExtra(EXTRA_DEEP_LINK_OWNER_USER_ID, ownerUserId)
        }
        val replyPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId + 1,
            replyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        )
        val replyAction = NotificationCompat.Action.Builder(
            R.drawable.ic_stat_telefam,
            context.getString(R.string.notif_action_reply),
            replyPendingIntent
        )
            .addRemoteInput(replyRemoteInput)
            .setAllowGeneratedReplies(false)
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .build()

        val markReadIntent = Intent(context, NotificationActionReceiver::class.java).apply {
            action = ACTION_MARK_READ
            putExtra(EXTRA_DEEP_LINK_CONVERSATION_ID, conversationId)
            putExtra(EXTRA_DEEP_LINK_OWNER_USER_ID, ownerUserId)
        }
        val markReadPendingIntent = PendingIntent.getBroadcast(
            context,
            notificationId + 2,
            markReadIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val markReadAction = NotificationCompat.Action.Builder(
            R.drawable.ic_stat_telefam,
            context.getString(R.string.notif_action_mark_read),
            markReadPendingIntent
        )
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_MARK_AS_READ)
            .build()

        val redactedPublic = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_telefam)
            .setColor(ContextCompat.getColor(context, R.color.telefam_notification_accent))
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(context.getString(R.string.notif_new_message))
            .build()

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_stat_telefam)
            .setColor(ContextCompat.getColor(context, R.color.telefam_notification_accent))
            .setStyle(style)
            .setContentTitle(if (showPreview) senderName else context.getString(R.string.app_name))
            .setContentText(messageText)
            .setWhen(timestampMs)
            .setShowWhen(true)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setGroup(GROUP_KEY_CHATS)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setContentIntent(contentPendingIntent)
            .addAction(replyAction)
            .addAction(markReadAction)
            .setVisibility(
                if (showPreview) NotificationCompat.VISIBILITY_PUBLIC
                else NotificationCompat.VISIBILITY_PRIVATE
            )
            .setPublicVersion(redactedPublic)

        val mgr = NotificationManagerCompat.from(context)
        runCatching {
            mgr.notify(notificationId, builder.build())
            if (conversationHistory.size > 1) {
                val summary = NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(R.drawable.ic_stat_telefam)
                    .setColor(ContextCompat.getColor(context, R.color.telefam_notification_accent))
                    .setContentTitle(context.getString(R.string.app_name))
                    .setContentText("${conversationHistory.size} chats")
                    .setGroup(GROUP_KEY_CHATS)
                    .setGroupSummary(true)
                    .setAutoCancel(true)
                    .setVisibility(
                        if (showPreview) NotificationCompat.VISIBILITY_PUBLIC
                        else NotificationCompat.VISIBILITY_PRIVATE
                    )
                    .build()
                mgr.notify(SUMMARY_NOTIFICATION_ID, summary)
            }
        }
    }

    fun appendSentReplyFeedback(
        context: Context,
        ownerUserId: String,
        conversationId: String,
        replyText: String,
        queuedOffline: Boolean
    ) {
        if (!hasNotificationPermission(context)) return
        val lines = conversationHistory[conversationId] ?: return
        val suffix = if (queuedOffline) " (pending)" else ""
        synchronized(lines) {
            lines.add(NotificationLine(context.getString(R.string.notif_you), "$replyText$suffix", System.currentTimeMillis(), isSelf = true))
            if (lines.size > MAX_MESSAGES_PER_CONVERSATION) lines.removeAt(0)
        }
        val selfPerson = Person.Builder().setName(context.getString(R.string.notif_you)).build()
        val style = NotificationCompat.MessagingStyle(selfPerson)
        synchronized(lines) {
            for (line in lines) {
                val p = if (line.isSelf) selfPerson else Person.Builder().setName(line.senderName).build()
                style.addMessage(line.text, line.timestampMs, p)
            }
        }
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_DEEP_LINK_CONVERSATION_ID, conversationId)
            putExtra(EXTRA_DEEP_LINK_OWNER_USER_ID, ownerUserId)
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationIdFor(conversationId),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val updated = NotificationCompat.Builder(context, PushNotificationPolicy.CHANNEL_MESSAGES_SILENT)
            .setSmallIcon(R.drawable.ic_stat_telefam)
            .setColor(ContextCompat.getColor(context, R.color.telefam_notification_accent))
            .setStyle(style)
            .setAutoCancel(true)
            .setGroup(GROUP_KEY_CHATS)
            .setContentIntent(contentPendingIntent)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(notificationIdFor(conversationId), updated)
        }
    }

    fun cancelConversation(context: Context, conversationId: String) {
        conversationHistory.remove(conversationId)
        val mgr = NotificationManagerCompat.from(context)
        mgr.cancel(notificationIdFor(conversationId))
        if (conversationHistory.isEmpty()) {
            mgr.cancel(SUMMARY_NOTIFICATION_ID)
        }
    }

    fun cancelAllForLogout(context: Context) {
        activeConversationId = null
        conversationHistory.clear()
        _pendingDeepLink.value = null
        NotificationManagerCompat.from(context).cancelAll()
    }

    private fun notificationIdFor(conversationId: String): Int =
        10_000 + (conversationId.hashCode() and 0x0007_FFFF)
}
