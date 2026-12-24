package com.telefam.forrum.backend.chat

import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe multi-device WebSocket registry for real-time E2EE ciphertext delivery,
 * typing indicators, online presence, and read/view-once sync.
 */
class ChatWebSocketHub {
    private data class SocketEntry(
        val id: UUID = UUID.randomUUID(),
        val userId: UUID,
        val deviceId: String,
        val session: WebSocketSession,
        val sendMutex: Mutex = Mutex()
    )

    private val userSockets = ConcurrentHashMap<UUID, MutableList<SocketEntry>>()

    fun register(userId: UUID, deviceId: String, session: WebSocketSession): UUID {
        val entry = SocketEntry(userId = userId, deviceId = deviceId, session = session)
        userSockets.compute(userId) { _, existing ->
            val list = existing ?: mutableListOf()
            list.add(entry)
            list
        }
        return entry.id
    }

    fun unregister(userId: UUID, socketId: UUID) {
        userSockets.computeIfPresent(userId) { _, list ->
            list.removeAll { it.id == socketId }
            if (list.isEmpty()) null else list
        }
    }

    fun isUserOnline(userId: UUID): Boolean =
        !userSockets[userId].isNullOrEmpty()

    suspend fun sendToDevice(userId: UUID, deviceId: String, jsonPayload: String) {
        val targets = userSockets[userId]?.filter { it.deviceId == deviceId }.orEmpty()
        deliver(targets, jsonPayload)
    }

    suspend fun sendToUser(userId: UUID, jsonPayload: String, excludeDeviceId: String? = null) {
        val targets = userSockets[userId]?.filter {
            excludeDeviceId == null || it.deviceId != excludeDeviceId
        }.orEmpty()
        deliver(targets, jsonPayload)
    }

    private suspend fun deliver(targets: List<SocketEntry>, jsonPayload: String) {
        for (entry in targets) {
            runCatching {
                entry.sendMutex.withLock {
                    entry.session.send(Frame.Text(jsonPayload))
                }
            }.onFailure {
                unregister(entry.userId, entry.id)
            }
        }
    }
}
