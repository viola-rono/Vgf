package com.telefam.forrum.data.chat

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Resilient authenticated WebSocket client for instant E2EE chat delivery,
 * typing indicators, and View-Once consumption sync with exponential backoff.
 */
class ChatWebSocketClient(
    private val baseUrl: String,
    private val tokenProvider: () -> String?,
    private val deviceIdProvider: () -> String,
    private val scope: CoroutineScope
) {
    private val client = OkHttpClient.Builder()
        .pingInterval(25, TimeUnit.SECONDS)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    private val _events = MutableSharedFlow<ChatRealtimeEvent>(extraBufferCapacity = 64)
    val events: SharedFlow<ChatRealtimeEvent> = _events.asSharedFlow()

    @Volatile
    private var activeSocket: WebSocket? = null
    private var connectJob: Job? = null
    private var lastTypingSentMs: Long = 0L

    fun start() {
        if (connectJob?.isActive == true) return
        connectJob = scope.launch(Dispatchers.IO) {
            var backoffMs = 2_000L
            while (isActive) {
                val token = tokenProvider()?.takeIf { it.isNotBlank() }
                if (token == null) {
                    delay(5_000L)
                    continue
                }
                val wsUrl = baseUrl
                    .trimEnd('/')
                    .replaceFirst("https://", "wss://")
                    .replaceFirst("http://", "ws://") + "/v1/ws/chat"
                val req = Request.Builder()
                    .url(wsUrl)
                    .addHeader("Authorization", "Bearer $token")
                    .addHeader("X-Device-Id", deviceIdProvider())
                    .build()

                var closed = false
                val socket = client.newWebSocket(req, object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        backoffMs = 2_000L
                        _events.tryEmit(ChatRealtimeEvent.Connected)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        parseAndEmit(text)
                    }

                    override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                        closed = true
                    }

                    override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                        closed = true
                    }
                })
                activeSocket = socket
                while (isActive && !closed) {
                    delay(1_000L)
                }
                activeSocket = null
                delay(backoffMs)
                backoffMs = (backoffMs * 2).coerceAtMost(30_000L)
            }
        }
    }

    fun stop() {
        connectJob?.cancel()
        connectJob = null
        activeSocket?.close(1000, "closed")
        activeSocket = null
    }

    fun sendTyping(recipientUserId: String, isTyping: Boolean) {
        val now = System.currentTimeMillis()
        if (isTyping && now - lastTypingSentMs < 2_500L) return
        lastTypingSentMs = now
        val payload = JSONObject()
            .put("type", "typing")
            .put("recipientUserId", recipientUserId)
            .put("isTyping", isTyping)
            .toString()
        activeSocket?.send(payload)
    }

    private fun parseAndEmit(raw: String) {
        runCatching {
            val obj = JSONObject(raw)
            when (obj.optString("event")) {
                "chat_message" -> {
                    _events.tryEmit(
                        ChatRealtimeEvent.IncomingEnvelope(
                            conversationId = obj.getString("conversationId"),
                            messageId = obj.getString("messageId"),
                            clientMessageId = obj.getString("clientMessageId"),
                            senderId = obj.getString("senderId"),
                            senderDeviceId = obj.getString("senderDeviceId"),
                            messageType = obj.getInt("messageType"),
                            contentKind = obj.optString("contentKind", "text"),
                            ciphertextB64 = obj.getString("ciphertextB64"),
                            replyToId = obj.optString("replyToId").takeIf { it.isNotBlank() && it != "null" },
                            isViewOnce = obj.optBoolean("isViewOnce", false),
                            serverTsEpochMs = obj.getLong("serverTsEpochMs"),
                            forwardedFromUserId = obj.optString("forwardedFromUserId").takeIf { it.isNotBlank() && it != "null" },
                            forwardedFromName = obj.optString("forwardedFromName").takeIf { it.isNotBlank() && it != "null" },
                            forwardedFromAvatarUrl = obj.optString("forwardedFromAvatarUrl").takeIf { it.isNotBlank() && it != "null" }
                        )
                    )
                }
                "typing" -> {
                    _events.tryEmit(
                        ChatRealtimeEvent.Typing(
                            senderId = obj.getString("senderId"),
                            isTyping = obj.optBoolean("isTyping", false)
                        )
                    )
                }
                "view_once_consumed" -> {
                    _events.tryEmit(ChatRealtimeEvent.ViewOnceConsumed(obj.getString("messageId")))
                }
                "message_request" -> {
                    _events.tryEmit(
                        ChatRealtimeEvent.MessageRequest(
                            conversationId = obj.getString("conversationId"),
                            pendingRequestCount = obj.optInt("pendingRequestCount", 0)
                        )
                    )
                }
                "message_request_resolved" -> {
                    _events.tryEmit(
                        ChatRealtimeEvent.MessageRequestResolved(
                            conversationId = obj.getString("conversationId"),
                            action = obj.optString("action", ""),
                            pendingRequestCount = obj.optInt("pendingRequestCount", 0)
                        )
                    )
                }
                "request_accepted" -> {
                    _events.tryEmit(
                        ChatRealtimeEvent.RequestAccepted(
                            conversationId = obj.getString("conversationId"),
                            peerUserId = obj.optString("peerUserId", "")
                        )
                    )
                }
                "read_receipt" -> {
                    _events.tryEmit(
                        ChatRealtimeEvent.ReadReceipt(
                            conversationId = obj.getString("conversationId"),
                            readerId = obj.optString("readerId", ""),
                            readUpToEpochMs = obj.optLong("readUpToEpochMs", 0L)
                        )
                    )
                }
                "delivery_receipt" -> {
                    _events.tryEmit(
                        ChatRealtimeEvent.DeliveryReceipt(
                            conversationId = obj.getString("conversationId"),
                            recipientId = obj.optString("recipientId", ""),
                            deliveredUpToEpochMs = obj.optLong("deliveredUpToEpochMs", 0L)
                        )
                    )
                }
                "message_reaction" -> {
                    val arr = obj.optJSONArray("reactions")
                    val reactions = buildList {
                        if (arr != null) {
                            for (i in 0 until arr.length()) {
                                val r = arr.optJSONObject(i) ?: continue
                                add(MessageReactionItem(r.optString("userId"), r.optString("emoji")))
                            }
                        }
                    }
                    _events.tryEmit(
                        ChatRealtimeEvent.MessageReaction(
                            conversationId = obj.getString("conversationId"),
                            clientMessageId = obj.getString("clientMessageId"),
                            reactions = reactions
                        )
                    )
                }
                "message_edited" -> {
                    _events.tryEmit(
                        ChatRealtimeEvent.MessageEdited(
                            conversationId = obj.getString("conversationId"),
                            clientMessageId = obj.getString("clientMessageId"),
                            senderId = obj.optString("senderId", ""),
                            senderDeviceId = obj.optString("senderDeviceId", ""),
                            messageType = if (obj.has("messageType")) obj.optInt("messageType") else null,
                            ciphertextB64 = obj.optString("ciphertextB64").takeIf { it.isNotBlank() && it != "null" },
                            editedAtEpochMs = obj.optLong("editedAtEpochMs", System.currentTimeMillis())
                        )
                    )
                }
                "message_pinned", "message_unpinned" -> {
                    _events.tryEmit(
                        ChatRealtimeEvent.MessagePinnedUpdate(
                            conversationId = obj.getString("conversationId"),
                            activePins = parsePinArray(obj.optJSONArray("activePins"))
                        )
                    )
                }
                "message_deleted_for_me" -> {
                    _events.tryEmit(
                        ChatRealtimeEvent.MessageDeletedForMe(
                            conversationId = obj.getString("conversationId"),
                            clientMessageId = obj.getString("clientMessageId")
                        )
                    )
                }
                "message_unsent" -> {
                    _events.tryEmit(
                        ChatRealtimeEvent.MessageUnsent(
                            conversationId = obj.getString("conversationId"),
                            clientMessageId = obj.getString("clientMessageId"),
                            senderId = obj.optString("senderId", ""),
                            unsentAtEpochMs = obj.optLong("unsentAtEpochMs", System.currentTimeMillis()),
                            recipientUnreadCount = if (obj.has("recipientUnreadCount")) obj.optInt("recipientUnreadCount") else null,
                            unreadCountDelta = obj.optInt("unreadCountDelta", 0),
                            activePins = parsePinArray(obj.optJSONArray("activePins"))
                        )
                    )
                }
            }
        }
    }

    private fun parsePinArray(arr: org.json.JSONArray?): List<PinnedMessageSummary> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val mid = p.optString("clientMessageId")
                if (mid.isNotBlank()) {
                    add(
                        PinnedMessageSummary(
                            conversationId = p.optString("conversationId"),
                            clientMessageId = mid,
                            contentKind = p.optString("contentKind", "text"),
                            pinnedByUserId = p.optString("pinnedByUserId").takeIf { it.isNotBlank() && it != "null" },
                            pinnedAtEpochMs = p.optLong("pinnedAtEpochMs", 0L)
                        )
                    )
                }
            }
        }
    }
}
