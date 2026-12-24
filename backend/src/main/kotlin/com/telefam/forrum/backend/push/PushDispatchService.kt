package com.telefam.forrum.backend.push

import com.telefam.forrum.backend.chat.ChatMessageWireDto
import com.telefam.forrum.backend.contacts.AvatarUrlSigner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import org.slf4j.LoggerFactory
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.Signature
import java.security.interfaces.ECPrivateKey
import java.security.interfaces.RSAPrivateKey
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.UUID

/**
 * Direct zero-knowledge push notification dispatcher:
 * - Android: FCM HTTP v1 using OAuth2 service account JWT (data-only high-priority envelopes).
 * - iOS: APNs HTTP/2 using ES256 provider JWT (mutable-content: 1 for Notification Service Extension decrypt).
 *
 * Strictly zero plaintext leaves the sender device: push payloads carry only Signal ciphertext
 * (when compact) or a wake-up envelope ID so the client fetches & decrypts over HTTPS.
 */
class PushDispatchService(
    private val pushDb: PushDatabase,
    private val avatarUrlSigner: AvatarUrlSigner,
    private val publicBaseUrl: String,
    fcmServiceAccountJson: String,
    apnsKeyP8: String,
    private val apnsKeyId: String,
    private val apnsTeamId: String,
    private val apnsBundleId: String,
    private val apnsUseSandbox: Boolean
) {
    private val logger = LoggerFactory.getLogger("TelefamPushDispatcher")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }

    private val httpClient: HttpClient = HttpClient.newBuilder()
        .version(HttpClient.Version.HTTP_2)
        .connectTimeout(Duration.ofSeconds(6))
        .build()

    private val fcmCreds: FcmServiceAccount? = parseFcmServiceAccount(fcmServiceAccountJson)
    private val apnsPrivateKey: ECPrivateKey? = parseEcPrivateKey(apnsKeyP8)

    @Volatile
    private var cachedFcmAccessToken: CachedToken? = null

    @Volatile
    private var cachedApnsJwt: CachedToken? = null

    val isFcmConfigured: Boolean get() = fcmCreds != null
    val isApnsConfigured: Boolean
        get() = apnsPrivateKey != null && apnsKeyId.isNotBlank() && apnsTeamId.isNotBlank() && apnsBundleId.isNotBlank()

    fun dispatchChatEnvelopeAsync(envelope: ChatMessageWireDto) {
        if (!isFcmConfigured && !isApnsConfigured) return
        val senderId = runCatching { UUID.fromString(envelope.senderId) }.getOrNull() ?: return
        val recipientId = runCatching { UUID.fromString(envelope.recipientId) }.getOrNull() ?: return
        val conversationId = runCatching { UUID.fromString(envelope.conversationId) }.getOrNull() ?: return

        scope.launch {
            runCatching {
                val ctx = pushDb.resolveDeliveryContext(
                    senderId = senderId,
                    recipientId = recipientId,
                    recipientDeviceId = envelope.recipientDeviceId,
                    conversationId = conversationId
                ) ?: return@launch

                // Never push blocked peers or muted chats/users.
                if (ctx.isBlocked || ctx.conversationMuted || ctx.preferences.muted) {
                    return@launch
                }

                val signedAvatar = ctx.senderAvatarKey?.let {
                    avatarUrlSigner.signAvatarUrl(publicBaseUrl, it)?.url
                }

                when (ctx.target.platform) {
                    "android" -> sendFcmEnvelope(envelope, ctx, signedAvatar)
                    "ios" -> sendApnsEnvelope(envelope, ctx, signedAvatar)
                }
            }.onFailure { err ->
                // Never log raw push tokens, ciphertext, or sender message content.
                logger.warn("event=push_dispatch_failed type={}", err::class.simpleName)
            }
        }
    }

    private fun sendFcmEnvelope(
        envelope: ChatMessageWireDto,
        ctx: PushDeliveryContext,
        avatarUrl: String?
    ) {
        val creds = fcmCreds ?: return
        val bearer = getOrRefreshFcmAccessToken(creds) ?: return

        val includeInlineCiphertext = envelope.ciphertextB64.length <= MAX_INLINE_FCM_CIPHERTEXT_CHARS
        val payloadJson = buildJsonObject {
            putJsonObject("message") {
                put("token", ctx.target.token)
                putJsonObject("data") {
                    put("event", "chat_message")
                    put("recipientUserId", envelope.recipientId)
                    put("conversationId", envelope.conversationId)
                    put("messageId", envelope.id)
                    put("clientMessageId", envelope.clientMessageId)
                    put("senderId", envelope.senderId)
                    put("senderDeviceId", envelope.senderDeviceId)
                    put("senderName", ctx.senderDisplayName.take(80))
                    if (!avatarUrl.isNullOrBlank()) put("senderAvatarUrl", avatarUrl)
                    put("messageType", envelope.messageType.toString())
                    put("contentKind", envelope.contentKind)
                    put("isViewOnce", envelope.isViewOnce.toString())
                    put("serverTsEpochMs", envelope.serverTsEpochMs.toString())
                    put("showPreview", ctx.preferences.showPreview.toString())
                    put("soundEnabled", ctx.preferences.soundEnabled.toString())
                    put("vibrateEnabled", ctx.preferences.vibrateEnabled.toString())
                    put("unreadCount", ctx.unreadCountForDevice.toString())
                    if (includeInlineCiphertext) {
                        put("ciphertextB64", envelope.ciphertextB64)
                    } else {
                        put("requiresFetch", "true")
                    }
                    if (!envelope.replyToId.isNullOrBlank()) {
                        put("replyToId", envelope.replyToId)
                    }
                }
                putJsonObject("android") {
                    put("priority", "HIGH")
                    put("ttl", "604800s")
                }
            }
        }.toString()

        val req = HttpRequest.newBuilder()
            .uri(URI.create("https://fcm.googleapis.com/v1/projects/${creds.projectId}/messages:send"))
            .timeout(Duration.ofSeconds(10))
            .header("Authorization", "Bearer $bearer")
            .header("Content-Type", "application/json; charset=UTF-8")
            .POST(HttpRequest.BodyPublishers.ofString(payloadJson, StandardCharsets.UTF_8))
            .build()

        val resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
        if (resp.statusCode() == 404 || (resp.statusCode() == 400 && resp.body().contains("UNREGISTERED"))) {
            pushDb.revokeTokenByValue(ctx.target.token)
            logger.info("event=fcm_token_pruned status={}", resp.statusCode())
        } else if (resp.statusCode() !in 200..299) {
            logger.warn("event=fcm_send_error status={}", resp.statusCode())
        }
    }

    private fun sendApnsEnvelope(
        envelope: ChatMessageWireDto,
        ctx: PushDeliveryContext,
        avatarUrl: String?
    ) {
        val privKey = apnsPrivateKey ?: return
        val providerJwt = getOrRefreshApnsJwt(privKey) ?: return

        val useSandbox = ctx.target.sandbox || apnsUseSandbox
        val host = if (useSandbox) "https://api.sandbox.push.apple.com" else "https://api.push.apple.com"
        val includeInlineCiphertext = envelope.ciphertextB64.length <= MAX_INLINE_APNS_CIPHERTEXT_CHARS

        val bodyJson = buildJsonObject {
            putJsonObject("aps") {
                putJsonObject("alert") {
                    put("title", if (ctx.preferences.showPreview) ctx.senderDisplayName.take(80) else "Telefam")
                    put("body", "New message")
                }
                put("mutable-content", 1)
                put("category", "TELEFAM_CHAT_MESSAGE")
                put("thread-id", envelope.conversationId)
                put("badge", ctx.unreadCountForDevice)
                if (ctx.preferences.soundEnabled) {
                    put("sound", "default")
                }
            }
            put("event", "chat_message")
            put("recipientUserId", envelope.recipientId)
            put("conversationId", envelope.conversationId)
            put("messageId", envelope.id)
            put("clientMessageId", envelope.clientMessageId)
            put("senderId", envelope.senderId)
            put("senderDeviceId", envelope.senderDeviceId)
            put("senderName", ctx.senderDisplayName.take(80))
            if (!avatarUrl.isNullOrBlank()) put("senderAvatarUrl", avatarUrl)
            put("messageType", envelope.messageType)
            put("contentKind", envelope.contentKind)
            put("isViewOnce", envelope.isViewOnce)
            put("serverTsEpochMs", envelope.serverTsEpochMs)
            put("showPreview", ctx.preferences.showPreview)
            put("soundEnabled", ctx.preferences.soundEnabled)
            if (includeInlineCiphertext) {
                put("ciphertextB64", envelope.ciphertextB64)
            } else {
                put("requiresFetch", true)
            }
            if (!envelope.replyToId.isNullOrBlank()) {
                put("replyToId", envelope.replyToId)
            }
        }.toString()

        val req = HttpRequest.newBuilder()
            .uri(URI.create("$host/3/device/${ctx.target.token}"))
            .timeout(Duration.ofSeconds(10))
            .header("authorization", "bearer $providerJwt")
            .header("apns-topic", apnsBundleId)
            .header("apns-push-type", "alert")
            .header("apns-priority", "10")
            .header("apns-collapse-id", envelope.clientMessageId.take(64))
            .header("content-type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(bodyJson, StandardCharsets.UTF_8))
            .build()

        val resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
        if (resp.statusCode() == 410 || resp.body().contains("BadDeviceToken") || resp.body().contains("Unregistered")) {
            pushDb.revokeTokenByValue(ctx.target.token)
            logger.info("event=apns_token_pruned status={}", resp.statusCode())
        } else if (resp.statusCode() !in 200..299) {
            logger.warn("event=apns_send_error status={}", resp.statusCode())
        }
    }

    @Synchronized
    private fun getOrRefreshFcmAccessToken(creds: FcmServiceAccount): String? {
        val nowSec = Instant.now().epochSecond
        val existing = cachedFcmAccessToken
        if (existing != null && existing.expiresAtEpochSec - 120L > nowSec) {
            return existing.value
        }

        val assertion = runCatching {
            val header = b64Url("""{"alg":"RS256","typ":"JWT"}""".toByteArray(StandardCharsets.UTF_8))
            val claims = b64Url(
                buildJsonObject {
                    put("iss", creds.clientEmail)
                    put("scope", "https://www.googleapis.com/auth/firebase.messaging")
                    put("aud", creds.tokenUri)
                    put("iat", nowSec)
                    put("exp", nowSec + 3600L)
                }.toString().toByteArray(StandardCharsets.UTF_8)
            )
            val signingInput = "$header.$claims"
            val sig = Signature.getInstance("SHA256withRSA").apply {
                initSign(creds.privateKey)
                update(signingInput.toByteArray(StandardCharsets.US_ASCII))
            }.sign()
            "$signingInput.${b64Url(sig)}"
        }.getOrNull() ?: return null

        val form = "grant_type=${urlEnc("urn:ietf:params:oauth:grant-type:jwt-bearer")}&assertion=${urlEnc(assertion)}"
        val req = HttpRequest.newBuilder()
            .uri(URI.create(creds.tokenUri))
            .timeout(Duration.ofSeconds(10))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form, StandardCharsets.UTF_8))
            .build()

        val resp = runCatching { httpClient.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)) }.getOrNull()
            ?: return null
        if (resp.statusCode() !in 200..299) {
            logger.warn("event=fcm_oauth_error status={}", resp.statusCode())
            return null
        }
        val parsed = runCatching { json.parseToJsonElement(resp.body()).jsonObject }.getOrNull() ?: return null
        val accessToken = parsed["access_token"]?.jsonPrimitive?.content ?: return null
        val expiresIn = parsed["expires_in"]?.jsonPrimitive?.content?.toLongOrNull() ?: 3500L
        cachedFcmAccessToken = CachedToken(accessToken, nowSec + expiresIn)
        return accessToken
    }

    @Synchronized
    private fun getOrRefreshApnsJwt(privateKey: ECPrivateKey): String? {
        val nowSec = Instant.now().epochSecond
        val existing = cachedApnsJwt
        // Apple requires ES256 provider tokens to be refreshed at least every 60 minutes.
        if (existing != null && existing.expiresAtEpochSec - 300L > nowSec) {
            return existing.value
        }

        val jwt = runCatching {
            val header = b64Url("""{"alg":"ES256","kid":"$apnsKeyId"}""".toByteArray(StandardCharsets.UTF_8))
            val claims = b64Url(
                buildJsonObject {
                    put("iss", apnsTeamId)
                    put("iat", nowSec)
                }.toString().toByteArray(StandardCharsets.UTF_8)
            )
            val signingInput = "$header.$claims"
            val derSig = Signature.getInstance("SHA256withECDSA").apply {
                initSign(privateKey)
                update(signingInput.toByteArray(StandardCharsets.US_ASCII))
            }.sign()
            val joseSig = derToJoseEcdsa(derSig, 32)
            "$signingInput.${b64Url(joseSig)}"
        }.getOrNull() ?: return null

        cachedApnsJwt = CachedToken(jwt, nowSec + 3000L)
        return jwt
    }

    private fun parseFcmServiceAccount(rawJson: String): FcmServiceAccount? {
        if (rawJson.isBlank()) return null
        return runCatching {
            val obj = json.parseToJsonElement(rawJson).jsonObject
            val projectId = obj["project_id"]?.jsonPrimitive?.content.orEmpty()
            val clientEmail = obj["client_email"]?.jsonPrimitive?.content.orEmpty()
            val privateKeyPem = obj["private_key"]?.jsonPrimitive?.content.orEmpty()
            val tokenUri = obj["token_uri"]?.jsonPrimitive?.content.orEmpty()
                .ifBlank { "https://oauth2.googleapis.com/token" }
            if (projectId.isBlank() || clientEmail.isBlank() || privateKeyPem.isBlank()) return null
            val key = parseRsaPrivateKey(privateKeyPem) ?: return null
            FcmServiceAccount(projectId, clientEmail, tokenUri, key)
        }.getOrNull()
    }

    private fun parseRsaPrivateKey(pem: String): RSAPrivateKey? = runCatching {
        val normalized = pem
            .replace("\\n", "\n")
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace(Regex("\\s+"), "")
        val bytes = Base64.getDecoder().decode(normalized)
        KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(bytes)) as RSAPrivateKey
    }.getOrNull()

    private fun parseEcPrivateKey(pem: String): ECPrivateKey? {
        if (pem.isBlank()) return null
        return runCatching {
            val normalized = pem
                .replace("\\n", "\n")
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replace(Regex("\\s+"), "")
            val bytes = Base64.getDecoder().decode(normalized)
            KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(bytes)) as ECPrivateKey
        }.getOrNull()
    }

    private fun derToJoseEcdsa(der: ByteArray, componentSize: Int): ByteArray {
        val offset = 2
        val rLen = der[offset + 1].toInt() and 0xFF
        val rStart = offset + 2
        val sTagIdx = rStart + rLen
        val sLen = der[sTagIdx + 1].toInt() and 0xFF
        val sStart = sTagIdx + 2
        val out = ByteArray(componentSize * 2)
        copyFixed(der, rStart, rLen, out, 0, componentSize)
        copyFixed(der, sStart, sLen, out, componentSize, componentSize)
        return out
    }

    private fun copyFixed(src: ByteArray, srcPos: Int, srcLen: Int, dst: ByteArray, dstPos: Int, size: Int) {
        if (srcLen > size) {
            val trim = srcLen - size
            System.arraycopy(src, srcPos + trim, dst, dstPos, size)
        } else {
            System.arraycopy(src, srcPos, dst, dstPos + (size - srcLen), srcLen)
        }
    }

    private fun b64Url(bytes: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
    private fun urlEnc(s: String): String = URLEncoder.encode(s, StandardCharsets.UTF_8)

    private data class CachedToken(val value: String, val expiresAtEpochSec: Long)
    private data class FcmServiceAccount(
        val projectId: String,
        val clientEmail: String,
        val tokenUri: String,
        val privateKey: RSAPrivateKey
    )

    companion object {
        // Leave headroom inside FCM's 4 KB and APNs' 4 KB payload limits for metadata.
        private const val MAX_INLINE_FCM_CIPHERTEXT_CHARS = 2400
        private const val MAX_INLINE_APNS_CIPHERTEXT_CHARS = 2100
    }
}
