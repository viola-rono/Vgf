package com.telefam.forrum.backend.auth

import com.auth0.jwk.JwkProviderBuilder
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm
import java.net.URI
import java.security.MessageDigest
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.TimeUnit

data class VerifiedIdentity(
    val subject: String,
    val email: String?,
    val emailVerified: Boolean
)

/**
 * Cryptographically verifies Google ID tokens against Google's official rotating JWKS keys.
 */
class GoogleIdTokenVerifier(private val expectedAudience: String) {

    private val jwkProvider = JwkProviderBuilder(URI("https://www.googleapis.com/oauth2/v3/certs").toURL())
        .cached(10, 6, TimeUnit.HOURS)
        .rateLimited(10, 1, TimeUnit.MINUTES)
        .build()

    fun verify(idToken: String, expectedNonce: String?): VerifiedIdentity? {
        if (expectedAudience.isBlank()) return null
        return runCatching {
            val unverified = JWT.decode(idToken)
            val keyId = unverified.keyId ?: return null
            val jwk = jwkProvider.get(keyId)
            val publicKey = jwk.publicKey as? RSAPublicKey ?: return null

            val verifier = JWT.require(Algorithm.RSA256(publicKey, null))
                .withAudience(expectedAudience)
                .build()
            val verified = verifier.verify(idToken)

            val issuer = verified.issuer
            if (issuer != "https://accounts.google.com" && issuer != "accounts.google.com") {
                return null
            }

            if (!expectedNonce.isNullOrBlank()) {
                val tokenNonce = verified.getClaim("nonce").asString() ?: return null
                val matches = MessageDigest.isEqual(
                    tokenNonce.toByteArray(Charsets.UTF_8),
                    expectedNonce.toByteArray(Charsets.UTF_8)
                )
                if (!matches) return null
            }

            val emailVerified = verified.getClaim("email_verified").asBoolean() == true
            if (!emailVerified) return null

            VerifiedIdentity(
                subject = verified.subject ?: return null,
                email = verified.getClaim("email").asString(),
                emailVerified = true
            )
        }.getOrNull()
    }
}

/**
 * Cryptographically verifies Apple Identity Tokens against Apple's official rotating JWKS keys.
 */
class AppleIdTokenVerifier(private val expectedBundleId: String) {

    private val jwkProvider = JwkProviderBuilder(URI("https://appleid.apple.com/auth/keys").toURL())
        .cached(10, 6, TimeUnit.HOURS)
        .rateLimited(10, 1, TimeUnit.MINUTES)
        .build()

    fun verify(identityToken: String, expectedNonceHash: String?): VerifiedIdentity? {
        if (expectedBundleId.isBlank()) return null
        return runCatching {
            val unverified = JWT.decode(identityToken)
            val keyId = unverified.keyId ?: return null
            val jwk = jwkProvider.get(keyId)
            val publicKey = jwk.publicKey as? RSAPublicKey ?: return null

            val verifier = JWT.require(Algorithm.RSA256(publicKey, null))
                .withIssuer("https://appleid.apple.com")
                .withAudience(expectedBundleId)
                .build()
            val verified = verifier.verify(identityToken)

            if (!expectedNonceHash.isNullOrBlank()) {
                val tokenNonce = verified.getClaim("nonce").asString() ?: return null
                val matches = MessageDigest.isEqual(
                    tokenNonce.toByteArray(Charsets.UTF_8),
                    expectedNonceHash.toByteArray(Charsets.UTF_8)
                )
                if (!matches) return null
            }

            val emailVerifiedClaim = verified.getClaim("email_verified")
            val emailVerified = emailVerifiedClaim.asBoolean() == true ||
                emailVerifiedClaim.asString()?.equals("true", ignoreCase = true) == true

            VerifiedIdentity(
                subject = verified.subject ?: return null,
                email = verified.getClaim("email").asString(),
                emailVerified = emailVerified
            )
        }.getOrNull()
    }
}
