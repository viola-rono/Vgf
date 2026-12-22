package com.telefam.forrum.backend.security

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import java.time.Instant
import java.util.Date
import java.util.UUID

data class AccessTokenClaims(
    val userId: UUID,
    val devPrefix: String?
)

class JwtService(
    secret: ByteArray,
    private val issuer: String,
    private val audience: String,
    val accessTokenTtlSeconds: Long = 900L // 15 minutes
) {
    private val algorithm = Algorithm.HMAC256(secret)

    val verifier: JWTVerifier = JWT.require(algorithm)
        .withIssuer(issuer)
        .withAudience(audience)
        .build()

    fun issueAccessToken(userId: UUID, provider: String, deviceHash: String): String {
        val now = Instant.now()
        return JWT.create()
            .withJWTId(UUID.randomUUID().toString())
            .withIssuer(issuer)
            .withAudience(audience)
            .withSubject(userId.toString())
            .withClaim("provider", provider)
            .withClaim("dev", deviceHash.take(16))
            .withIssuedAt(Date.from(now))
            .withExpiresAt(Date.from(now.plusSeconds(accessTokenTtlSeconds)))
            .sign(algorithm)
    }

    fun verifyAccessClaims(bearerToken: String): AccessTokenClaims? {
        return runCatching {
            val decoded = verifier.verify(bearerToken)
            val userId = UUID.fromString(decoded.subject)
            val devPrefix = decoded.getClaim("dev").asString()?.takeIf { it.isNotBlank() }
            AccessTokenClaims(userId = userId, devPrefix = devPrefix)
        }.getOrNull()
    }

    fun verifyUserId(bearerToken: String): UUID? = verifyAccessClaims(bearerToken)?.userId
}
