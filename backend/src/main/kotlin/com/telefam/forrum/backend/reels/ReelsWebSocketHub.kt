package com.telefam.forrum.backend.reels

import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Authenticated multi-device WebSocket hub for real-time Reels deltas
 * (likes, views, saves, shares, follows, profile pins, edits, deletions)
 * and weak-network reconnect cache-warming hints.
 */
class ReelsWebSocketHub(
    private val maxSocketsPerUser: Int = 4
) {
    private data class SocketEntry(
        val id: UUID = UUID.randomUUID(),
        val userId: UUID,
        val session: WebSocketSession,
        val sendMutex: Mutex = Mutex()
    )

    private val userSockets = ConcurrentHashMap<UUID, MutableList<SocketEntry>>()

    fun register(userId: UUID, session: WebSocketSession): UUID {
        val entry = SocketEntry(userId = userId, session = session)
        userSockets.compute(userId) { _, existing ->
            val list = existing ?: mutableListOf()
            while (list.size >= maxSocketsPerUser) {
                list.removeAt(0)
            }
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

    suspend fun sendToUser(userId: UUID, jsonPayload: String) {
        val targets = userSockets[userId].orEmpty().toList()
        deliver(targets, jsonPayload)
    }

    suspend fun broadcast(jsonPayload: String) {
        val allTargets = userSockets.values.flatMap { it.toList() }
        deliver(allTargets, jsonPayload)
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
