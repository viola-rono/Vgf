package com.telefam.forrum.backend.security

import java.util.Base64

data class ServerConfig(
    val port: Int,
    val isProduction: Boolean,
    val trustProxyHeaders: Boolean,
    val databaseUrl: String,
    val databaseUser: String,
    val databasePassword: String,
    val jwtSecret: ByteArray,
    val jwtIssuer: String,
    val jwtAudience: String,
    val hmacPepper: ByteArray,
    val dataEncryptionKey: ByteArray,
    val googleWebClientId: String,
    val appleClientId: String,
    val smsGatewayUrl: String,
    val smsGatewayApiKey: String,
    val smsGatewaySenderId: String,
    val avatarStorageDir: String,
    val publicBaseUrl: String,
    val avatarSigningKey: ByteArray,
    val avatarUrlTtlSeconds: Long,
    val fcmServiceAccountJson: String,
    val apnsKeyP8: String,
    val apnsKeyId: String,
    val apnsTeamId: String,
    val apnsBundleId: String,
    val apnsUseSandbox: Boolean,
    val storyStorageDir: String = "/var/lib/telefam/stories",
    val s3Endpoint: String = "",
    val s3Region: String = "auto",
    val s3Bucket: String = "",
    val s3AccessKeyId: String = "",
    val s3SecretAccessKey: String = "",
    val openAiApiKey: String = "",
    val ffmpegBinary: String = "ffmpeg",
    val ffprobeBinary: String = "ffprobe"
) {
    val isS3Configured: Boolean
        get() = s3Endpoint.isNotBlank() && s3Bucket.isNotBlank() &&
            s3AccessKeyId.isNotBlank() && s3SecretAccessKey.isNotBlank()

    companion object {
        fun fromEnv(env: Map<String, String> = System.getenv()): ServerConfig {
            val environment = env["ENVIRONMENT"]?.lowercase()?.trim() ?: "production"
            val isProduction = environment == "production" || environment == "prod"

            fun required(name: String): String {
                val value = env[name]?.trim()
                if (value.isNullOrEmpty()) {
                    throw IllegalStateException("Missing required server configuration: $name")
                }
                return value
            }

            val encKeyBytes = Base64.getDecoder().decode(required("DATA_ENCRYPTION_KEY_BASE64"))
            require(encKeyBytes.size == 32) {
                "DATA_ENCRYPTION_KEY_BASE64 must decode to exactly 32 bytes (AES-256)"
            }

            val jwtSecret = required("JWT_SECRET").toByteArray(Charsets.UTF_8)
            require(jwtSecret.size >= 32) { "JWT_SECRET must be at least 32 bytes" }

            val hmacPepper = required("HMAC_PEPPER").toByteArray(Charsets.UTF_8)
            require(hmacPepper.size >= 32) { "HMAC_PEPPER must be at least 32 bytes" }

            val rawAvatarKey = env["AVATAR_SIGNING_SECRET_BASE64"]?.trim().orEmpty()
            val avatarSigningKey = if (rawAvatarKey.isNotEmpty()) {
                Base64.getDecoder().decode(rawAvatarKey).also {
                    require(it.size >= 32) { "AVATAR_SIGNING_SECRET_BASE64 must decode to at least 32 bytes" }
                }
            } else {
                com.telefam.forrum.backend.contacts.AvatarUrlSigner.deriveFallbackKey(hmacPepper)
            }
            val avatarTtl = (env["AVATAR_URL_TTL_SECONDS"]?.toLongOrNull() ?: 900L).coerceIn(60L, 3600L)

            return ServerConfig(
                port = env["PORT"]?.toIntOrNull() ?: 8080,
                isProduction = isProduction,
                trustProxyHeaders = env["TRUST_PROXY_HEADERS"]?.equals("true", ignoreCase = true) == true,
                databaseUrl = required("DATABASE_URL"),
                databaseUser = required("DATABASE_USER"),
                databasePassword = required("DATABASE_PASSWORD"),
                jwtSecret = jwtSecret,
                jwtIssuer = env["JWT_ISSUER"]?.trim().orEmpty().ifEmpty { "https://api.telefam.app" },
                jwtAudience = env["JWT_AUDIENCE"]?.trim().orEmpty().ifEmpty { "telefam-mobile" },
                hmacPepper = hmacPepper,
                dataEncryptionKey = encKeyBytes,
                googleWebClientId = env["GOOGLE_WEB_CLIENT_ID"]?.trim().orEmpty(),
                appleClientId = env["APPLE_CLIENT_ID"]?.trim().orEmpty().ifEmpty { "com.telefam.forrum.app" },
                smsGatewayUrl = env["SMS_GATEWAY_URL"]?.trim().orEmpty(),
                smsGatewayApiKey = env["SMS_GATEWAY_API_KEY"]?.trim().orEmpty(),
                smsGatewaySenderId = env["SMS_GATEWAY_SENDER_ID"]?.trim().orEmpty().ifEmpty { "Telefam" },
                avatarStorageDir = env["AVATAR_STORAGE_DIR"]?.trim().orEmpty().ifEmpty { "/var/lib/telefam/avatars" },
                publicBaseUrl = env["PUBLIC_BASE_URL"]?.trim()?.trimEnd('/').orEmpty().ifEmpty { "https://api.telefam.app" },
                avatarSigningKey = avatarSigningKey,
                avatarUrlTtlSeconds = avatarTtl,
                fcmServiceAccountJson = env["FCM_SERVICE_ACCOUNT_JSON"]?.trim().orEmpty(),
                apnsKeyP8 = env["APNS_KEY_P8"]?.trim().orEmpty(),
                apnsKeyId = env["APNS_KEY_ID"]?.trim().orEmpty(),
                apnsTeamId = env["APNS_TEAM_ID"]?.trim().orEmpty(),
                apnsBundleId = env["APNS_BUNDLE_ID"]?.trim().orEmpty().ifEmpty { "com.telefam.forrum.app" },
                apnsUseSandbox = env["APNS_USE_SANDBOX"]?.equals("true", ignoreCase = true) == true,
                storyStorageDir = env["STORY_STORAGE_DIR"]?.trim().orEmpty().ifEmpty { "/var/lib/telefam/stories" },
                s3Endpoint = env["S3_ENDPOINT"]?.trim()?.trimEnd('/').orEmpty(),
                s3Region = env["S3_REGION"]?.trim().orEmpty().ifEmpty { "auto" },
                s3Bucket = env["S3_BUCKET"]?.trim().orEmpty(),
                s3AccessKeyId = env["S3_ACCESS_KEY_ID"]?.trim().orEmpty(),
                s3SecretAccessKey = env["S3_SECRET_ACCESS_KEY"]?.trim().orEmpty(),
                openAiApiKey = env["OPENAI_API_KEY"]?.trim().orEmpty(),
                ffmpegBinary = env["FFMPEG_BINARY"]?.trim().orEmpty().ifEmpty { "ffmpeg" },
                ffprobeBinary = env["FFPROBE_BINARY"]?.trim().orEmpty().ifEmpty { "ffprobe" }
            )
        }
    }
}
