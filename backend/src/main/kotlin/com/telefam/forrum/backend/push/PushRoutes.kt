package com.telefam.forrum.backend.push

import com.telefam.forrum.backend.ApiErrorResponse
import com.telefam.forrum.backend.auth.AuthDatabase
import com.telefam.forrum.backend.auth.RateLimitDecision
import com.telefam.forrum.backend.security.CryptoService
import com.telefam.forrum.backend.security.JwtService
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.header
import io.ktor.server.request.receive
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Routing
import io.ktor.server.routing.delete
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
data class RegisterPushTokenRequest(
    val platform: String,
    val token: String,
    val sandbox: Boolean = false,
    val appVersion: String = ""
)

@Serializable
data class NotificationPreferencesDto(
    val muted: Boolean = false,
    val showPreview: Boolean = true,
    val soundEnabled: Boolean = true,
    val vibrateEnabled: Boolean = true
)

fun Routing.installPushRoutes(
    authDb: AuthDatabase,
    pushDb: PushDatabase,
    jwtService: JwtService,
    crypto: CryptoService
) {
    suspend fun authAndDevice(call: ApplicationCall): Pair<UUID, String>? {
        val header = call.request.header(HttpHeaders.Authorization)?.trim().orEmpty()
        if (!header.startsWith("Bearer ")) {
            call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Session expired."))
            return null
        }
        val claims = jwtService.verifyAccessClaims(header.removePrefix("Bearer ").trim()) ?: run {
            call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("UNAUTHORIZED", "Session expired."))
            return null
        }
        val deviceId = call.request.header("X-Device-Id")?.trim().orEmpty()
        if (deviceId.length < 16 || deviceId.length > 128) {
            call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_DEVICE", "Invalid device."))
            return null
        }
        if (!claims.devPrefix.isNullOrBlank()) {
            val expected = crypto.hmacSha256Hex("dev:$deviceId").take(16)
            if (!crypto.constantTimeEqualsHex(claims.devPrefix, expected)) {
                call.respond(HttpStatusCode.Unauthorized, ApiErrorResponse("SESSION_REVOKED", "Session expired."))
                return null
            }
        }
        return claims.userId to deviceId
    }

    suspend fun rateLimit(call: ApplicationCall, scope: String, key: String, windowSec: Long, max: Int): Boolean {
        val keyHash = crypto.hmacSha256Hex("$scope:$key")
        return when (val d = authDb.consumeApiRateLimit(scope, keyHash, windowSec, max)) {
            RateLimitDecision.Allowed -> true
            is RateLimitDecision.Blocked -> {
                call.response.header(HttpHeaders.RetryAfter, d.retryAfterSeconds.toString())
                call.respond(HttpStatusCode.TooManyRequests, ApiErrorResponse("RATE_LIMITED", "Too many requests.", d.retryAfterSeconds))
                false
            }
        }
    }

    route("/v1/push") {
        post("/tokens") {
            val (userId, deviceId) = authAndDevice(call) ?: return@post
            if (!rateLimit(call, "PUSH_TOKEN_USER", userId.toString(), 60L, 20)) return@post
            val body = call.receive<RegisterPushTokenRequest>()
            val platform = body.platform.trim().lowercase()
            val token = body.token.trim()
            if (platform !in setOf("android", "ios") || token.length !in 32..4096 || token.any { it.isWhitespace() }) {
                call.respond(HttpStatusCode.BadRequest, ApiErrorResponse("INVALID_TOKEN", "Invalid push token."))
                return@post
            }
            pushDb.upsertToken(
                userId = userId,
                deviceId = deviceId,
                platform = platform,
                token = token,
                sandbox = body.sandbox,
                appVersion = body.appVersion.trim().take(32)
            )
            call.respond(HttpStatusCode.NoContent)
        }

        delete("/tokens") {
            val (userId, deviceId) = authAndDevice(call) ?: return@delete
            pushDb.revokeToken(userId, deviceId)
            call.respond(HttpStatusCode.NoContent)
        }

        get("/preferences") {
            val (userId, _) = authAndDevice(call) ?: return@get
            if (!rateLimit(call, "PUSH_PREFS_USER", userId.toString(), 60L, 30)) return@get
            val prefs = pushDb.getPreferences(userId)
            call.respond(
                HttpStatusCode.OK,
                NotificationPreferencesDto(
                    muted = prefs.muted,
                    showPreview = prefs.showPreview,
                    soundEnabled = prefs.soundEnabled,
                    vibrateEnabled = prefs.vibrateEnabled
                )
            )
        }

        put("/preferences") {
            val (userId, _) = authAndDevice(call) ?: return@put
            if (!rateLimit(call, "PUSH_PREFS_USER", userId.toString(), 60L, 30)) return@put
            val body = call.receive<NotificationPreferencesDto>()
            val saved = pushDb.upsertPreferences(
                userId = userId,
                prefs = NotificationPreferencesRecord(
                    muted = body.muted,
                    showPreview = body.showPreview,
                    soundEnabled = body.soundEnabled,
                    vibrateEnabled = body.vibrateEnabled
                )
            )
            call.respond(
                HttpStatusCode.OK,
                NotificationPreferencesDto(
                    muted = saved.muted,
                    showPreview = saved.showPreview,
                    soundEnabled = saved.soundEnabled,
                    vibrateEnabled = saved.vibrateEnabled
                )
            )
        }
    }
}
