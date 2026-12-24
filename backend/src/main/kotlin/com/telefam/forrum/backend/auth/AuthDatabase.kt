package com.telefam.forrum.backend.auth

import com.telefam.forrum.backend.contacts.ContactsSort
import com.telefam.forrum.backend.contacts.ContactsTab
import com.telefam.forrum.backend.contacts.ContactsValidator
import com.telefam.forrum.backend.contacts.DiscoverySignals
import com.telefam.forrum.backend.contacts.FollowAction
import com.telefam.forrum.backend.contacts.RelationshipState
import com.telefam.forrum.backend.security.CryptoService
import com.telefam.forrum.backend.social.ReportReason
import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource
import java.sql.Connection
import java.sql.Timestamp
import java.sql.Types
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

data class AuthUserRecord(
    val userId: UUID,
    val maskedIdentifier: String,
    val authProvider: String,
    val verified: Boolean,
    val profileCompleted: Boolean = false
)

data class ProfileBackgroundRecord(
    val id: UUID,
    val imageKey: String,
    val sortOrder: Int,
    val width: Int,
    val height: Int
)

data class ProfileRecord(
    val userId: UUID,
    val displayName: String,
    val username: String,
    val dateOfBirth: String,
    val gender: String,
    val bio: String,
    val avatarKey: String?,
    val profileCompleted: Boolean,
    val isBadgeVerified: Boolean = false,
    val followersCount: Long = 0L,
    val followingCount: Long = 0L,
    val backgroundPhotos: List<ProfileBackgroundRecord> = emptyList()
)

sealed interface BackgroundAddDecision {
    data class Added(
        val photo: ProfileBackgroundRecord,
        val allPhotos: List<ProfileBackgroundRecord>
    ) : BackgroundAddDecision
    data object LimitReached : BackgroundAddDecision
    data object NotFound : BackgroundAddDecision
}

sealed interface BackgroundDeleteDecision {
    data class Deleted(
        val deletedImageKey: String,
        val remainingPhotos: List<ProfileBackgroundRecord>
    ) : BackgroundDeleteDecision
    data object NotFound : BackgroundDeleteDecision
}

sealed interface ProfileUpdateDecision {
    data class Updated(val profile: ProfileRecord) : ProfileUpdateDecision
    data object UsernameTaken : ProfileUpdateDecision
    data object NotFound : ProfileUpdateDecision
}

data class IssuedTokenPair(
    val user: AuthUserRecord,
    val refreshTokenRaw: String
)

sealed interface RateLimitDecision {
    data object Allowed : RateLimitDecision
    data class Blocked(val scope: String, val retryAfterSeconds: Int) : RateLimitDecision
}

sealed interface OtpVerifyDecision {
    data class Verified(val user: AuthUserRecord) : OtpVerifyDecision
    data object InvalidOrExpired : OtpVerifyDecision
    data object AttemptsExceeded : OtpVerifyDecision
}

sealed interface RefreshDecision {
    data class Rotated(val user: AuthUserRecord, val newRefreshTokenRaw: String) : RefreshDecision
    data object InvalidOrRevoked : RefreshDecision
    data object ReuseDetected : RefreshDecision
}

data class ContactRecord(
    val userId: UUID,
    val displayName: String,
    val username: String,
    val avatarKey: String?,
    val relationship: RelationshipState,
    val isNearby: Boolean,
    val mutualCount: Int,
    val nickname: String? = null
)

data class ContactsPageRecord(
    val items: List<ContactRecord>,
    val nextOffset: Int?,
    val hasMore: Boolean
)

enum class SocialListType(val wireValue: String) {
    FOLLOWERS("followers"),
    FOLLOWING("following"),
    SUBSCRIBERS("subscribers");

    companion object {
        fun fromWire(raw: String?): SocialListType? {
            return when (raw?.trim()?.lowercase()) {
                "followers" -> FOLLOWERS
                "following" -> FOLLOWING
                "subscribers" -> SUBSCRIBERS
                else -> null
            }
        }
    }
}

data class UserCountsRecord(
    val followersCount: Long,
    val followingCount: Long,
    val subscribersCount: Long = 0L
)

data class PublicProfileRecord(
    val userId: UUID,
    val displayName: String,
    val username: String,
    val bio: String,
    val avatarKey: String?,
    val isVerified: Boolean,
    val followersCount: Long,
    val followingCount: Long,
    val subscribersCount: Long,
    val relationship: RelationshipState,
    val nickname: String?,
    val isBlockedByViewer: Boolean,
    val isBlockedByTarget: Boolean,
    val backgroundPhotos: List<ProfileBackgroundRecord>
)

sealed interface PublicProfileLookupResult {
    data class Visible(val profile: PublicProfileRecord) : PublicProfileLookupResult
    data class BlockedByViewer(val profile: PublicProfileRecord) : PublicProfileLookupResult
    data class BlockedByTarget(val targetUserId: UUID) : PublicProfileLookupResult
    data object NotFound : PublicProfileLookupResult
}

sealed interface NicknameMutationDecision {
    data class Applied(val targetUserId: UUID, val nickname: String?) : NicknameMutationDecision
    data object SelfActionNotAllowed : NicknameMutationDecision
    data object TargetNotFoundOrUnavailable : NicknameMutationDecision
}

sealed interface BlockMutationDecision {
    data class Applied(
        val targetUserId: UUID,
        val blocked: Boolean,
        val actorCounts: UserCountsRecord,
        val targetCounts: UserCountsRecord
    ) : BlockMutationDecision
    data object SelfActionNotAllowed : BlockMutationDecision
    data object TargetNotFound : BlockMutationDecision
}

sealed interface ReportSubmitDecision {
    data class Submitted(val reportId: UUID, val status: String, val deduplicated: Boolean) : ReportSubmitDecision
    data object SelfActionNotAllowed : ReportSubmitDecision
    data object TargetNotFound : ReportSubmitDecision
}

sealed interface FollowMutationDecision {
    data class Applied(
        val targetUserId: UUID,
        val relationship: RelationshipState
    ) : FollowMutationDecision
    data object SelfActionNotAllowed : FollowMutationDecision
    data object TargetNotFoundOrUnavailable : FollowMutationDecision
}

/**
 * PostgreSQL persistence layer strictly using parameterized PreparedStatements
 * and Row-Level Security transaction context variables.
 */
class AuthDatabase(
    databaseUrl: String,
    databaseUser: String,
    databasePassword: String,
    private val crypto: CryptoService
) : AutoCloseable {

    private val dataSource: HikariDataSource = HikariDataSource(
        HikariConfig().apply {
            jdbcUrl = databaseUrl
            username = databaseUser
            password = databasePassword
            maximumPoolSize = 15
            minimumIdle = 2
            connectionTimeout = 5_000
            idleTimeout = 300_000
            maxLifetime = 1_800_000
            isAutoCommit = false
            poolName = "telefam-auth-pool"
        }
    )

    private inline fun <T> withAuthServiceTx(block: (Connection) -> T): T {
        dataSource.connection.use { conn ->
            try {
                conn.prepareStatement("SELECT set_config('app.auth_service', 'true', true)").use {
                    it.execute()
                }
                val result = block(conn)
                conn.commit()
                return result
            } catch (t: Throwable) {
                runCatching { conn.rollback() }
                throw t
            }
        }
    }

    private inline fun <T> withUserRlsTx(userId: UUID, block: (Connection) -> T): T {
        dataSource.connection.use { conn ->
            try {
                conn.prepareStatement("SELECT set_config('app.auth_service', 'false', true)").use {
                    it.execute()
                }
                conn.prepareStatement("SELECT set_config('app.current_user_id', ?, true)").use { stmt ->
                    stmt.setString(1, userId.toString())
                    stmt.execute()
                }
                val result = block(conn)
                conn.commit()
                return result
            } catch (t: Throwable) {
                runCatching { conn.rollback() }
                throw t
            }
        }
    }

    /**
     * Atomically checks and records OTP send limits: max 2 sends per rolling 60 minutes
     * independently per DEVICE, per IP, and per PHONE.
     * Advisory transaction locks prevent parallel race bursts bypassing the limit.
     */
    fun reserveOtpSendSlot(
        deviceHash: String,
        ipHash: String,
        phoneHash: String,
        maxPerHour: Int = 2
    ): RateLimitDecision = withAuthServiceTx { conn ->
        val scopes = listOf(
            "DEVICE" to deviceHash,
            "IP" to ipHash,
            "PHONE" to phoneHash
        ).sortedBy { "${it.first}:${it.second}" } // deterministic lock ordering prevents deadlocks

        for ((scope, keyHash) in scopes) {
            conn.prepareStatement("SELECT pg_advisory_xact_lock(hashtextextended(?, 0))").use { stmt ->
                stmt.setString(1, "$scope:$keyHash")
                stmt.execute()
            }
        }

        val windowCutoff = Timestamp.from(Instant.now().minus(60, ChronoUnit.MINUTES))

        // Check every scope before recording any send event
        for ((scope, keyHash) in scopes) {
            conn.prepareStatement(
                """
                SELECT COUNT(*) AS cnt, MIN(sent_at) AS oldest
                FROM otp_send_events
                WHERE scope = ? AND key_hash = ? AND sent_at > ?
                """.trimIndent()
            ).use { stmt ->
                stmt.setString(1, scope)
                stmt.setString(2, keyHash)
                stmt.setTimestamp(3, windowCutoff)
                stmt.executeQuery().use { rs ->
                    if (rs.next()) {
                        val count = rs.getInt("cnt")
                        if (count >= maxPerHour) {
                            val oldest = rs.getTimestamp("oldest")?.toInstant() ?: Instant.now()
                            val unlockAt = oldest.plus(60, ChronoUnit.MINUTES)
                            val retrySeconds = ChronoUnit.SECONDS.between(Instant.now(), unlockAt)
                                .coerceIn(1L, 3600L)
                                .toInt()
                            return@withAuthServiceTx RateLimitDecision.Blocked(scope, retrySeconds)
                        }
                    }
                }
            }
        }

        // Cleanup stale rows and insert fresh send events atomically
        for ((scope, keyHash) in scopes) {
            conn.prepareStatement(
                "DELETE FROM otp_send_events WHERE scope = ? AND key_hash = ? AND sent_at <= ?"
            ).use { stmt ->
                stmt.setString(1, scope)
                stmt.setString(2, keyHash)
                stmt.setTimestamp(3, windowCutoff)
                stmt.executeUpdate()
            }

            conn.prepareStatement(
                "INSERT INTO otp_send_events (scope, key_hash, sent_at) VALUES (?, ?, NOW())"
            ).use { stmt ->
                stmt.setString(1, scope)
                stmt.setString(2, keyHash)
                stmt.executeUpdate()
            }
        }

        RateLimitDecision.Allowed
    }

    fun findOtpChallengeByIdempotencyKey(
        idempotencyKey: String,
        phoneHash: String,
        deviceHash: String
    ): UUID? = withAuthServiceTx { conn ->
        conn.prepareStatement(
            """
            SELECT id FROM otp_challenges
            WHERE idempotency_key = ?
              AND phone_hash = ?
              AND device_hash = ?
              AND consumed_at IS NULL
              AND expires_at > NOW()
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setString(1, idempotencyKey)
            stmt.setString(2, phoneHash)
            stmt.setString(3, deviceHash)
            stmt.executeQuery().use { rs ->
                if (rs.next()) rs.getObject("id", UUID::class.java) else null
            }
        }
    }

    fun createOtpChallenge(
        phoneHash: String,
        deviceHash: String,
        ipHash: String,
        otpCode: String,
        ttlSeconds: Int,
        idempotencyKey: String?
    ): UUID = withAuthServiceTx { conn ->
        // Check idempotency key to prevent duplicate challenges on retry
        if (!idempotencyKey.isNullOrBlank()) {
            conn.prepareStatement(
                "SELECT id FROM otp_challenges WHERE idempotency_key = ? LIMIT 1"
            ).use { stmt ->
                stmt.setString(1, idempotencyKey)
                stmt.executeQuery().use { rs ->
                    if (rs.next()) return@withAuthServiceTx rs.getObject("id", UUID::class.java)
                }
            }
        }

        val challengeId = UUID.randomUUID()
        val saltHex = crypto.generateSaltHex(16)
        val codeHmac = crypto.hashOtpCode(saltHex, phoneHash, otpCode)
        val expiresAt = Timestamp.from(Instant.now().plusSeconds(ttlSeconds.toLong()))

        conn.prepareStatement(
            """
            INSERT INTO otp_challenges
                (id, phone_hash, device_hash, ip_hash, code_hmac, salt_hex, attempts, max_attempts, idempotency_key, expires_at)
            VALUES (?, ?, ?, ?, ?, ?, 0, 5, ?, ?)
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, challengeId)
            stmt.setString(2, phoneHash)
            stmt.setString(3, deviceHash)
            stmt.setString(4, ipHash)
            stmt.setString(5, codeHmac)
            stmt.setString(6, saltHex)
            stmt.setString(7, idempotencyKey)
            stmt.setTimestamp(8, expiresAt)
            stmt.executeUpdate()
        }
        challengeId
    }

    fun verifyOtpAndUpsertUser(
        challengeId: UUID,
        phoneE164: String,
        phoneHash: String,
        submittedCode: String
    ): OtpVerifyDecision = withAuthServiceTx { conn ->
        var storedSalt: String? = null
        var storedHmac: String? = null
        var attempts = 0
        var maxAttempts = 5
        var expired = true
        var consumed = true

        conn.prepareStatement(
            """
            SELECT salt_hex, code_hmac, attempts, max_attempts, expires_at, consumed_at
            FROM otp_challenges
            WHERE id = ? AND phone_hash = ?
            FOR UPDATE
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, challengeId)
            stmt.setString(2, phoneHash)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) return@withAuthServiceTx OtpVerifyDecision.InvalidOrExpired
                storedSalt = rs.getString("salt_hex")
                storedHmac = rs.getString("code_hmac")
                attempts = rs.getInt("attempts")
                maxAttempts = rs.getInt("max_attempts")
                val exp = rs.getTimestamp("expires_at")?.toInstant() ?: Instant.EPOCH
                expired = Instant.now().isAfter(exp)
                consumed = rs.getTimestamp("consumed_at") != null
            }
        }

        if (consumed || expired) return@withAuthServiceTx OtpVerifyDecision.InvalidOrExpired
        if (attempts >= maxAttempts) return@withAuthServiceTx OtpVerifyDecision.AttemptsExceeded

        val candidateHmac = crypto.hashOtpCode(storedSalt!!, phoneHash, submittedCode)
        val matched = crypto.constantTimeEqualsHex(storedHmac!!, candidateHmac)

        if (!matched) {
            val nextAttempts = attempts + 1
            conn.prepareStatement(
                "UPDATE otp_challenges SET attempts = ? WHERE id = ?"
            ).use { stmt ->
                stmt.setInt(1, nextAttempts)
                stmt.setObject(2, challengeId)
                stmt.executeUpdate()
            }
            return@withAuthServiceTx if (nextAttempts >= maxAttempts) {
                OtpVerifyDecision.AttemptsExceeded
            } else {
                OtpVerifyDecision.InvalidOrExpired
            }
        }

        conn.prepareStatement(
            "UPDATE otp_challenges SET consumed_at = NOW() WHERE id = ?"
        ).use { stmt ->
            stmt.setObject(1, challengeId)
            stmt.executeUpdate()
        }

        val user = upsertPhoneUserTx(conn, phoneE164, phoneHash)
        OtpVerifyDecision.Verified(user)
    }

    private fun upsertPhoneUserTx(conn: Connection, phoneE164: String, phoneHash: String): AuthUserRecord {
        val masked = crypto.maskPhone(phoneE164)
        conn.prepareStatement(
            "SELECT id, phone_masked, auth_provider, is_verified, profile_completed FROM users WHERE phone_e164_hash = ? LIMIT 1"
        ).use { stmt ->
            stmt.setString(1, phoneHash)
            stmt.executeQuery().use { rs ->
                if (rs.next()) {
                    return AuthUserRecord(
                        userId = rs.getObject("id", UUID::class.java),
                        maskedIdentifier = rs.getString("phone_masked") ?: masked,
                        authProvider = rs.getString("auth_provider"),
                        verified = rs.getBoolean("is_verified"),
                        profileCompleted = rs.getBoolean("profile_completed")
                    )
                }
            }
        }

        val newId = UUID.randomUUID()
        val encryptedPhone = crypto.encryptAtRest(phoneE164)
        conn.prepareStatement(
            """
            INSERT INTO users
                (id, phone_e164_hash, phone_e164_encrypted, phone_masked, auth_provider, is_verified)
            VALUES (?, ?, ?, ?, 'phone', TRUE)
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, newId)
            stmt.setString(2, phoneHash)
            stmt.setBytes(3, encryptedPhone)
            stmt.setString(4, masked)
            stmt.executeUpdate()
        }
        return AuthUserRecord(newId, masked, "phone", true, false)
    }

    fun upsertFederatedUser(
        provider: String,
        subject: String,
        email: String?
    ): AuthUserRecord = withAuthServiceTx { conn ->
        require(provider == "google" || provider == "apple")
        val subjectHash = crypto.hmacSha256Hex("$provider:$subject")
        val masked = if (!email.isNullOrBlank()) crypto.maskEmail(email) else "$provider user"
        val column = if (provider == "google") "google_subject_hash" else "apple_subject_hash"

        conn.prepareStatement(
            "SELECT id, email_masked, is_verified, profile_completed FROM users WHERE $column = ? LIMIT 1"
        ).use { stmt ->
            stmt.setString(1, subjectHash)
            stmt.executeQuery().use { rs ->
                if (rs.next()) {
                    return@withAuthServiceTx AuthUserRecord(
                        userId = rs.getObject("id", UUID::class.java),
                        maskedIdentifier = rs.getString("email_masked") ?: masked,
                        authProvider = provider,
                        verified = rs.getBoolean("is_verified"),
                        profileCompleted = rs.getBoolean("profile_completed")
                    )
                }
            }
        }

        val newId = UUID.randomUUID()
        conn.prepareStatement(
            """
            INSERT INTO users (id, $column, email_masked, auth_provider, is_verified)
            VALUES (?, ?, ?, ?, TRUE)
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, newId)
            stmt.setString(2, subjectHash)
            stmt.setString(3, masked)
            stmt.setString(4, provider)
            stmt.executeUpdate()
        }
        AuthUserRecord(newId, masked, provider, true, false)
    }

    fun issueRefreshToken(userId: UUID, deviceHash: String, ttlDays: Long = 30L): String =
        withAuthServiceTx { conn ->
            val raw = crypto.generateOpaqueToken(32)
            val hash = crypto.sha256Hex(raw)
            val familyId = UUID.randomUUID()
            val expiresAt = Timestamp.from(Instant.now().plus(ttlDays, ChronoUnit.DAYS))
            conn.prepareStatement(
                """
                INSERT INTO refresh_tokens (id, family_id, user_id, token_sha256, device_hash, expires_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, UUID.randomUUID())
                stmt.setObject(2, familyId)
                stmt.setObject(3, userId)
                stmt.setString(4, hash)
                stmt.setString(5, deviceHash)
                stmt.setTimestamp(6, expiresAt)
                stmt.executeUpdate()
            }
            raw
        }

    /**
     * Atomically rotates a refresh token. Replaying a previously rotated token revokes
     * the entire token family immediately to neutralize stolen-token attacks.
     */
    fun rotateRefreshToken(rawToken: String, deviceHash: String): RefreshDecision =
        withAuthServiceTx { conn ->
            val hash = crypto.sha256Hex(rawToken)
            var tokenId: UUID? = null
            var familyId: UUID? = null
            var userId: UUID? = null
            var storedDeviceHash: String? = null
            var expired = true
            var revoked = true

            conn.prepareStatement(
                """
                SELECT id, family_id, user_id, device_hash, expires_at, revoked_at
                FROM refresh_tokens
                WHERE token_sha256 = ?
                FOR UPDATE
                """.trimIndent()
            ).use { stmt ->
                stmt.setString(1, hash)
                stmt.executeQuery().use { rs ->
                    if (!rs.next()) return@withAuthServiceTx RefreshDecision.InvalidOrRevoked
                    tokenId = rs.getObject("id", UUID::class.java)
                    familyId = rs.getObject("family_id", UUID::class.java)
                    userId = rs.getObject("user_id", UUID::class.java)
                    storedDeviceHash = rs.getString("device_hash")
                    val exp = rs.getTimestamp("expires_at")?.toInstant() ?: Instant.EPOCH
                    expired = Instant.now().isAfter(exp)
                    revoked = rs.getTimestamp("revoked_at") != null
                }
            }

            if (storedDeviceHash.isNullOrBlank() || !crypto.constantTimeEqualsHex(storedDeviceHash!!, deviceHash)) {
                // Device mismatch indicates stolen token replay from another device; revoke entire family.
                conn.prepareStatement(
                    "UPDATE refresh_tokens SET revoked_at = NOW() WHERE family_id = ? AND revoked_at IS NULL"
                ).use { stmt ->
                    stmt.setObject(1, familyId)
                    stmt.executeUpdate()
                }
                return@withAuthServiceTx RefreshDecision.ReuseDetected
            }

            if (revoked) {
                // Token reuse attack detected: revoke the entire family.
                conn.prepareStatement(
                    "UPDATE refresh_tokens SET revoked_at = NOW() WHERE family_id = ? AND revoked_at IS NULL"
                ).use { stmt ->
                    stmt.setObject(1, familyId)
                    stmt.executeUpdate()
                }
                return@withAuthServiceTx RefreshDecision.ReuseDetected
            }

            if (expired) {
                return@withAuthServiceTx RefreshDecision.InvalidOrRevoked
            }

            val newId = UUID.randomUUID()
            val newRaw = crypto.generateOpaqueToken(32)
            val newHash = crypto.sha256Hex(newRaw)
            val expiresAt = Timestamp.from(Instant.now().plus(30, ChronoUnit.DAYS))

            conn.prepareStatement(
                """
                INSERT INTO refresh_tokens (id, family_id, user_id, token_sha256, device_hash, expires_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, newId)
                stmt.setObject(2, familyId)
                stmt.setObject(3, userId)
                stmt.setString(4, newHash)
                stmt.setString(5, deviceHash)
                stmt.setTimestamp(6, expiresAt)
                stmt.executeUpdate()
            }

            conn.prepareStatement(
                "UPDATE refresh_tokens SET revoked_at = NOW(), replaced_by_id = ? WHERE id = ?"
            ).use { stmt ->
                stmt.setObject(1, newId)
                stmt.setObject(2, tokenId)
                stmt.executeUpdate()
            }

            val user = findUserByIdTx(conn, userId!!)
                ?: return@withAuthServiceTx RefreshDecision.InvalidOrRevoked

            RefreshDecision.Rotated(user, newRaw)
        }

    fun revokeRefreshTokenFamily(rawToken: String) = withAuthServiceTx { conn ->
        val hash = crypto.sha256Hex(rawToken)
        conn.prepareStatement(
            """
            UPDATE refresh_tokens
            SET revoked_at = NOW()
            WHERE family_id = (SELECT family_id FROM refresh_tokens WHERE token_sha256 = ? LIMIT 1)
              AND revoked_at IS NULL
            """.trimIndent()
        ).use { stmt ->
            stmt.setString(1, hash)
            stmt.executeUpdate()
        }
    }

    /**
     * Reads the authenticated user's sanitized summary strictly under PostgreSQL RLS.
     */
    fun getProfileWithRls(userId: UUID): AuthUserRecord? = withUserRlsTx(userId) { conn ->
        findUserByIdTx(conn, userId)
    }

    /**
     * Reads the authenticated user's profile strictly under PostgreSQL RLS.
     */
    fun getFullProfileWithRls(userId: UUID): ProfileRecord? = withUserRlsTx(userId) { conn ->
        loadFullProfileTx(conn, userId)
    }

    private fun loadFullProfileTx(conn: Connection, userId: UUID): ProfileRecord? {
        val base = conn.prepareStatement(
            """
            SELECT id, display_name, username, date_of_birth, gender, bio, avatar_key,
                   profile_completed, is_badge_verified
            FROM users
            WHERE id = ? AND is_active = TRUE
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) return null
                ProfileRecord(
                    userId = rs.getObject("id", UUID::class.java),
                    displayName = rs.getString("display_name").orEmpty(),
                    username = rs.getString("username").orEmpty(),
                    dateOfBirth = rs.getDate("date_of_birth")?.toLocalDate()?.toString().orEmpty(),
                    gender = rs.getString("gender").orEmpty(),
                    bio = rs.getString("bio").orEmpty(),
                    avatarKey = rs.getString("avatar_key"),
                    profileCompleted = rs.getBoolean("profile_completed"),
                    isBadgeVerified = rs.getBoolean("is_badge_verified")
                )
            }
        }

        val (followersCount, followingCount) = queryFollowCountsTx(conn, userId)
        val backgrounds = listBackgroundsTx(conn, userId)
        return base.copy(
            followersCount = followersCount,
            followingCount = followingCount,
            backgroundPhotos = backgrounds
        )
    }

    private fun queryFollowCountsTx(conn: Connection, userId: UUID): Pair<Long, Long> {
        val followers = conn.prepareStatement(
            """
            SELECT COUNT(*) AS cnt
            FROM user_follows uf
            WHERE uf.followee_id = ?
              AND NOT EXISTS (
                  SELECT 1 FROM user_blocks ub
                  WHERE (ub.blocker_id = ? AND ub.blocked_id = uf.follower_id)
                     OR (ub.blocker_id = uf.follower_id AND ub.blocked_id = ?)
              )
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.setObject(2, userId)
            stmt.setObject(3, userId)
            stmt.executeQuery().use { rs -> if (rs.next()) rs.getLong("cnt") else 0L }
        }

        val following = conn.prepareStatement(
            """
            SELECT COUNT(*) AS cnt
            FROM user_follows uf
            WHERE uf.follower_id = ?
              AND NOT EXISTS (
                  SELECT 1 FROM user_blocks ub
                  WHERE (ub.blocker_id = ? AND ub.blocked_id = uf.followee_id)
                     OR (ub.blocker_id = uf.followee_id AND ub.blocked_id = ?)
              )
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.setObject(2, userId)
            stmt.setObject(3, userId)
            stmt.executeQuery().use { rs -> if (rs.next()) rs.getLong("cnt") else 0L }
        }

        return followers to following
    }

    private fun listBackgroundsTx(conn: Connection, userId: UUID): List<ProfileBackgroundRecord> {
        val items = mutableListOf<ProfileBackgroundRecord>()
        conn.prepareStatement(
            """
            SELECT id, image_key, sort_order, width, height
            FROM profile_background_photos
            WHERE user_id = ?
            ORDER BY sort_order ASC, created_at ASC
            LIMIT 5
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { rs ->
                while (rs.next()) {
                    items.add(
                        ProfileBackgroundRecord(
                            id = rs.getObject("id", UUID::class.java),
                            imageKey = rs.getString("image_key"),
                            sortOrder = rs.getInt("sort_order"),
                            width = rs.getInt("width"),
                            height = rs.getInt("height")
                        )
                    )
                }
            }
        }
        return items
    }

    /**
     * Atomically appends a profile background photo under RLS, locking the user row
     * so parallel uploads cannot bypass the strict 5-photo limit.
     */
    fun addBackgroundPhotoWithRls(
        userId: UUID,
        imageKey: String,
        width: Int,
        height: Int
    ): BackgroundAddDecision = withUserRlsTx(userId) { conn ->
        val exists = conn.prepareStatement(
            "SELECT 1 FROM users WHERE id = ? AND is_active = TRUE LIMIT 1 FOR UPDATE"
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { rs -> rs.next() }
        }
        if (!exists) return@withUserRlsTx BackgroundAddDecision.NotFound

        val existing = listBackgroundsTx(conn, userId)
        if (existing.size >= 5) {
            return@withUserRlsTx BackgroundAddDecision.LimitReached
        }

        val photoId = UUID.randomUUID()
        val sortOrder = existing.size
        conn.prepareStatement(
            """
            INSERT INTO profile_background_photos (id, user_id, image_key, sort_order, width, height)
            VALUES (?, ?, ?, ?, ?, ?)
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, photoId)
            stmt.setObject(2, userId)
            stmt.setString(3, imageKey)
            stmt.setInt(4, sortOrder)
            stmt.setInt(5, width)
            stmt.setInt(6, height)
            stmt.executeUpdate()
        }

        val created = ProfileBackgroundRecord(
            id = photoId,
            imageKey = imageKey,
            sortOrder = sortOrder,
            width = width,
            height = height
        )
        BackgroundAddDecision.Added(created, existing + created)
    }

    /**
     * Deletes an owner's background photo under RLS and compacts remaining sort orders 0..N-1.
     */
    fun deleteBackgroundPhotoWithRls(
        userId: UUID,
        photoId: UUID
    ): BackgroundDeleteDecision = withUserRlsTx(userId) { conn ->
        conn.prepareStatement(
            "SELECT 1 FROM users WHERE id = ? AND is_active = TRUE LIMIT 1 FOR UPDATE"
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) return@withUserRlsTx BackgroundDeleteDecision.NotFound
            }
        }

        val deletedKey = conn.prepareStatement(
            """
            DELETE FROM profile_background_photos
            WHERE id = ? AND user_id = ?
            RETURNING image_key
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, photoId)
            stmt.setObject(2, userId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) return@withUserRlsTx BackgroundDeleteDecision.NotFound
                rs.getString("image_key")
            }
        }

        val remaining = listBackgroundsTx(conn, userId)
        val reindexed = remaining.mapIndexed { idx, item ->
            if (item.sortOrder != idx) {
                conn.prepareStatement(
                    "UPDATE profile_background_photos SET sort_order = ? WHERE id = ? AND user_id = ?"
                ).use { stmt ->
                    stmt.setInt(1, idx)
                    stmt.setObject(2, item.id)
                    stmt.setObject(3, userId)
                    stmt.executeUpdate()
                }
            }
            item.copy(sortOrder = idx)
        }
        BackgroundDeleteDecision.Deleted(deletedKey, reindexed)
    }

    /**
     * Atomically reorders the owner's background photos under RLS. Requires the submitted IDs
     * to match the exact set of photos currently owned by the user (blocks IDOR/duplicates).
     */
    fun reorderBackgroundPhotosWithRls(
        userId: UUID,
        orderedIds: List<UUID>
    ): List<ProfileBackgroundRecord>? = withUserRlsTx(userId) { conn ->
        conn.prepareStatement(
            "SELECT 1 FROM users WHERE id = ? AND is_active = TRUE LIMIT 1 FOR UPDATE"
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) return@withUserRlsTx null
            }
        }

        val current = listBackgroundsTx(conn, userId)
        val currentMap = current.associateBy { it.id }
        if (orderedIds.size != current.size || orderedIds.toSet() != currentMap.keys) {
            return@withUserRlsTx null
        }

        orderedIds.forEachIndexed { idx, id ->
            conn.prepareStatement(
                "UPDATE profile_background_photos SET sort_order = ? WHERE id = ? AND user_id = ?"
            ).use { stmt ->
                stmt.setInt(1, idx)
                stmt.setObject(2, id)
                stmt.setObject(3, userId)
                stmt.executeUpdate()
            }
        }

        orderedIds.mapIndexed { idx, id ->
            currentMap.getValue(id).copy(sortOrder = idx)
        }
    }

    /**
     * Checks global case-insensitive username availability while returning only a boolean.
     * Runs inside controlled auth_service context so no other user rows are ever exposed.
     */
    fun isUsernameAvailable(username: String, excludeUserId: UUID): Boolean = withAuthServiceTx { conn ->
        conn.prepareStatement(
            "SELECT 1 FROM users WHERE LOWER(username) = LOWER(?) AND id <> ? LIMIT 1"
        ).use { stmt ->
            stmt.setString(1, username)
            stmt.setObject(2, excludeUserId)
            stmt.executeQuery().use { rs -> !rs.next() }
        }
    }

    /**
     * Updates the authenticated user's own profile strictly under PostgreSQL RLS.
     * Handles unique username violations (SQLState 23505) atomically.
     */
    fun updateProfileWithRls(
        userId: UUID,
        displayName: String,
        username: String,
        dateOfBirth: java.time.LocalDate,
        gender: String,
        bio: String
    ): ProfileUpdateDecision = try {
        withUserRlsTx(userId) { conn ->
            conn.prepareStatement(
                """
                UPDATE users
                SET display_name = ?,
                    username = ?,
                    date_of_birth = ?,
                    gender = ?,
                    bio = ?,
                    profile_completed = TRUE,
                    updated_at = NOW()
                WHERE id = ? AND is_active = TRUE
                RETURNING id, display_name, username, date_of_birth, gender, bio, avatar_key,
                          profile_completed, is_badge_verified
                """.trimIndent()
            ).use { stmt ->
                stmt.setString(1, displayName)
                stmt.setString(2, username)
                stmt.setDate(3, java.sql.Date.valueOf(dateOfBirth))
                stmt.setString(4, gender)
                stmt.setString(5, bio)
                stmt.setObject(6, userId)
                stmt.executeQuery().use { rs ->
                    if (!rs.next()) return@withUserRlsTx ProfileUpdateDecision.NotFound
                    val (followers, following) = queryFollowCountsTx(conn, userId)
                    val backgrounds = listBackgroundsTx(conn, userId)
                    ProfileUpdateDecision.Updated(
                        ProfileRecord(
                            userId = rs.getObject("id", UUID::class.java),
                            displayName = rs.getString("display_name").orEmpty(),
                            username = rs.getString("username").orEmpty(),
                            dateOfBirth = rs.getDate("date_of_birth")?.toLocalDate()?.toString().orEmpty(),
                            gender = rs.getString("gender").orEmpty(),
                            bio = rs.getString("bio").orEmpty(),
                            avatarKey = rs.getString("avatar_key"),
                            profileCompleted = rs.getBoolean("profile_completed"),
                            isBadgeVerified = rs.getBoolean("is_badge_verified"),
                            followersCount = followers,
                            followingCount = following,
                            backgroundPhotos = backgrounds
                        )
                    )
                }
            }
        }
    } catch (ex: java.sql.SQLException) {
        if (ex.sqlState == "23505") {
            ProfileUpdateDecision.UsernameTaken
        } else {
            throw ex
        }
    }

    /**
     * Updates the user's avatar key under RLS and returns the previous key for cleanup.
     */
    fun updateAvatarKeyWithRls(userId: UUID, newAvatarKey: String): String? = withUserRlsTx(userId) { conn ->
        var previousKey: String? = null
        conn.prepareStatement(
            "SELECT avatar_key FROM users WHERE id = ? AND is_active = TRUE LIMIT 1 FOR UPDATE"
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) return@withUserRlsTx null
                previousKey = rs.getString("avatar_key")
            }
        }
        conn.prepareStatement(
            "UPDATE users SET avatar_key = ?, updated_at = NOW() WHERE id = ? AND is_active = TRUE"
        ).use { stmt ->
            stmt.setString(1, newAvatarKey)
            stmt.setObject(2, userId)
            stmt.executeUpdate()
        }
        previousKey
    }

    private fun findUserByIdTx(conn: Connection, userId: UUID): AuthUserRecord? {
        conn.prepareStatement(
            "SELECT id, phone_masked, email_masked, auth_provider, is_verified, profile_completed FROM users WHERE id = ? AND is_active = TRUE LIMIT 1"
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) return null
                val provider = rs.getString("auth_provider")
                val masked = rs.getString("phone_masked")
                    ?: rs.getString("email_masked")
                    ?: "$provider user"
                return AuthUserRecord(
                    userId = rs.getObject("id", UUID::class.java),
                    maskedIdentifier = masked,
                    authProvider = provider,
                    verified = rs.getBoolean("is_verified"),
                    profileCompleted = rs.getBoolean("profile_completed")
                )
            }
        }
    }

    fun appendAuditLog(
        eventType: String,
        outcome: String,
        requestId: String,
        actorUserId: UUID? = null,
        ipHash: String? = null,
        deviceHash: String? = null,
        detailsJson: String = "{}"
    ) = runCatching {
        withAuthServiceTx { conn ->
            conn.prepareStatement(
                """
                INSERT INTO auth_audit_logs
                    (event_type, outcome, request_id, actor_user_id, ip_hash, device_hash, details_json)
                VALUES (?, ?, ?, ?, ?, ?, ?::jsonb)
                """.trimIndent()
            ).use { stmt ->
                stmt.setString(1, eventType)
                stmt.setString(2, outcome)
                stmt.setString(3, requestId)
                stmt.setObject(4, actorUserId)
                stmt.setString(5, ipHash)
                stmt.setString(6, deviceHash)
                stmt.setString(7, detailsJson)
                stmt.executeUpdate()
            }
        }
    }

    /**
     * Atomic fixed-window API rate limiter backed by PostgreSQL so limits hold
     * consistently across horizontally scaled Ktor instances.
     */
    fun consumeApiRateLimit(
        scope: String,
        keyHash: String,
        windowSeconds: Long,
        maxRequests: Int
    ): RateLimitDecision = withAuthServiceTx { conn ->
        val safeWindow = windowSeconds.coerceIn(10L, 3600L)
        val nowEpoch = Instant.now().epochSecond
        val bucketEpoch = (nowEpoch / safeWindow) * safeWindow
        val bucketStart = Timestamp.from(Instant.ofEpochSecond(bucketEpoch))
        val retryAfter = ((bucketEpoch + safeWindow) - nowEpoch).coerceIn(1L, safeWindow).toInt()

        // Opportunistic stale bucket pruning (strictly parameterized)
        val staleCutoff = Timestamp.from(Instant.ofEpochSecond(bucketEpoch - safeWindow * 2L))
        conn.prepareStatement(
            "DELETE FROM api_rate_limits WHERE scope = ? AND bucket_start < ?"
        ).use { stmt ->
            stmt.setString(1, scope)
            stmt.setTimestamp(2, staleCutoff)
            stmt.executeUpdate()
        }

        val currentCount = conn.prepareStatement(
            """
            INSERT INTO api_rate_limits (scope, key_hash, bucket_start, request_count)
            VALUES (?, ?, ?, 1)
            ON CONFLICT (scope, key_hash, bucket_start)
            DO UPDATE SET request_count = api_rate_limits.request_count + 1
            RETURNING request_count
            """.trimIndent()
        ).use { stmt ->
            stmt.setString(1, scope)
            stmt.setString(2, keyHash)
            stmt.setTimestamp(3, bucketStart)
            stmt.executeQuery().use { rs ->
                if (rs.next()) rs.getInt("request_count") else 1
            }
        }

        if (currentCount > maxRequests) {
            RateLimitDecision.Blocked(scope, retryAfter)
        } else {
            RateLimitDecision.Allowed
        }
    }

    /**
     * Updates the authenticated user's own coarse, non-PII discovery signals under RLS.
     */
    fun updateDiscoverySignalsWithRls(userId: UUID, signals: DiscoverySignals) = withUserRlsTx(userId) { conn ->
        conn.prepareStatement(
            """
            UPDATE users
            SET country_iso = COALESCE(?, country_iso),
                timezone_id = COALESCE(?, timezone_id),
                language_tag = COALESCE(?, language_tag),
                last_active_at = NOW(),
                updated_at = NOW()
            WHERE id = ? AND is_active = TRUE
            """.trimIndent()
        ).use { stmt ->
            if (signals.countryIso != null) stmt.setString(1, signals.countryIso) else stmt.setNull(1, Types.VARCHAR)
            if (signals.timezoneId != null) stmt.setString(2, signals.timezoneId) else stmt.setNull(2, Types.VARCHAR)
            if (signals.languageTag != null) stmt.setString(3, signals.languageTag) else stmt.setNull(3, Types.VARCHAR)
            stmt.setObject(4, userId)
            stmt.executeUpdate()
        }
    }

    /**
     * Server-side Contacts directory and nearby recommendation engine.
     * Returns strictly public non-PII projection (never phones, emails, DOB, or hashes).
     * Excludes self, inactive accounts, incomplete profiles, and bidirectionally blocked users.
     */
    fun listContacts(
        viewerId: UUID,
        tab: ContactsTab,
        sort: ContactsSort,
        sanitizedQuery: String,
        hintSignals: DiscoverySignals,
        limit: Int,
        offset: Int
    ): ContactsPageRecord = withAuthServiceTx { conn ->
        var viewerCountry = hintSignals.countryIso
        var viewerTz = hintSignals.timezoneId
        var viewerLang = hintSignals.languageTag

        // Load viewer's stored coarse signals and refresh last_active_at.
        conn.prepareStatement(
            """
            UPDATE users
            SET country_iso = COALESCE(country_iso, ?),
                timezone_id = COALESCE(timezone_id, ?),
                language_tag = COALESCE(language_tag, ?),
                last_active_at = NOW()
            WHERE id = ? AND is_active = TRUE
            RETURNING country_iso, timezone_id, language_tag
            """.trimIndent()
        ).use { stmt ->
            if (viewerCountry != null) stmt.setString(1, viewerCountry) else stmt.setNull(1, Types.VARCHAR)
            if (viewerTz != null) stmt.setString(2, viewerTz) else stmt.setNull(2, Types.VARCHAR)
            if (viewerLang != null) stmt.setString(3, viewerLang) else stmt.setNull(3, Types.VARCHAR)
            stmt.setObject(4, viewerId)
            stmt.executeQuery().use { rs ->
                if (rs.next()) {
                    viewerCountry = rs.getString("country_iso") ?: viewerCountry
                    viewerTz = rs.getString("timezone_id") ?: viewerTz
                    viewerLang = rs.getString("language_tag") ?: viewerLang
                }
            }
        }

        val tabFilterSql = when (tab) {
            ContactsTab.ALL -> ""
            ContactsTab.FOLLOWERS -> "AND their_follow.follower_id IS NOT NULL"
            ContactsTab.FOLLOWING -> "AND my_follow.followee_id IS NOT NULL"
        }

        val searchFilterSql = if (sanitizedQuery.isNotEmpty()) {
            "AND (LOWER(u.display_name) LIKE LOWER(?) ESCAPE '\\' OR LOWER(u.username) LIKE LOWER(?) ESCAPE '\\')"
        } else {
            ""
        }

        val orderBySql = when (sort) {
            ContactsSort.DEFAULT -> "score DESC, is_nearby DESC, u.last_active_at DESC, LOWER(u.display_name) ASC"
            ContactsSort.NEARBY -> "is_nearby DESC, score DESC, u.last_active_at DESC, LOWER(u.display_name) ASC"
            ContactsSort.RECENT -> "u.last_active_at DESC, score DESC, LOWER(u.display_name) ASC"
            ContactsSort.NAME -> "LOWER(u.display_name) ASC, LOWER(u.username) ASC"
        }

        val queryLimit = limit + 1 // fetch one extra row to know accurately if more exist
        val sql = """
            WITH my_followings AS (
                SELECT followee_id FROM user_follows WHERE follower_id = ?
            )
            SELECT
                u.id,
                COALESCE(u.display_name, u.username) AS display_name,
                u.username,
                u.avatar_key,
                nick.nickname AS viewer_nickname,
                (my_follow.followee_id IS NOT NULL) AS i_follow,
                (their_follow.follower_id IS NOT NULL) AS follows_me,
                (
                    (?::text IS NOT NULL AND u.country_iso = ?::text)
                    OR (?::text IS NOT NULL AND u.timezone_id = ?::text)
                ) AS is_nearby,
                COALESCE(mutuals.cnt, 0) AS mutual_count,
                (
                    CASE WHEN ?::text IS NOT NULL AND u.country_iso = ?::text THEN 40 ELSE 0 END
                    + CASE WHEN ?::text IS NOT NULL AND u.timezone_id = ?::text THEN 25 ELSE 0 END
                    + CASE WHEN ?::text IS NOT NULL AND u.language_tag = ?::text THEN 10 ELSE 0 END
                    + CASE WHEN their_follow.follower_id IS NOT NULL THEN 30 ELSE 0 END
                    + LEAST(COALESCE(mutuals.cnt, 0) * 15, 45)
                    + CASE
                        WHEN u.last_active_at >= NOW() - INTERVAL '7 days' THEN 10
                        WHEN u.last_active_at >= NOW() - INTERVAL '30 days' THEN 5
                        ELSE 0
                      END
                    + CASE WHEN u.avatar_key IS NOT NULL THEN 5 ELSE 0 END
                ) AS score
            FROM users u
            LEFT JOIN user_follows my_follow
                ON my_follow.follower_id = ? AND my_follow.followee_id = u.id
            LEFT JOIN user_follows their_follow
                ON their_follow.follower_id = u.id AND their_follow.followee_id = ?
            LEFT JOIN user_nicknames nick
                ON nick.viewer_id = ? AND nick.target_id = u.id
            LEFT JOIN LATERAL (
                SELECT COUNT(*)::int AS cnt
                FROM user_follows uf2
                JOIN my_followings mf ON mf.followee_id = uf2.follower_id
                WHERE uf2.followee_id = u.id
            ) mutuals ON TRUE
            WHERE u.is_active = TRUE
              AND u.profile_completed = TRUE
              AND u.username IS NOT NULL
              AND u.id <> ?
              AND NOT EXISTS (
                  SELECT 1 FROM user_blocks b
                  WHERE (b.blocker_id = ? AND b.blocked_id = u.id)
                     OR (b.blocker_id = u.id AND b.blocked_id = ?)
              )
              $tabFilterSql
              $searchFilterSql
            ORDER BY $orderBySql
            LIMIT ? OFFSET ?
        """.trimIndent()

        val collected = mutableListOf<ContactRecord>()
        conn.prepareStatement(sql).use { stmt ->
            var idx = 1
            stmt.setObject(idx++, viewerId) // my_followings CTE
            // is_nearby
            setNullableText(stmt, idx++, viewerCountry)
            setNullableText(stmt, idx++, viewerCountry)
            setNullableText(stmt, idx++, viewerTz)
            setNullableText(stmt, idx++, viewerTz)
            // score
            setNullableText(stmt, idx++, viewerCountry)
            setNullableText(stmt, idx++, viewerCountry)
            setNullableText(stmt, idx++, viewerTz)
            setNullableText(stmt, idx++, viewerTz)
            setNullableText(stmt, idx++, viewerLang)
            setNullableText(stmt, idx++, viewerLang)
            // joins and filters
            stmt.setObject(idx++, viewerId) // my_follow
            stmt.setObject(idx++, viewerId) // their_follow
            stmt.setObject(idx++, viewerId) // user_nicknames
            stmt.setObject(idx++, viewerId) // u.id <> viewerId
            stmt.setObject(idx++, viewerId) // block check 1
            stmt.setObject(idx++, viewerId) // block check 2
            if (sanitizedQuery.isNotEmpty()) {
                val pattern = ContactsValidator.escapeSqlLikePattern(sanitizedQuery)
                stmt.setString(idx++, pattern)
                stmt.setString(idx++, pattern)
            }
            stmt.setInt(idx++, queryLimit)
            stmt.setInt(idx, offset)

            stmt.executeQuery().use { rs ->
                while (rs.next()) {
                    val iFollow = rs.getBoolean("i_follow")
                    val followsMe = rs.getBoolean("follows_me")
                    val relationship = when {
                        iFollow && followsMe -> RelationshipState.FRIENDS
                        iFollow -> RelationshipState.FOLLOWING
                        followsMe -> RelationshipState.FOLLOW_BACK
                        else -> RelationshipState.NONE
                    }
                    collected.add(
                        ContactRecord(
                            userId = rs.getObject("id", UUID::class.java),
                            displayName = rs.getString("display_name").orEmpty(),
                            username = rs.getString("username").orEmpty(),
                            avatarKey = rs.getString("avatar_key"),
                            relationship = relationship,
                            isNearby = rs.getBoolean("is_nearby"),
                            mutualCount = rs.getInt("mutual_count"),
                            nickname = rs.getString("viewer_nickname")
                        )
                    )
                }
            }
        }

        val hasMore = collected.size > limit
        val pageItems = if (hasMore) collected.take(limit) else collected
        ContactsPageRecord(
            items = pageItems,
            nextOffset = if (hasMore) offset + limit else null,
            hasMore = hasMore
        )
    }

    /**
     * Atomically applies an idempotent follow or unfollow mutation between viewer and target.
     * Enforces self-follow prevention, target existence/active state, block checks, and computes
     * the authoritative relationship state strictly on the server.
     */
    fun mutateFollowRelation(
        actorUserId: UUID,
        targetUserId: UUID,
        action: FollowAction,
        idempotencyKey: String?
    ): FollowMutationDecision = withAuthServiceTx { conn ->
        if (actorUserId == targetUserId) {
            return@withAuthServiceTx FollowMutationDecision.SelfActionNotAllowed
        }

        // Check idempotency key first so offline auto-retries are strictly replay-safe.
        if (!idempotencyKey.isNullOrBlank()) {
            conn.prepareStatement(
                """
                SELECT resulting_relationship
                FROM follow_mutation_idempotency
                WHERE actor_user_id = ? AND idempotency_key = ?
                LIMIT 1
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, actorUserId)
                stmt.setString(2, idempotencyKey)
                stmt.executeQuery().use { rs ->
                    if (rs.next()) {
                        val rel = RelationshipState.entries.firstOrNull {
                            it.name == rs.getString("resulting_relationship")
                        } ?: RelationshipState.NONE
                        return@withAuthServiceTx FollowMutationDecision.Applied(targetUserId, rel)
                    }
                }
            }
        }

        // Verify target exists, is active, completed profile, and no block exists in either direction.
        val targetAccessible = conn.prepareStatement(
            """
            SELECT 1 FROM users u
            WHERE u.id = ?
              AND u.is_active = TRUE
              AND u.profile_completed = TRUE
              AND u.username IS NOT NULL
              AND NOT EXISTS (
                  SELECT 1 FROM user_blocks b
                  WHERE (b.blocker_id = ? AND b.blocked_id = u.id)
                     OR (b.blocker_id = u.id AND b.blocked_id = ?)
              )
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, targetUserId)
            stmt.setObject(2, actorUserId)
            stmt.setObject(3, actorUserId)
            stmt.executeQuery().use { rs -> rs.next() }
        }
        if (!targetAccessible) {
            return@withAuthServiceTx FollowMutationDecision.TargetNotFoundOrUnavailable
        }

        when (action) {
            FollowAction.FOLLOW -> {
                conn.prepareStatement(
                    """
                    INSERT INTO user_follows (follower_id, followee_id)
                    VALUES (?, ?)
                    ON CONFLICT (follower_id, followee_id) DO NOTHING
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, actorUserId)
                    stmt.setObject(2, targetUserId)
                    stmt.executeUpdate()
                }
            }
            FollowAction.UNFOLLOW -> {
                conn.prepareStatement(
                    "DELETE FROM user_follows WHERE follower_id = ? AND followee_id = ?"
                ).use { stmt ->
                    stmt.setObject(1, actorUserId)
                    stmt.setObject(2, targetUserId)
                    stmt.executeUpdate()
                }
            }
        }

        val iFollow = conn.prepareStatement(
            "SELECT 1 FROM user_follows WHERE follower_id = ? AND followee_id = ? LIMIT 1"
        ).use { stmt ->
            stmt.setObject(1, actorUserId)
            stmt.setObject(2, targetUserId)
            stmt.executeQuery().use { rs -> rs.next() }
        }
        val followsMe = conn.prepareStatement(
            "SELECT 1 FROM user_follows WHERE follower_id = ? AND followee_id = ? LIMIT 1"
        ).use { stmt ->
            stmt.setObject(1, targetUserId)
            stmt.setObject(2, actorUserId)
            stmt.executeQuery().use { rs -> rs.next() }
        }

        val resulting = when {
            iFollow && followsMe -> RelationshipState.FRIENDS
            iFollow -> RelationshipState.FOLLOWING
            followsMe -> RelationshipState.FOLLOW_BACK
            else -> RelationshipState.NONE
        }

        if (!idempotencyKey.isNullOrBlank()) {
            conn.prepareStatement(
                """
                INSERT INTO follow_mutation_idempotency
                    (actor_user_id, idempotency_key, target_user_id, action, resulting_relationship)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (actor_user_id, idempotency_key) DO NOTHING
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, actorUserId)
                stmt.setString(2, idempotencyKey)
                stmt.setObject(3, targetUserId)
                stmt.setString(4, action.name)
                stmt.setString(5, resulting.name)
                stmt.executeUpdate()
            }
        }

        FollowMutationDecision.Applied(targetUserId, resulting)
    }

    private fun readCounts(conn: Connection, userId: UUID): UserCountsRecord {
        val followers = conn.prepareStatement(
            """
            SELECT COUNT(*)::bigint AS cnt
            FROM user_follows uf
            JOIN users u ON u.id = uf.follower_id
            WHERE uf.followee_id = ?
              AND u.is_active = TRUE
              AND u.profile_completed = TRUE
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { rs -> if (rs.next()) rs.getLong("cnt") else 0L }
        }
        val following = conn.prepareStatement(
            """
            SELECT COUNT(*)::bigint AS cnt
            FROM user_follows uf
            JOIN users u ON u.id = uf.followee_id
            WHERE uf.follower_id = ?
              AND u.is_active = TRUE
              AND u.profile_completed = TRUE
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { rs -> if (rs.next()) rs.getLong("cnt") else 0L }
        }
        return UserCountsRecord(
            followersCount = followers,
            followingCount = following,
            subscribersCount = 0L
        )
    }

    fun getCountsForUser(userId: UUID): UserCountsRecord = withAuthServiceTx { conn ->
        readCounts(conn, userId)
    }

    fun getPublicUserProfile(viewerId: UUID, targetUserId: UUID): PublicProfileLookupResult = withAuthServiceTx { conn ->
        loadPublicProfile(conn, viewerId, targetUserId)
    }

    fun getPublicUserProfileByUsername(viewerId: UUID, username: String): PublicProfileLookupResult = withAuthServiceTx { conn ->
        val resolvedId = conn.prepareStatement(
            """
            SELECT id FROM users
            WHERE LOWER(username) = LOWER(?)
              AND is_active = TRUE
              AND profile_completed = TRUE
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setString(1, username)
            stmt.executeQuery().use { rs ->
                if (rs.next()) rs.getObject("id", UUID::class.java) else null
            }
        } ?: return@withAuthServiceTx PublicProfileLookupResult.NotFound

        loadPublicProfile(conn, viewerId, resolvedId)
    }

    private fun loadPublicProfile(conn: Connection, viewerId: UUID, targetUserId: UUID): PublicProfileLookupResult {
        val row = conn.prepareStatement(
            """
            SELECT
                u.id,
                COALESCE(u.display_name, u.username) AS display_name,
                u.username,
                COALESCE(u.bio, '') AS bio,
                u.avatar_key,
                COALESCE(u.is_badge_verified, FALSE) AS is_badge_verified,
                EXISTS (
                    SELECT 1 FROM user_blocks b
                    WHERE b.blocker_id = ? AND b.blocked_id = u.id
                ) AS blocked_by_viewer,
                EXISTS (
                    SELECT 1 FROM user_blocks b
                    WHERE b.blocker_id = u.id AND b.blocked_id = ?
                ) AS blocked_by_target,
                EXISTS (
                    SELECT 1 FROM user_follows f
                    WHERE f.follower_id = ? AND f.followee_id = u.id
                ) AS i_follow,
                EXISTS (
                    SELECT 1 FROM user_follows f
                    WHERE f.follower_id = u.id AND f.followee_id = ?
                ) AS follows_me,
                (
                    SELECT n.nickname FROM user_nicknames n
                    WHERE n.viewer_id = ? AND n.target_id = u.id
                    LIMIT 1
                ) AS viewer_nickname
            FROM users u
            WHERE u.id = ?
              AND u.is_active = TRUE
              AND u.profile_completed = TRUE
              AND u.username IS NOT NULL
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, viewerId)
            stmt.setObject(2, viewerId)
            stmt.setObject(3, viewerId)
            stmt.setObject(4, viewerId)
            stmt.setObject(5, viewerId)
            stmt.setObject(6, targetUserId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) return PublicProfileLookupResult.NotFound
                val blockedByTarget = rs.getBoolean("blocked_by_target")
                if (blockedByTarget && viewerId != targetUserId) {
                    return PublicProfileLookupResult.BlockedByTarget(targetUserId)
                }
                val blockedByViewer = rs.getBoolean("blocked_by_viewer")
                val iFollow = rs.getBoolean("i_follow")
                val followsMe = rs.getBoolean("follows_me")
                val relationship = when {
                    blockedByViewer -> RelationshipState.NONE
                    iFollow && followsMe -> RelationshipState.FRIENDS
                    iFollow -> RelationshipState.FOLLOWING
                    followsMe -> RelationshipState.FOLLOW_BACK
                    else -> RelationshipState.NONE
                }
                Triple(
                    PublicProfileRecord(
                        userId = rs.getObject("id", UUID::class.java),
                        displayName = rs.getString("display_name").orEmpty(),
                        username = rs.getString("username").orEmpty(),
                        bio = if (blockedByViewer) "" else rs.getString("bio").orEmpty(),
                        avatarKey = rs.getString("avatar_key"),
                        isVerified = rs.getBoolean("is_badge_verified"),
                        followersCount = 0L,
                        followingCount = 0L,
                        subscribersCount = 0L,
                        relationship = relationship,
                        nickname = rs.getString("viewer_nickname"),
                        isBlockedByViewer = blockedByViewer,
                        isBlockedByTarget = false,
                        backgroundPhotos = emptyList()
                    ),
                    blockedByViewer,
                    rs.getObject("id", UUID::class.java)
                )
            }
        }

        val baseProfile = row.first
        val blockedByViewer = row.second
        val resolvedId = row.third
        if (blockedByViewer) {
            return PublicProfileLookupResult.BlockedByViewer(baseProfile)
        }

        val counts = readCounts(conn, resolvedId)
        val backgrounds = conn.prepareStatement(
            """
            SELECT id, image_key, sort_order, width, height
            FROM profile_background_photos
            WHERE user_id = ?
            ORDER BY sort_order ASC, created_at ASC
            LIMIT 5
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, resolvedId)
            val list = mutableListOf<ProfileBackgroundRecord>()
            stmt.executeQuery().use { rs ->
                while (rs.next()) {
                    list.add(
                        ProfileBackgroundRecord(
                            id = rs.getObject("id", UUID::class.java),
                            imageKey = rs.getString("image_key").orEmpty(),
                            sortOrder = rs.getInt("sort_order"),
                            width = rs.getInt("width"),
                            height = rs.getInt("height")
                        )
                    )
                }
            }
            list
        }

        return PublicProfileLookupResult.Visible(
            baseProfile.copy(
                followersCount = counts.followersCount,
                followingCount = counts.followingCount,
                subscribersCount = counts.subscribersCount,
                backgroundPhotos = backgrounds
            )
        )
    }

    /**
     * Lists a target user's followers or following with viewer-scoped relationships and private nicknames.
     * Enforces bidirectional block filtering so blocked users cannot inspect lists or leak edges.
     */
    fun listUserConnections(
        viewerId: UUID,
        targetUserId: UUID,
        type: SocialListType,
        limit: Int,
        offset: Int
    ): ContactsPageRecord? = withAuthServiceTx { conn ->
        if (type == SocialListType.SUBSCRIBERS) {
            return@withAuthServiceTx ContactsPageRecord(items = emptyList(), nextOffset = null, hasMore = false)
        }

        // Verify target exists and neither user has blocked the other (unless self).
        val allowed = conn.prepareStatement(
            """
            SELECT 1 FROM users u
            WHERE u.id = ?
              AND u.is_active = TRUE
              AND u.profile_completed = TRUE
              AND (
                  u.id = ?
                  OR NOT EXISTS (
                      SELECT 1 FROM user_blocks b
                      WHERE (b.blocker_id = ? AND b.blocked_id = u.id)
                         OR (b.blocker_id = u.id AND b.blocked_id = ?)
                  )
              )
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, targetUserId)
            stmt.setObject(2, viewerId)
            stmt.setObject(3, viewerId)
            stmt.setObject(4, viewerId)
            stmt.executeQuery().use { rs -> rs.next() }
        }
        if (!allowed) return@withAuthServiceTx null

        val joinClause = when (type) {
            SocialListType.FOLLOWERS -> "JOIN user_follows edge ON edge.follower_id = u.id AND edge.followee_id = ?"
            SocialListType.FOLLOWING -> "JOIN user_follows edge ON edge.followee_id = u.id AND edge.follower_id = ?"
            SocialListType.SUBSCRIBERS -> return@withAuthServiceTx ContactsPageRecord(emptyList(), null, false)
        }

        val queryLimit = limit + 1
        val collected = mutableListOf<ContactRecord>()
        conn.prepareStatement(
            """
            SELECT
                u.id,
                COALESCE(u.display_name, u.username) AS display_name,
                u.username,
                u.avatar_key,
                nick.nickname AS viewer_nickname,
                (my_follow.followee_id IS NOT NULL) AS i_follow,
                (their_follow.follower_id IS NOT NULL) AS follows_me
            FROM users u
            $joinClause
            LEFT JOIN user_follows my_follow
                ON my_follow.follower_id = ? AND my_follow.followee_id = u.id
            LEFT JOIN user_follows their_follow
                ON their_follow.follower_id = u.id AND their_follow.followee_id = ?
            LEFT JOIN user_nicknames nick
                ON nick.viewer_id = ? AND nick.target_id = u.id
            WHERE u.is_active = TRUE
              AND u.profile_completed = TRUE
              AND u.username IS NOT NULL
              AND (
                  u.id = ?
                  OR NOT EXISTS (
                      SELECT 1 FROM user_blocks b
                      WHERE (b.blocker_id = ? AND b.blocked_id = u.id)
                         OR (b.blocker_id = u.id AND b.blocked_id = ?)
                  )
              )
            ORDER BY edge.created_at DESC, LOWER(u.display_name) ASC
            LIMIT ? OFFSET ?
            """.trimIndent()
        ).use { stmt ->
            var idx = 1
            stmt.setObject(idx++, targetUserId)
            stmt.setObject(idx++, viewerId)
            stmt.setObject(idx++, viewerId)
            stmt.setObject(idx++, viewerId)
            stmt.setObject(idx++, viewerId)
            stmt.setObject(idx++, viewerId)
            stmt.setObject(idx++, viewerId)
            stmt.setInt(idx++, queryLimit)
            stmt.setInt(idx, offset)
            stmt.executeQuery().use { rs ->
                while (rs.next()) {
                    val iFollow = rs.getBoolean("i_follow")
                    val followsMe = rs.getBoolean("follows_me")
                    val relationship = when {
                        iFollow && followsMe -> RelationshipState.FRIENDS
                        iFollow -> RelationshipState.FOLLOWING
                        followsMe -> RelationshipState.FOLLOW_BACK
                        else -> RelationshipState.NONE
                    }
                    collected.add(
                        ContactRecord(
                            userId = rs.getObject("id", UUID::class.java),
                            displayName = rs.getString("display_name").orEmpty(),
                            username = rs.getString("username").orEmpty(),
                            avatarKey = rs.getString("avatar_key"),
                            relationship = relationship,
                            isNearby = false,
                            mutualCount = 0,
                            nickname = rs.getString("viewer_nickname")
                        )
                    )
                }
            }
        }

        val hasMore = collected.size > limit
        ContactsPageRecord(
            items = if (hasMore) collected.take(limit) else collected,
            nextOffset = if (hasMore) offset + limit else null,
            hasMore = hasMore
        )
    }

    fun upsertNicknameWithRls(
        viewerId: UUID,
        targetUserId: UUID,
        nickname: String
    ): NicknameMutationDecision {
        if (viewerId == targetUserId) return NicknameMutationDecision.SelfActionNotAllowed

        // users table RLS isolates rows to app.current_user_id; verify target existence in service context first.
        val targetExists = withAuthServiceTx { conn ->
            conn.prepareStatement(
                "SELECT 1 FROM users WHERE id = ? AND is_active = TRUE AND profile_completed = TRUE LIMIT 1"
            ).use { stmt ->
                stmt.setObject(1, targetUserId)
                stmt.executeQuery().use { rs -> rs.next() }
            }
        }
        if (!targetExists) return NicknameMutationDecision.TargetNotFoundOrUnavailable

        return withUserRlsTx(viewerId) { conn ->
            conn.prepareStatement(
                """
                INSERT INTO user_nicknames (viewer_id, target_id, nickname, updated_at)
                VALUES (?, ?, ?, NOW())
                ON CONFLICT (viewer_id, target_id)
                DO UPDATE SET nickname = EXCLUDED.nickname, updated_at = NOW()
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, viewerId)
                stmt.setObject(2, targetUserId)
                stmt.setString(3, nickname)
                stmt.executeUpdate()
            }
            NicknameMutationDecision.Applied(targetUserId, nickname)
        }
    }

    fun deleteNicknameWithRls(
        viewerId: UUID,
        targetUserId: UUID
    ): NicknameMutationDecision = withUserRlsTx(viewerId) { conn ->
        if (viewerId == targetUserId) return@withUserRlsTx NicknameMutationDecision.SelfActionNotAllowed
        conn.prepareStatement(
            "DELETE FROM user_nicknames WHERE viewer_id = ? AND target_id = ?"
        ).use { stmt ->
            stmt.setObject(1, viewerId)
            stmt.setObject(2, targetUserId)
            stmt.executeUpdate()
        }
        NicknameMutationDecision.Applied(targetUserId, null)
    }

    fun blockUserAtomic(
        actorUserId: UUID,
        targetUserId: UUID
    ): BlockMutationDecision = withAuthServiceTx { conn ->
        if (actorUserId == targetUserId) return@withAuthServiceTx BlockMutationDecision.SelfActionNotAllowed

        val targetExists = conn.prepareStatement(
            "SELECT 1 FROM users WHERE id = ? AND is_active = TRUE LIMIT 1"
        ).use { stmt ->
            stmt.setObject(1, targetUserId)
            stmt.executeQuery().use { rs -> rs.next() }
        }
        if (!targetExists) return@withAuthServiceTx BlockMutationDecision.TargetNotFound

        conn.prepareStatement(
            """
            INSERT INTO user_blocks (blocker_id, blocked_id)
            VALUES (?, ?)
            ON CONFLICT (blocker_id, blocked_id) DO NOTHING
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, actorUserId)
            stmt.setObject(2, targetUserId)
            stmt.executeUpdate()
        }

        // Remove follow edges in both directions so blocked users lose social graph linkage.
        conn.prepareStatement(
            """
            DELETE FROM user_follows
            WHERE (follower_id = ? AND followee_id = ?)
               OR (follower_id = ? AND followee_id = ?)
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, actorUserId)
            stmt.setObject(2, targetUserId)
            stmt.setObject(3, targetUserId)
            stmt.setObject(4, actorUserId)
            stmt.executeUpdate()
        }

        BlockMutationDecision.Applied(
            targetUserId = targetUserId,
            blocked = true,
            actorCounts = readCounts(conn, actorUserId),
            targetCounts = readCounts(conn, targetUserId)
        )
    }

    fun unblockUserAtomic(
        actorUserId: UUID,
        targetUserId: UUID
    ): BlockMutationDecision = withAuthServiceTx { conn ->
        if (actorUserId == targetUserId) return@withAuthServiceTx BlockMutationDecision.SelfActionNotAllowed
        conn.prepareStatement(
            "DELETE FROM user_blocks WHERE blocker_id = ? AND blocked_id = ?"
        ).use { stmt ->
            stmt.setObject(1, actorUserId)
            stmt.setObject(2, targetUserId)
            stmt.executeUpdate()
        }
        BlockMutationDecision.Applied(
            targetUserId = targetUserId,
            blocked = false,
            actorCounts = readCounts(conn, actorUserId),
            targetCounts = readCounts(conn, targetUserId)
        )
    }

    fun resolvePublicUsernameExists(username: String): Pair<Boolean, UUID?> = withAuthServiceTx { conn ->
        conn.prepareStatement(
            """
            SELECT id FROM users
            WHERE LOWER(username) = LOWER(?)
              AND is_active = TRUE
              AND profile_completed = TRUE
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setString(1, username)
            stmt.executeQuery().use { rs ->
                if (rs.next()) {
                    true to rs.getObject("id", UUID::class.java)
                } else {
                    false to null
                }
            }
        }
    }

    fun submitReportAtomic(
        reporterId: UUID,
        targetUserId: UUID,
        reason: ReportReason,
        impersonatedUsername: String?,
        details: String,
        idempotencyKey: String
    ): ReportSubmitDecision = withAuthServiceTx { conn ->
        if (reporterId == targetUserId) return@withAuthServiceTx ReportSubmitDecision.SelfActionNotAllowed

        // Replay-safe idempotency check.
        conn.prepareStatement(
            """
            SELECT id, status FROM user_reports
            WHERE reporter_id = ? AND idempotency_key = ?
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, reporterId)
            stmt.setString(2, idempotencyKey)
            stmt.executeQuery().use { rs ->
                if (rs.next()) {
                    return@withAuthServiceTx ReportSubmitDecision.Submitted(
                        reportId = rs.getObject("id", UUID::class.java),
                        status = rs.getString("status").orEmpty(),
                        deduplicated = true
                    )
                }
            }
        }

        val targetExists = conn.prepareStatement(
            "SELECT 1 FROM users WHERE id = ? AND is_active = TRUE LIMIT 1"
        ).use { stmt ->
            stmt.setObject(1, targetUserId)
            stmt.executeQuery().use { rs -> rs.next() }
        }
        if (!targetExists) return@withAuthServiceTx ReportSubmitDecision.TargetNotFound

        val resolvedImpersonatedId: UUID? = if (!impersonatedUsername.isNullOrBlank()) {
            conn.prepareStatement(
                """
                SELECT id FROM users
                WHERE LOWER(username) = LOWER(?)
                  AND is_active = TRUE
                LIMIT 1
                """.trimIndent()
            ).use { stmt ->
                stmt.setString(1, impersonatedUsername)
                stmt.executeQuery().use { rs ->
                    if (rs.next()) rs.getObject("id", UUID::class.java) else null
                }
            }
        } else null

        val inserted = conn.prepareStatement(
            """
            INSERT INTO user_reports
                (reporter_id, target_id, reason_code, impersonated_username, impersonated_user_id, details, idempotency_key)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (reporter_id, idempotency_key) DO NOTHING
            RETURNING id, status
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, reporterId)
            stmt.setObject(2, targetUserId)
            stmt.setString(3, reason.wireValue)
            setNullableText(stmt, 4, impersonatedUsername)
            if (resolvedImpersonatedId != null) {
                stmt.setObject(5, resolvedImpersonatedId)
            } else {
                stmt.setNull(5, Types.OTHER)
            }
            stmt.setString(6, details)
            stmt.setString(7, idempotencyKey)
            stmt.executeQuery().use { rs ->
                if (rs.next()) rs.getObject("id", UUID::class.java) to rs.getString("status").orEmpty() else null
            }
        }

        if (inserted != null) {
            return@withAuthServiceTx ReportSubmitDecision.Submitted(
                reportId = inserted.first,
                status = inserted.second,
                deduplicated = false
            )
        }

        // Concurrent duplicate idempotency key fallback.
        conn.prepareStatement(
            "SELECT id, status FROM user_reports WHERE reporter_id = ? AND idempotency_key = ? LIMIT 1"
        ).use { stmt ->
            stmt.setObject(1, reporterId)
            stmt.setString(2, idempotencyKey)
            stmt.executeQuery().use { rs ->
                if (rs.next()) {
                    ReportSubmitDecision.Submitted(
                        reportId = rs.getObject("id", UUID::class.java),
                        status = rs.getString("status").orEmpty(),
                        deduplicated = true
                    )
                } else {
                    ReportSubmitDecision.TargetNotFound
                }
            }
        }
    }

    private fun setNullableText(stmt: java.sql.PreparedStatement, index: Int, value: String?) {
        if (value != null) {
            stmt.setString(index, value)
        } else {
            stmt.setNull(index, Types.VARCHAR)
        }
    }

    fun saveMediaBlob(
        mediaType: String,
        objectKey: String,
        ownerUserId: UUID,
        jpegBytes: ByteArray
    ) {
        require(mediaType == "avatar" || mediaType == "background") { "Invalid media type" }
        require(jpegBytes.isNotEmpty() && jpegBytes.size <= 1_048_576) { "Invalid media size" }
        withUserRlsTx(ownerUserId) { conn ->
            conn.prepareStatement(
                """
                INSERT INTO media_blobs (media_type, object_key, owner_user_id, content_type, data, byte_size)
                VALUES (?, ?, ?, 'image/jpeg', ?, ?)
                ON CONFLICT (media_type, object_key)
                DO UPDATE SET data = EXCLUDED.data, byte_size = EXCLUDED.byte_size, created_at = NOW()
                WHERE media_blobs.owner_user_id = EXCLUDED.owner_user_id
                """.trimIndent()
            ).use { stmt ->
                stmt.setString(1, mediaType)
                stmt.setString(2, objectKey)
                stmt.setObject(3, ownerUserId)
                stmt.setBytes(4, jpegBytes)
                stmt.setInt(5, jpegBytes.size)
                stmt.executeUpdate()
            }
        }
    }

    fun readMediaBlob(mediaType: String, objectKey: String): ByteArray? {
        if (mediaType != "avatar" && mediaType != "background") return null
        return withAuthServiceTx { conn ->
            conn.prepareStatement(
                """
                SELECT data FROM media_blobs
                WHERE media_type = ? AND object_key = ?
                LIMIT 1
                """.trimIndent()
            ).use { stmt ->
                stmt.setString(1, mediaType)
                stmt.setString(2, objectKey)
                stmt.executeQuery().use { rs ->
                    if (rs.next()) rs.getBytes("data") else null
                }
            }
        }
    }

    fun deleteMediaBlob(mediaType: String, objectKey: String, ownerUserId: UUID) {
        if (mediaType != "avatar" && mediaType != "background") return
        withUserRlsTx(ownerUserId) { conn ->
            conn.prepareStatement(
                "DELETE FROM media_blobs WHERE media_type = ? AND object_key = ? AND owner_user_id = ?"
            ).use { stmt ->
                stmt.setString(1, mediaType)
                stmt.setString(2, objectKey)
                stmt.setObject(3, ownerUserId)
                stmt.executeUpdate()
            }
        }
    }

    fun <T> borrowConnection(block: (Connection) -> T): T {
        dataSource.connection.use { conn ->
            try {
                val result = block(conn)
                conn.commit()
                return result
            } catch (t: Throwable) {
                runCatching { conn.rollback() }
                throw t
            }
        }
    }

    override fun close() {
        dataSource.close()
    }
}
