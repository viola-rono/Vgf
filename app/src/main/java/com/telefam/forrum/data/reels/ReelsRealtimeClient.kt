package com.telefam.forrum.data.reels

import com.squareup.moshi.Moshi
import com.telefam.forrum.data.network.TelefamApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * Background authenticated WebSocket client for Reels live counts, follows,
 * profile pins, deletions, and reconnect cache-warming hints.
 */
class ReelsRealtimeClient(
    private val apiClient: TelefamApiClient,
    private val moshi: Moshi = Moshi.Builder().build()
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val deltaAdapter = moshi.adapter(ReelsWsDeltaDto::class.java)
    private val _deltas = MutableSharedFlow<ReelsWsDeltaDto>(extraBufferCapacity = 64)
    val deltas: SharedFlow<ReelsWsDeltaDto> = _deltas.asSharedFlow()

    @Volatile
    private var activeSocket: WebSocket? = null
    @Volatile
    private var shouldRun = false
    private var reconnectJob: Job? = null
    private var attempt = 0

    fun start() {
        if (shouldRun) return
        shouldRun = true
        attempt = 0
        connect()
    }

    fun stop() {
        shouldRun = false
        reconnectJob?.cancel()
        activeSocket?.close(1000, "closed")
        activeSocket = null
    }

    private fun connect() {
        if (!shouldRun) return
        val token = apiClient.currentAccessToken() ?: run {
            scheduleReconnect()
            return
        }
        val base = apiClient.apiBaseUrl.trimEnd('/')
        val wsUrl = when {
            base.startsWith("https://") -> "wss://${base.removePrefix("https://")}/v1/reels/ws"
            base.startsWith("http://") -> "ws://${base.removePrefix("http://")}/v1/reels/ws"
            else -> return
        }
        val req = Request.Builder()
            .url(wsUrl)
            .header("Authorization", "Bearer $token")
            .build()

        activeSocket = apiClient.createWebSocketClient().newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                attempt = 0
                scope.launch {
                    while (shouldRun && activeSocket === webSocket) {
                        delay(25_000L)
                        webSocket.send("PING")
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (text == "PONG") return
                runCatching { deltaAdapter.fromJson(text) }.getOrNull()?.let { delta ->
                    _deltas.tryEmit(delta)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (activeSocket === webSocket) activeSocket = null
                scheduleReconnect()
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (activeSocket === webSocket) activeSocket = null
                scheduleReconnect()
            }
        })
    }

    private fun scheduleReconnect() {
        if (!shouldRun) return
        reconnectJob?.cancel()
        val delayMs = (1_500L * (1L shl attempt.coerceAtMost(5))).coerceAtMost(30_000L)
        attempt++
        reconnectJob = scope.launch {
            delay(delayMs)
            connect()
        }
    }
}
