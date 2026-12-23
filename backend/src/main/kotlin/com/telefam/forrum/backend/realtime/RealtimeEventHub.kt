package com.telefam.forrum.backend.realtime

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.atomic.AtomicLong

data class RealtimeEvent(
    val id: String,
    val event: String,
    val dataJson: String
)

/**
 * In-memory authenticated SSE fan-out hub scoped strictly by userId.
 * Caps concurrent streams per user to prevent resource exhaustion.
 * Clients fall back to REST snapshots on reconnect.
 */
class RealtimeEventHub(
    private val maxConnectionsPerUser: Int = 5
) {
    private val sequence = AtomicLong(1L)
    private val subscribers = ConcurrentHashMap<UUID, CopyOnWriteArraySet<Channel<RealtimeEvent>>>()

    fun subscribe(userId: UUID): Channel<RealtimeEvent> {
        val channel = Channel<RealtimeEvent>(
            capacity = 32,
            onBufferOverflow = BufferOverflow.DROP_OLDEST
        )
        val bucket = subscribers.computeIfAbsent(userId) { CopyOnWriteArraySet() }
        synchronized(bucket) {
            while (bucket.size >= maxConnectionsPerUser) {
                val oldest = bucket.firstOrNull() ?: break
                bucket.remove(oldest)
                oldest.close()
            }
            bucket.add(channel)
        }
        return channel
    }

    fun unsubscribe(userId: UUID, channel: Channel<RealtimeEvent>) {
        val bucket = subscribers[userId] ?: return
        synchronized(bucket) {
            bucket.remove(channel)
            if (bucket.isEmpty()) {
                subscribers.remove(userId, bucket)
            }
        }
        channel.close()
    }

    fun publishToUsers(userIds: Collection<UUID>, event: String, dataJson: String) {
        val uniqueUsers = userIds.toSet()
        if (uniqueUsers.isEmpty()) return
        val evt = RealtimeEvent(
            id = sequence.getAndIncrement().toString(),
            event = event,
            dataJson = dataJson
        )
        for (uid in uniqueUsers) {
            val bucket = subscribers[uid] ?: continue
            for (ch in bucket) {
                ch.trySend(evt)
            }
        }
    }

    fun publishBroadcast(event: String, dataJson: String) {
        val evt = RealtimeEvent(
            id = sequence.getAndIncrement().toString(),
            event = event,
            dataJson = dataJson
        )
        for (bucket in subscribers.values) {
            for (ch in bucket) {
                ch.trySend(evt)
            }
        }
    }
}
