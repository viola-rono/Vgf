package com.telefam.forrum.backend.sms

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.net.InetAddress
import java.net.URI

sealed interface SmsDeliveryResult {
    data object Sent : SmsDeliveryResult
    data class Failed(val reasonCode: String) : SmsDeliveryResult
}

/**
 * Custom SMS gateway adapter interface inside Ktor backend.
 * Swap in Twilio, Africa's Talking, AWS SNS, or your proprietary HTTPS relay.
 */
interface SmsGatewayAdapter {
    suspend fun sendOtpSms(recipientE164: String, code: String, ttlSeconds: Int): SmsDeliveryResult
}

@Serializable
private data class WebhookSmsPayload(
    val to: String,
    val senderId: String,
    val message: String,
    val purpose: String = "OTP_VERIFICATION"
)

/**
 * Production HTTPS webhook adapter with SSRF protections and fail-closed config validation.
 */
class WebhookSmsGatewayAdapter(
    private val endpointUrl: String,
    private val apiKey: String,
    private val senderId: String,
    private val json: Json = Json
) : SmsGatewayAdapter {

    private val client = HttpClient(CIO) {
        followRedirects = false
        install(HttpTimeout) {
            connectTimeoutMillis = 5_000
            requestTimeoutMillis = 10_000
            socketTimeoutMillis = 10_000
        }
        expectSuccess = false
    }

    override suspend fun sendOtpSms(
        recipientE164: String,
        code: String,
        ttlSeconds: Int
    ): SmsDeliveryResult {
        if (endpointUrl.isBlank() || apiKey.isBlank()) {
            return SmsDeliveryResult.Failed("SMS_GATEWAY_NOT_CONFIGURED")
        }
        if (!isSafeHttpsUrl(endpointUrl)) {
            return SmsDeliveryResult.Failed("SMS_GATEWAY_INVALID_ENDPOINT")
        }

        val minutes = (ttlSeconds / 60).coerceAtLeast(1)
        val payload = WebhookSmsPayload(
            to = recipientE164,
            senderId = senderId,
            message = "Your Telefam verification code is $code. It expires in $minutes minutes."
        )

        return runCatching {
            val response = client.post(endpointUrl) {
                contentType(ContentType.Application.Json)
                header("Authorization", "Bearer $apiKey")
                setBody(json.encodeToString(payload))
            }
            if (response.status.isSuccess()) {
                SmsDeliveryResult.Sent
            } else {
                SmsDeliveryResult.Failed("SMS_PROVIDER_HTTP_${response.status.value}")
            }
        }.getOrElse {
            SmsDeliveryResult.Failed("SMS_PROVIDER_UNREACHABLE")
        }
    }

    private fun isSafeHttpsUrl(raw: String): Boolean {
        return runCatching {
            val uri = URI(raw)
            if (uri.scheme?.lowercase() != "https") return false
            val host = uri.host ?: return false
            val resolved = InetAddress.getAllByName(host)
            resolved.none { addr ->
                addr.isLoopbackAddress ||
                    addr.isLinkLocalAddress ||
                    addr.isSiteLocalAddress ||
                    addr.isAnyLocalAddress
            }
        }.getOrDefault(false)
    }
}
