package com.telefam.forrum.data.realtime

import com.example.BuildConfig
import com.telefam.forrum.data.security.SecureSessionStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

sealed interface RealtimeSocialEvent {
    data class FollowChanged(
        val actorUserId: String,
        val targetUserId: String,
        val relationship: String
    ) : RealtimeSocialEvent

    data class CountsUpdated(
        val userId: String,
        val followersCount: Long,
        val followingCount: Long,
        val subscribersCount: Long
    ) : RealtimeSocialEvent

    data class NicknameUpdated(
        val targetUserId: String,
        val nickname: String?
    ) : RealtimeSocialEvent

    data class BlockChanged(
        val blockerId: String,
        val targetUserId: String,
        val blocked: Boolean
    ) : RealtimeSocialEvent

    data class ProfileUpdated(val userId: String) : RealtimeSocialEvent

    data class BackgroundsUpdated(val userId: String) : RealtimeSocialEvent

    data object Reconnected : RealtimeSocialEvent
}

/**
 * Authenticated OkHttp Server-Sent Events (SSE) stream reader with exponential backoff reconnect.
 * Uses zero extra third-party SDKs and cancels cleanly when unsubscribed or signed out.
 */
class TelefamRealtimeClient(
    private val sessionStore: SecureSessionStore,
    private val baseUrl: String = normalizeBaseUrl(BuildConfig.TELEFAM_API_BASE_URL)
) {
    private val sseClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    fun observeEvents(): Flow<RealtimeSocialEvent> = flow {
        var backoffMs = 2_000L
        var hasConnectedOnce = false

        while (currentCoroutineContext().isActive) {
            val session = sessionStore.currentSession()
            if (session == null || session.accessToken.isBlank()) {
                delay(5_000L)
                continue
            }

            val streamUrl = "${baseUrl}v1/events/stream"
            val request = Request.Builder()
                .url(streamUrl)
                .header("Accept", "text/event-stream")
                .header("Cache-Control", "no-cache")
                .header("Authorization", "Bearer ${session.accessToken}")
                .header("X-Device-Id", sessionStore.getOrCreateDeviceId())
                .header("X-Client-Platform", "android")
                .get()
                .build()

            try {
                sseClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        if (response.code == 401 || response.code == 403) {
                            delay(10_000L)
                        } else {
                            delay(backoffMs)
                            backoffMs = (backoffMs * 2L).coerceAtMost(30_000L)
                        }
                        return@use
                    }

                    backoffMs = 2_000L
                    if (hasConnectedOnce) {
                        emit(RealtimeSocialEvent.Reconnected)
                    }
                    hasConnectedOnce = true

                    val source = response.body?.source() ?: return@use
                    var currentEvent = ""
                    val dataBuffer = StringBuilder()

                    while (currentCoroutineContext().isActive && !source.exhausted()) {
                        val line = source.readUtf8Line() ?: break
                        when {
                            line.startsWith(":") -> Unit
                            line.startsWith("event:") -> {
                                currentEvent = line.removePrefix("event:").trim()
                            }
                            line.startsWith("data:") -> {
                                if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                                dataBuffer.append(line.removePrefix("data:").trim())
                            }
                            line.isEmpty() -> {
                                if (currentEvent.isNotEmpty() && dataBuffer.isNotEmpty()) {
                                    parseEvent(currentEvent, dataBuffer.toString())?.let { emit(it) }
                                }
                                currentEvent = ""
                                dataBuffer.setLength(0)
                            }
                        }
                    }
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: IOException) {
                delay(backoffMs)
                backoffMs = (backoffMs * 2L).coerceAtMost(30_000L)
            } catch (_: Exception) {
                delay(backoffMs)
                backoffMs = (backoffMs * 2L).coerceAtMost(30_000L)
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun parseEvent(event: String, dataJson: String): RealtimeSocialEvent? {
        return runCatching {
            when (event) {
                "follow_changed" -> {
                    val obj = JSONObject(dataJson)
                    RealtimeSocialEvent.FollowChanged(
                        actorUserId = obj.optString("actorUserId"),
                        targetUserId = obj.optString("targetUserId"),
                        relationship = obj.optString("relationship")
                    )
                }
                "counts_updated" -> {
                    val obj = JSONObject(dataJson)
                    RealtimeSocialEvent.CountsUpdated(
                        userId = obj.optString("userId"),
                        followersCount = obj.optLong("followersCount", 0L),
                        followingCount = obj.optLong("followingCount", 0L),
                        subscribersCount = obj.optLong("subscribersCount", 0L)
                    )
                }
                "nickname_updated" -> {
                    val obj = JSONObject(dataJson)
                    val nick = obj.optString("nickname").takeIf { it.isNotBlank() }
                    RealtimeSocialEvent.NicknameUpdated(
                        targetUserId = obj.optString("targetUserId"),
                        nickname = nick
                    )
                }
                "block_changed" -> {
                    val obj = JSONObject(dataJson)
                    RealtimeSocialEvent.BlockChanged(
                        blockerId = obj.optString("blockerId"),
                        targetUserId = obj.optString("targetUserId"),
                        blocked = obj.optBoolean("blocked", false)
                    )
                }
                "profile_updated" -> {
                    val obj = JSONObject(dataJson)
                    val uid = obj.optString("userId")
                    if (uid.isNotBlank()) RealtimeSocialEvent.ProfileUpdated(uid) else null
                }
                "backgrounds_updated" -> {
                    val obj = JSONObject(dataJson)
                    val uid = obj.optString("userId")
                    if (uid.isNotBlank()) RealtimeSocialEvent.BackgroundsUpdated(uid) else null
                }
                else -> null
            }
        }.getOrNull()
    }

    companion object {
        private fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().ifEmpty { "https://api.telefam.app/" }
            val uri = runCatching { URI(trimmed) }.getOrNull()
            val valid = uri != null && (uri.scheme == "https" || (BuildConfig.DEBUG && uri.scheme == "http"))
            val safe = if (valid) trimmed else "https://api.telefam.app/"
            return if (safe.endsWith("/")) safe else "$safe/"
        }
    }
}
