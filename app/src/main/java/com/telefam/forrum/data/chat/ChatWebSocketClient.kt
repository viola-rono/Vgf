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
                            serverTsEpochMs = obj.getLong("serverTsEpochMs")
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
            }
        }
    }
}
