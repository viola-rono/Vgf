package com.telefam.forrum.backend.chat

import com.telefam.forrum.backend.auth.AuthDatabase
import java.sql.Connection
import java.sql.Timestamp
import java.sql.Types
import java.time.Instant
import java.util.UUID

data class SignedPreKeyRecord(
    val keyId: Int,
    val publicKey: String,
    val signature: String
)

data class OneTimePreKeyRecord(
    val keyId: Int,
    val publicKey: String
)

data class DevicePreKeyBundleRecord(
    val userId: UUID,
    val deviceId: String,
    val registrationId: Int,
    val identityKeyPub: String,
    val signedPreKey: SignedPreKeyRecord,
    val kyberPreKey: SignedPreKeyRecord? = null,
    val oneTimePreKey: OneTimePreKeyRecord? = null
)

data class ChatPrivacyRecord(
    val readReceipts: String = "ANYONE",
    val deliveryStatus: String = "ANYONE",
    val typingIndicators: String = "ANYONE",
    val whoCanScreenshot: String = "ANYONE",
    val whoCanShareChats: String = "ANYONE",
    val whoCanSaveMedia: String = "ANYONE",
    val whoCanCopyMessage: String = "ANYONE",
    val onlineIndicators: String = "ANYONE",
    val lastSeen: String = "ANYONE",
    val whoCanMessage: String = "ANYONE",
    val whoCanForward: String = "ANYONE"
)

data class EffectiveChatPrivacyRecord(
    val showReadReceipts: Boolean,
    val showDeliveryStatus: Boolean,
    val showTyping: Boolean,
    val canScreenshot: Boolean,
    val canShareChats: Boolean,
    val canSaveMedia: Boolean,
    val canCopyMessage: Boolean,
    val showOnline: Boolean,
    val showLastSeen: Boolean,
    val canForward: Boolean = true
)

object ChatPrivacyPolicyMath {
    private val BINARY_VALUES = setOf("ANYONE", "NO_ONE")
    private val MESSAGE_VALUES = setOf("ANYONE", "FRIENDS", "NOBODY")

    fun isValidBinary(raw: String): Boolean = raw.uppercase() in BINARY_VALUES
    fun isValidWhoCanMessage(raw: String): Boolean = raw.uppercase() in MESSAGE_VALUES

    fun normalizeBinary(raw: String?): String =
        raw?.uppercase()?.takeIf { it in BINARY_VALUES } ?: "ANYONE"

    fun normalizeWhoCanMessage(raw: String?): String =
        raw?.uppercase()?.takeIf { it in MESSAGE_VALUES } ?: "ANYONE"

    /**
     * Evaluates pairwise effective chat privacy between viewer and peer.
     * Reciprocal visibility rules hide read receipts, online indicators, last seen,
     * typing indicators, and delivery status symmetrically whenever either side turns them off.
     */
    fun computeEffective(
        viewer: ChatPrivacyRecord,
        peer: ChatPrivacyRecord,
        isBlocked: Boolean
    ): EffectiveChatPrivacyRecord {
        if (isBlocked) {
            return EffectiveChatPrivacyRecord(
                showReadReceipts = false,
                showDeliveryStatus = false,
                showTyping = false,
                canScreenshot = false,
                canShareChats = false,
                canSaveMedia = false,
                canCopyMessage = false,
                showOnline = false,
                showLastSeen = false,
                canForward = false
            )
        }
        return EffectiveChatPrivacyRecord(
            showReadReceipts = viewer.readReceipts == "ANYONE" && peer.readReceipts == "ANYONE",
            showDeliveryStatus = viewer.deliveryStatus == "ANYONE" && peer.deliveryStatus == "ANYONE",
            showTyping = viewer.typingIndicators == "ANYONE" && peer.typingIndicators == "ANYONE",
            canScreenshot = viewer.whoCanScreenshot == "ANYONE" && peer.whoCanScreenshot == "ANYONE",
            canShareChats = viewer.whoCanShareChats == "ANYONE" && peer.whoCanShareChats == "ANYONE",
            canSaveMedia = viewer.whoCanSaveMedia == "ANYONE" && peer.whoCanSaveMedia == "ANYONE",
            canCopyMessage = viewer.whoCanCopyMessage == "ANYONE" && peer.whoCanCopyMessage == "ANYONE",
            showOnline = viewer.onlineIndicators == "ANYONE" && peer.onlineIndicators == "ANYONE",
            showLastSeen = viewer.lastSeen == "ANYONE" && peer.lastSeen == "ANYONE",
            canForward = peer.whoCanForward == "ANYONE"
        )
    }

    fun evaluateNewConversationSend(
        recipientWhoCanMessage: String,
        isMutualFriend: Boolean
    ): String? = when {
        isMutualFriend -> "ACCEPTED"
        recipientWhoCanMessage == "NOBODY" -> null
        recipientWhoCanMessage == "FRIENDS" -> null
        else -> "PENDING"
    }
}

data class ChatConversationSummaryRecord(
    val conversationId: UUID,
    val peerUserId: UUID,
    val peerDisplayName: String,
    val peerUsername: String,
    val peerAvatarKey: String?,
    val peerNickname: String?,
    val peerLastActiveAtEpochMs: Long,
    val isBlockedByViewer: Boolean,
    val isBlockedByPeer: Boolean,
    val isMuted: Boolean,
    val disappearingTtlSec: Int,
    val unreadCount: Int,
    val lastMessageId: UUID?,
    val lastMessageAtEpochMs: Long?,
    val lastMessageContentKind: String?,
    val lastMessageIsViewOnce: Boolean,
    val lastMessageSenderId: UUID?,
    val requestStatus: String = "ACCEPTED",
    val requestedById: UUID? = null,
    val peerLastReadAtEpochMs: Long = 0L,
    val peerLastDeliveredAtEpochMs: Long = 0L,
    val effectivePrivacy: EffectiveChatPrivacyRecord = ChatPrivacyPolicyMath.computeEffective(
        ChatPrivacyRecord(), ChatPrivacyRecord(), false
    ),
    val pinnedMessages: List<PinnedMessageRecord> = emptyList()
)

data class ChatMessageEnvelopeRecord(
    val id: UUID,
    val conversationId: UUID,
    val clientMessageId: String,
    val senderId: UUID,
    val senderDeviceId: String,
    val recipientId: UUID,
    val recipientDeviceId: String,
    val messageType: Int,
    val contentKind: String,
    val ciphertextB64: String,
    val replyToId: String?,
    val isViewOnce: Boolean,
    val viewOnceConsumed: Boolean,
    val expiresAtEpochMs: Long?,
    val serverTsEpochMs: Long,
    val editedAtEpochMs: Long? = null,
    val unsentAtEpochMs: Long? = null,
    val forwardedFrom: ForwardedFromSummaryRecord? = null,
    val reactions: List<MessageReactionRecord> = emptyList()
)

data class PinBackupRecord(
    val saltB64: String,
    val iterations: Int,
    val nonceB64: String,
    val ciphertextB64: String,
    val version: Int,
    val updatedAtEpochMs: Long
)

data class DeviceLinkSessionRecord(
    val sessionToken: String,
    val ownerUserId: UUID,
    val newDeviceEphemeralPub: String,
    val encryptedTransferBlobB64: String?,
    val transferNonceB64: String?,
    val primaryEphemeralPub: String?,
    val status: String,
    val expiresAtEpochMs: Long
)

sealed interface SendMessageResult {
    data class Stored(
        val conversationId: UUID,
        val messages: List<ChatMessageEnvelopeRecord>,
        val requestStatus: String,
        val isPendingRequestForRecipient: Boolean
    ) : SendMessageResult
    data object Blocked : SendMessageResult
    data class MessagingRestricted(val reason: String) : SendMessageResult
    data object ForwardRestricted : SendMessageResult
    data object InvalidRecipient : SendMessageResult
}

data class RequestActionResult(
    val success: Boolean,
    val peerUserId: UUID? = null,
    val remainingPendingCount: Int = 0
)

data class ReadOrDeliveryUpdateResult(
    val peerUserId: UUID?,
    val allowedToNotifyPeer: Boolean
)

/**
 * Zero-knowledge PostgreSQL persistence layer for Telefam E2EE chats.
 * Server never receives plaintext message content, PINs, or private Signal keys.
 */
class ChatDatabase(private val authDb: AuthDatabase) {

    private fun <T> withUserRls(userId: UUID, block: (Connection) -> T): T =
        authDb.borrowConnection { conn ->
            conn.prepareStatement("SELECT set_config('app.auth_service', 'false', true)").use { it.execute() }
            conn.prepareStatement("SELECT set_config('app.current_user_id', ?, true)").use {
                it.setString(1, userId.toString())
                it.execute()
            }
            block(conn)
        }

    private fun <T> withServiceTx(block: (Connection) -> T): T =
        authDb.borrowConnection { conn ->
            conn.prepareStatement("SELECT set_config('app.auth_service', 'true', true)").use { it.execute() }
            block(conn)
        }

    fun registerDeviceKeys(
        userId: UUID,
        deviceId: String,
        deviceName: String,
        platform: String,
        registrationId: Int,
        identityKeyPub: String,
        signedPreKey: SignedPreKeyRecord,
        kyberPreKey: SignedPreKeyRecord?,
        oneTimePreKeys: List<OneTimePreKeyRecord>
    ): Int = withUserRls(userId) { conn ->
        conn.prepareStatement(
            """
            INSERT INTO user_devices (
                user_id, device_id, device_name, platform, registration_id,
                identity_key_pub, signed_prekey_id, signed_prekey_pub, signed_prekey_sig,
                kyber_prekey_id, kyber_prekey_pub, kyber_prekey_sig,
                is_active, last_seen_at
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, TRUE, NOW())
            ON CONFLICT (user_id, device_id) DO UPDATE SET
                device_name = EXCLUDED.device_name,
                platform = EXCLUDED.platform,
                registration_id = EXCLUDED.registration_id,
                identity_key_pub = EXCLUDED.identity_key_pub,
                signed_prekey_id = EXCLUDED.signed_prekey_id,
                signed_prekey_pub = EXCLUDED.signed_prekey_pub,
                signed_prekey_sig = EXCLUDED.signed_prekey_sig,
                kyber_prekey_id = COALESCE(EXCLUDED.kyber_prekey_id, user_devices.kyber_prekey_id),
                kyber_prekey_pub = COALESCE(EXCLUDED.kyber_prekey_pub, user_devices.kyber_prekey_pub),
                kyber_prekey_sig = COALESCE(EXCLUDED.kyber_prekey_sig, user_devices.kyber_prekey_sig),
                is_active = TRUE,
                last_seen_at = NOW()
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.setString(2, deviceId)
            stmt.setString(3, deviceName.take(80))
            stmt.setString(4, if (platform == "ios") "ios" else "android")
            stmt.setInt(5, registrationId)
            stmt.setString(6, identityKeyPub)
            stmt.setInt(7, signedPreKey.keyId)
            stmt.setString(8, signedPreKey.publicKey)
            stmt.setString(9, signedPreKey.signature)
            if (kyberPreKey != null) {
                stmt.setInt(10, kyberPreKey.keyId)
                stmt.setString(11, kyberPreKey.publicKey)
                stmt.setString(12, kyberPreKey.signature)
            } else {
                stmt.setNull(10, Types.INTEGER)
                stmt.setNull(11, Types.VARCHAR)
                stmt.setNull(12, Types.VARCHAR)
            }
            stmt.executeUpdate()
        }

        if (oneTimePreKeys.isNotEmpty()) {
            conn.prepareStatement(
                """
                INSERT INTO user_one_time_prekeys (user_id, device_id, key_id, public_key)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id, device_id, key_id) DO NOTHING
                """.trimIndent()
            ).use { stmt ->
                for (otpk in oneTimePreKeys.take(150)) {
                    stmt.setObject(1, userId)
                    stmt.setString(2, deviceId)
                    stmt.setInt(3, otpk.keyId)
                    stmt.setString(4, otpk.publicKey)
                    stmt.addBatch()
                }
                stmt.executeBatch()
            }
        }

        conn.prepareStatement(
            "SELECT COUNT(*) AS cnt FROM user_one_time_prekeys WHERE user_id = ? AND device_id = ? AND consumed_at IS NULL"
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.setString(2, deviceId)
            stmt.executeQuery().use { rs -> if (rs.next()) rs.getInt("cnt") else 0 }
        }
    }

    fun fetchPreKeyBundles(targetUserId: UUID): List<DevicePreKeyBundleRecord> = withServiceTx { conn ->
        val devices = mutableListOf<DevicePreKeyBundleRecord>()
        conn.prepareStatement(
            """
            SELECT device_id, registration_id, identity_key_pub,
                   signed_prekey_id, signed_prekey_pub, signed_prekey_sig,
                   kyber_prekey_id, kyber_prekey_pub, kyber_prekey_sig
            FROM user_devices
            WHERE user_id = ? AND is_active = TRUE
            ORDER BY last_seen_at DESC
            LIMIT 10
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, targetUserId)
            stmt.executeQuery().use { rs ->
                while (rs.next()) {
                    val kyberId = rs.getObject("kyber_prekey_id") as? Int
                    val kyberPub = rs.getString("kyber_prekey_pub")
                    val kyberSig = rs.getString("kyber_prekey_sig")
                    val kyber = if (kyberId != null && !kyberPub.isNullOrBlank() && !kyberSig.isNullOrBlank()) {
                        SignedPreKeyRecord(kyberId, kyberPub, kyberSig)
                    } else null
                    devices.add(
                        DevicePreKeyBundleRecord(
                            userId = targetUserId,
                            deviceId = rs.getString("device_id"),
                            registrationId = rs.getInt("registration_id"),
                            identityKeyPub = rs.getString("identity_key_pub"),
                            signedPreKey = SignedPreKeyRecord(
                                keyId = rs.getInt("signed_prekey_id"),
                                publicKey = rs.getString("signed_prekey_pub"),
                                signature = rs.getString("signed_prekey_sig")
                            ),
                            kyberPreKey = kyber
                        )
                    )
                }
            }
        }

        devices.map { dev ->
            val consumedOtpk = conn.prepareStatement(
                """
                WITH picked AS (
                    SELECT id FROM user_one_time_prekeys
                    WHERE user_id = ? AND device_id = ? AND consumed_at IS NULL
                    ORDER BY id ASC
                    FOR UPDATE SKIP LOCKED
                    LIMIT 1
                )
                UPDATE user_one_time_prekeys o
                SET consumed_at = NOW()
                FROM picked
                WHERE o.id = picked.id
                RETURNING o.key_id, o.public_key
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, targetUserId)
                stmt.setString(2, dev.deviceId)
                stmt.executeQuery().use { rs ->
                    if (rs.next()) {
                        OneTimePreKeyRecord(rs.getInt("key_id"), rs.getString("public_key"))
                    } else null
                }
            }
            dev.copy(oneTimePreKey = consumedOtpk)
        }
    }

    private fun readPrivacyTx(conn: Connection, userId: UUID): ChatPrivacyRecord =
        conn.prepareStatement(
            """
            SELECT read_receipts, delivery_status, typing_indicators,
                   who_can_screenshot, who_can_share_chats, who_can_save_media,
                   who_can_copy_message, online_indicators, last_seen, who_can_message,
                   who_can_forward
            FROM user_chat_privacy
            WHERE user_id = ?
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) ChatPrivacyRecord()
                else ChatPrivacyRecord(
                    readReceipts = rs.getString("read_receipts"),
                    deliveryStatus = rs.getString("delivery_status"),
                    typingIndicators = rs.getString("typing_indicators"),
                    whoCanScreenshot = rs.getString("who_can_screenshot"),
                    whoCanShareChats = rs.getString("who_can_share_chats"),
                    whoCanSaveMedia = rs.getString("who_can_save_media"),
                    whoCanCopyMessage = rs.getString("who_can_copy_message"),
                    onlineIndicators = rs.getString("online_indicators"),
                    lastSeen = rs.getString("last_seen"),
                    whoCanMessage = rs.getString("who_can_message"),
                    whoCanForward = rs.getString("who_can_forward") ?: "ANYONE"
                )
            }
        }

    fun getPrivacySettings(userId: UUID): ChatPrivacyRecord = withUserRls(userId) { conn ->
        readPrivacyTx(conn, userId)
    }

    fun upsertPrivacySettings(userId: UUID, value: ChatPrivacyRecord): ChatPrivacyRecord =
        withUserRls(userId) { conn ->
            val safe = ChatPrivacyRecord(
                readReceipts = ChatPrivacyPolicyMath.normalizeBinary(value.readReceipts),
                deliveryStatus = ChatPrivacyPolicyMath.normalizeBinary(value.deliveryStatus),
                typingIndicators = ChatPrivacyPolicyMath.normalizeBinary(value.typingIndicators),
                whoCanScreenshot = ChatPrivacyPolicyMath.normalizeBinary(value.whoCanScreenshot),
                whoCanShareChats = ChatPrivacyPolicyMath.normalizeBinary(value.whoCanShareChats),
                whoCanSaveMedia = ChatPrivacyPolicyMath.normalizeBinary(value.whoCanSaveMedia),
                whoCanCopyMessage = ChatPrivacyPolicyMath.normalizeBinary(value.whoCanCopyMessage),
                onlineIndicators = ChatPrivacyPolicyMath.normalizeBinary(value.onlineIndicators),
                lastSeen = ChatPrivacyPolicyMath.normalizeBinary(value.lastSeen),
                whoCanMessage = ChatPrivacyPolicyMath.normalizeWhoCanMessage(value.whoCanMessage),
                whoCanForward = ChatPrivacyPolicyMath.normalizeBinary(value.whoCanForward)
            )
            conn.prepareStatement(
                """
                INSERT INTO user_chat_privacy (
                    user_id, read_receipts, delivery_status, typing_indicators,
                    who_can_screenshot, who_can_share_chats, who_can_save_media,
                    who_can_copy_message, online_indicators, last_seen, who_can_message,
                    who_can_forward, updated_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW())
                ON CONFLICT (user_id) DO UPDATE SET
                    read_receipts = EXCLUDED.read_receipts,
                    delivery_status = EXCLUDED.delivery_status,
                    typing_indicators = EXCLUDED.typing_indicators,
                    who_can_screenshot = EXCLUDED.who_can_screenshot,
                    who_can_share_chats = EXCLUDED.who_can_share_chats,
                    who_can_save_media = EXCLUDED.who_can_save_media,
                    who_can_copy_message = EXCLUDED.who_can_copy_message,
                    online_indicators = EXCLUDED.online_indicators,
                    last_seen = EXCLUDED.last_seen,
                    who_can_message = EXCLUDED.who_can_message,
                    who_can_forward = EXCLUDED.who_can_forward,
                    updated_at = NOW()
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, userId)
                stmt.setString(2, safe.readReceipts)
                stmt.setString(3, safe.deliveryStatus)
                stmt.setString(4, safe.typingIndicators)
                stmt.setString(5, safe.whoCanScreenshot)
                stmt.setString(6, safe.whoCanShareChats)
                stmt.setString(7, safe.whoCanSaveMedia)
                stmt.setString(8, safe.whoCanCopyMessage)
                stmt.setString(9, safe.onlineIndicators)
                stmt.setString(10, safe.lastSeen)
                stmt.setString(11, safe.whoCanMessage)
                stmt.setString(12, safe.whoCanForward)
                stmt.executeUpdate()
            }
            safe
        }

    fun canForwardTyping(senderId: UUID, recipientId: UUID): Boolean = withServiceTx { conn ->
        val blocked = isBlockedEitherWayTx(conn, senderId, recipientId)
        if (blocked) return@withServiceTx false
        val senderPrivacy = readPrivacyTx(conn, senderId)
        val recipientPrivacy = readPrivacyTx(conn, recipientId)
        senderPrivacy.typingIndicators == "ANYONE" && recipientPrivacy.typingIndicators == "ANYONE"
    }

    private fun isBlockedEitherWayTx(conn: Connection, userA: UUID, userB: UUID): Boolean =
        conn.prepareStatement(
            """
            SELECT 1 FROM user_blocks
            WHERE (blocker_id = ? AND blocked_id = ?) OR (blocker_id = ? AND blocked_id = ?)
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userA)
            stmt.setObject(2, userB)
            stmt.setObject(3, userB)
            stmt.setObject(4, userA)
            stmt.executeQuery().use { it.next() }
        }

    private fun areMutualFriendsTx(conn: Connection, userA: UUID, userB: UUID): Boolean =
        conn.prepareStatement(
            """
            SELECT (
                EXISTS (SELECT 1 FROM user_follows WHERE follower_id = ? AND followee_id = ?)
                AND EXISTS (SELECT 1 FROM user_follows WHERE follower_id = ? AND followee_id = ?)
            ) AS is_mutual
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userA)
            stmt.setObject(2, userB)
            stmt.setObject(3, userB)
            stmt.setObject(4, userA)
            stmt.executeQuery().use { rs -> rs.next() && rs.getBoolean("is_mutual") }
        }

    private fun countPendingRequestsTx(conn: Connection, viewerId: UUID): Int =
        conn.prepareStatement(
            """
            SELECT COUNT(*) AS cnt
            FROM chat_conversations c
            WHERE (c.user_a_id = ? OR c.user_b_id = ?)
              AND c.request_status = 'PENDING'
              AND c.requested_by_id IS NOT NULL
              AND c.requested_by_id <> ?
              AND NOT EXISTS (
                  SELECT 1 FROM user_blocks b
                  WHERE (b.blocker_id = ? AND b.blocked_id = c.requested_by_id)
                     OR (b.blocker_id = c.requested_by_id AND b.blocked_id = ?)
              )
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, viewerId)
            stmt.setObject(2, viewerId)
            stmt.setObject(3, viewerId)
            stmt.setObject(4, viewerId)
            stmt.setObject(5, viewerId)
            stmt.executeQuery().use { rs -> if (rs.next()) rs.getInt("cnt") else 0 }
        }

    fun getPendingRequestCount(viewerId: UUID): Int = withServiceTx { conn ->
        countPendingRequestsTx(conn, viewerId)
    }

    private fun queryConversationsTx(
        conn: Connection,
        viewerId: UUID,
        deviceId: String,
        requestsOnly: Boolean
    ): List<ChatConversationSummaryRecord> {
        val viewerPrivacy = readPrivacyTx(conn, viewerId)
        val filterClause = if (requestsOnly) {
            """
            AND c.request_status = 'PENDING'
            AND c.requested_by_id IS NOT NULL
            AND c.requested_by_id <> ?
            AND NOT EXISTS (
                SELECT 1 FROM user_blocks b
                WHERE (b.blocker_id = ? AND b.blocked_id = c.requested_by_id)
                   OR (b.blocker_id = c.requested_by_id AND b.blocked_id = ?)
            )
            """.trimIndent()
        } else {
            """
            AND (
                c.request_status = 'ACCEPTED'
                OR (c.request_status = 'PENDING' AND (c.requested_by_id = ? OR c.requested_by_id IS NULL))
            )
            """.trimIndent()
        }

        val items = mutableListOf<ChatConversationSummaryRecord>()
        conn.prepareStatement(
            """
            SELECT c.id AS conv_id,
                   CASE WHEN c.user_a_id = ? THEN c.user_b_id ELSE c.user_a_id END AS peer_id,
                   c.disappearing_ttl_sec,
                   c.last_message_at,
                   c.request_status,
                   c.requested_by_id,
                   u.display_name,
                   u.username,
                   u.avatar_key,
                   u.last_active_at,
                   un.nickname,
                   COALESCE(s.is_muted, FALSE) AS is_muted,
                   COALESCE(s.last_read_ts, to_timestamp(0)) AS last_read_ts,
                   COALESCE(ps.last_read_ts, to_timestamp(0)) AS peer_last_read_ts,
                   COALESCE(ps.last_delivered_ts, to_timestamp(0)) AS peer_last_delivered_ts,
                   COALESCE(pp.read_receipts, 'ANYONE') AS p_read_receipts,
                   COALESCE(pp.delivery_status, 'ANYONE') AS p_delivery_status,
                   COALESCE(pp.typing_indicators, 'ANYONE') AS p_typing_indicators,
                   COALESCE(pp.who_can_screenshot, 'ANYONE') AS p_screenshot,
                   COALESCE(pp.who_can_share_chats, 'ANYONE') AS p_share,
                   COALESCE(pp.who_can_save_media, 'ANYONE') AS p_save_media,
                   COALESCE(pp.who_can_copy_message, 'ANYONE') AS p_copy_msg,
                   COALESCE(pp.online_indicators, 'ANYONE') AS p_online,
                   COALESCE(pp.last_seen, 'ANYONE') AS p_last_seen,
                   COALESCE(pp.who_can_message, 'ANYONE') AS p_who_can_msg,
                   COALESCE(pp.who_can_forward, 'ANYONE') AS p_who_can_forward,
                   EXISTS (SELECT 1 FROM user_blocks b WHERE b.blocker_id = ? AND b.blocked_id = u.id) AS blocked_by_viewer,
                   EXISTS (SELECT 1 FROM user_blocks b WHERE b.blocker_id = u.id AND b.blocked_id = ?) AS blocked_by_peer,
                   (
                       SELECT COUNT(*) FROM chat_messages m
                       WHERE m.conversation_id = c.id
                         AND m.recipient_id = ?
                         AND m.recipient_device_id = ?
                         AND m.unsent_at IS NULL
                         AND m.server_ts > COALESCE(s.last_read_ts, to_timestamp(0))
                         AND (m.expires_at IS NULL OR m.expires_at > NOW())
                         AND NOT EXISTS (
                             SELECT 1 FROM chat_message_deletions d
                             WHERE d.conversation_id = m.conversation_id
                               AND d.client_message_id = m.client_message_id
                               AND d.user_id = ?
                         )
                   ) AS unread_cnt,
                   lm.id AS last_msg_id,
                   lm.server_ts AS last_msg_ts,
                   lm.content_kind AS last_msg_kind,
                   COALESCE(lm.is_view_once, FALSE) AS last_msg_view_once,
                   lm.sender_id AS last_msg_sender_id
            FROM chat_conversations c
            JOIN users u ON u.id = CASE WHEN c.user_a_id = ? THEN c.user_b_id ELSE c.user_a_id END
            LEFT JOIN user_nicknames un ON un.viewer_id = ? AND un.target_id = u.id
            LEFT JOIN chat_user_settings s ON s.user_id = ? AND s.conversation_id = c.id
            LEFT JOIN chat_user_settings ps ON ps.user_id = u.id AND ps.conversation_id = c.id
            LEFT JOIN user_chat_privacy pp ON pp.user_id = u.id
            LEFT JOIN LATERAL (
                SELECT id, server_ts, content_kind, is_view_once, sender_id
                FROM chat_messages
                WHERE conversation_id = c.id
                  AND unsent_at IS NULL
                  AND (
                      (recipient_id = ? AND recipient_device_id = ?)
                      OR (sender_id = ? AND sender_device_id = ?)
                  )
                  AND (expires_at IS NULL OR expires_at > NOW())
                  AND NOT EXISTS (
                      SELECT 1 FROM chat_message_deletions d
                      WHERE d.conversation_id = chat_messages.conversation_id
                        AND d.client_message_id = chat_messages.client_message_id
                        AND d.user_id = ?
                  )
                ORDER BY server_ts DESC
                LIMIT 1
            ) lm ON TRUE
            WHERE (c.user_a_id = ? OR c.user_b_id = ?)
            $filterClause
            ORDER BY COALESCE(lm.server_ts, c.last_message_at, c.created_at) DESC
            LIMIT 100
            """.trimIndent()
        ).use { stmt ->
            var i = 1
            stmt.setObject(i++, viewerId)
            stmt.setObject(i++, viewerId)
            stmt.setObject(i++, viewerId)
            stmt.setObject(i++, viewerId)
            stmt.setString(i++, deviceId)
            stmt.setObject(i++, viewerId)
            stmt.setObject(i++, viewerId)
            stmt.setObject(i++, viewerId)
            stmt.setObject(i++, viewerId)
            stmt.setObject(i++, viewerId)
            stmt.setString(i++, deviceId)
            stmt.setObject(i++, viewerId)
            stmt.setString(i++, deviceId)
            stmt.setObject(i++, viewerId)
            stmt.setObject(i++, viewerId)
            stmt.setObject(i++, viewerId)
            if (requestsOnly) {
                stmt.setObject(i++, viewerId)
                stmt.setObject(i++, viewerId)
                stmt.setObject(i, viewerId)
            } else {
                stmt.setObject(i, viewerId)
            }
            stmt.executeQuery().use { rs ->
                while (rs.next()) {
                    val blockedViewer = rs.getBoolean("blocked_by_viewer")
                    val blockedPeer = rs.getBoolean("blocked_by_peer")
                    val peerPrivacy = ChatPrivacyRecord(
                        readReceipts = rs.getString("p_read_receipts"),
                        deliveryStatus = rs.getString("p_delivery_status"),
                        typingIndicators = rs.getString("p_typing_indicators"),
                        whoCanScreenshot = rs.getString("p_screenshot"),
                        whoCanShareChats = rs.getString("p_share"),
                        whoCanSaveMedia = rs.getString("p_save_media"),
                        whoCanCopyMessage = rs.getString("p_copy_msg"),
                        onlineIndicators = rs.getString("p_online"),
                        lastSeen = rs.getString("p_last_seen"),
                        whoCanMessage = rs.getString("p_who_can_msg"),
                        whoCanForward = rs.getString("p_who_can_forward") ?: "ANYONE"
                    )
                    val effective = ChatPrivacyPolicyMath.computeEffective(
                        viewer = viewerPrivacy,
                        peer = peerPrivacy,
                        isBlocked = blockedViewer || blockedPeer
                    )
                    val convUuid = rs.getObject("conv_id", UUID::class.java)
                    items.add(
                        ChatConversationSummaryRecord(
                            conversationId = convUuid,
                            peerUserId = rs.getObject("peer_id", UUID::class.java),
                            peerDisplayName = rs.getString("display_name").orEmpty(),
                            peerUsername = rs.getString("username").orEmpty(),
                            peerAvatarKey = if (blockedViewer || blockedPeer) null else rs.getString("avatar_key"),
                            peerNickname = rs.getString("nickname"),
                            peerLastActiveAtEpochMs = if (effective.showLastSeen) {
                                rs.getTimestamp("last_active_at")?.toInstant()?.toEpochMilli() ?: 0L
                            } else 0L,
                            isBlockedByViewer = blockedViewer,
                            isBlockedByPeer = blockedPeer,
                            isMuted = rs.getBoolean("is_muted"),
                            disappearingTtlSec = rs.getInt("disappearing_ttl_sec"),
                            unreadCount = rs.getInt("unread_cnt"),
                            lastMessageId = rs.getObject("last_msg_id") as? UUID,
                            lastMessageAtEpochMs = rs.getTimestamp("last_msg_ts")?.toInstant()?.toEpochMilli(),
                            lastMessageContentKind = rs.getString("last_msg_kind"),
                            lastMessageIsViewOnce = rs.getBoolean("last_msg_view_once"),
                            lastMessageSenderId = rs.getObject("last_msg_sender_id") as? UUID,
                            requestStatus = rs.getString("request_status") ?: "ACCEPTED",
                            requestedById = rs.getObject("requested_by_id") as? UUID,
                            peerLastReadAtEpochMs = if (effective.showReadReceipts) {
                                rs.getTimestamp("peer_last_read_ts")?.toInstant()?.toEpochMilli() ?: 0L
                            } else 0L,
                            peerLastDeliveredAtEpochMs = if (effective.showDeliveryStatus) {
                                rs.getTimestamp("peer_last_delivered_ts")?.toInstant()?.toEpochMilli() ?: 0L
                            } else 0L,
                            effectivePrivacy = effective,
                            pinnedMessages = listPinnedMessagesTx(conn, convUuid)
                        )
                    )
                }
            }
        }
        return items
    }

    fun listConversations(viewerId: UUID, deviceId: String): Pair<List<ChatConversationSummaryRecord>, Int> =
        withServiceTx { conn ->
            queryConversationsTx(conn, viewerId, deviceId, requestsOnly = false) to countPendingRequestsTx(conn, viewerId)
        }

    fun listMessageRequests(viewerId: UUID, deviceId: String): Pair<List<ChatConversationSummaryRecord>, Int> =
        withServiceTx { conn ->
            val items = queryConversationsTx(conn, viewerId, deviceId, requestsOnly = true)
            items to items.size
        }

    fun acceptMessageRequest(viewerId: UUID, conversationId: UUID): RequestActionResult =
        withServiceTx { conn ->
            val peerId = conn.prepareStatement(
                """
                UPDATE chat_conversations
                SET request_status = 'ACCEPTED',
                    accepted_at = NOW()
                WHERE id = ?
                  AND (user_a_id = ? OR user_b_id = ?)
                  AND request_status = 'PENDING'
                  AND requested_by_id IS NOT NULL
                  AND requested_by_id <> ?
                RETURNING CASE WHEN user_a_id = ? THEN user_b_id ELSE user_a_id END AS peer_id
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, conversationId)
                stmt.setObject(2, viewerId)
                stmt.setObject(3, viewerId)
                stmt.setObject(4, viewerId)
                stmt.setObject(5, viewerId)
                stmt.executeQuery().use { rs ->
                    if (rs.next()) rs.getObject("peer_id", UUID::class.java) else null
                }
            } ?: return@withServiceTx RequestActionResult(success = false, remainingPendingCount = countPendingRequestsTx(conn, viewerId))
            RequestActionResult(success = true, peerUserId = peerId, remainingPendingCount = countPendingRequestsTx(conn, viewerId))
        }

    fun deleteMessageRequest(viewerId: UUID, conversationId: UUID): RequestActionResult =
        withServiceTx { conn ->
            val peerId = conn.prepareStatement(
                """
                UPDATE chat_conversations
                SET request_status = 'DECLINED'
                WHERE id = ?
                  AND (user_a_id = ? OR user_b_id = ?)
                  AND request_status = 'PENDING'
                  AND requested_by_id IS NOT NULL
                  AND requested_by_id <> ?
                RETURNING CASE WHEN user_a_id = ? THEN user_b_id ELSE user_a_id END AS peer_id
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, conversationId)
                stmt.setObject(2, viewerId)
                stmt.setObject(3, viewerId)
                stmt.setObject(4, viewerId)
                stmt.setObject(5, viewerId)
                stmt.executeQuery().use { rs ->
                    if (rs.next()) rs.getObject("peer_id", UUID::class.java) else null
                }
            } ?: return@withServiceTx RequestActionResult(success = false, remainingPendingCount = countPendingRequestsTx(conn, viewerId))
            RequestActionResult(success = true, peerUserId = peerId, remainingPendingCount = countPendingRequestsTx(conn, viewerId))
        }

    fun blockMessageRequest(viewerId: UUID, conversationId: UUID): RequestActionResult =
        withServiceTx { conn ->
            val peerId = conn.prepareStatement(
                """
                SELECT CASE WHEN user_a_id = ? THEN user_b_id ELSE user_a_id END AS peer_id
                FROM chat_conversations
                WHERE id = ? AND (user_a_id = ? OR user_b_id = ?)
                LIMIT 1
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, viewerId)
                stmt.setObject(2, conversationId)
                stmt.setObject(3, viewerId)
                stmt.setObject(4, viewerId)
                stmt.executeQuery().use { rs ->
                    if (rs.next()) rs.getObject("peer_id", UUID::class.java) else null
                }
            } ?: return@withServiceTx RequestActionResult(success = false, remainingPendingCount = countPendingRequestsTx(conn, viewerId))

            conn.prepareStatement(
                """
                INSERT INTO user_blocks (blocker_id, blocked_id)
                VALUES (?, ?)
                ON CONFLICT (blocker_id, blocked_id) DO NOTHING
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, viewerId)
                stmt.setObject(2, peerId)
                stmt.executeUpdate()
            }

            conn.prepareStatement(
                """
                DELETE FROM user_follows
                WHERE (follower_id = ? AND followee_id = ?)
                   OR (follower_id = ? AND followee_id = ?)
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, viewerId)
                stmt.setObject(2, peerId)
                stmt.setObject(3, peerId)
                stmt.setObject(4, viewerId)
                stmt.executeUpdate()
            }

            conn.prepareStatement(
                "UPDATE chat_conversations SET request_status = 'DECLINED' WHERE id = ? AND request_status = 'PENDING'"
            ).use { stmt ->
                stmt.setObject(1, conversationId)
                stmt.executeUpdate()
            }

            RequestActionResult(success = true, peerUserId = peerId, remainingPendingCount = countPendingRequestsTx(conn, viewerId))
        }

    fun getOrCreateConversation(userId: UUID, peerUserId: UUID): UUID = withServiceTx { conn ->
        ensureConversationTx(conn, userId, peerUserId)
    }

    private fun ensureConversationTx(
        conn: Connection,
        userId: UUID,
        peerUserId: UUID,
        initialRequestStatus: String? = null,
        initialRequestedBy: UUID? = null
    ): UUID {
        val (a, b) = if (userId.toString() < peerUserId.toString()) userId to peerUserId else peerUserId to userId
        val status = initialRequestStatus ?: if (areMutualFriendsTx(conn, userId, peerUserId)) "ACCEPTED" else "PENDING"
        conn.prepareStatement(
            """
            INSERT INTO chat_conversations (user_a_id, user_b_id, request_status, requested_by_id, accepted_at)
            VALUES (?, ?, ?, ?, CASE WHEN ? = 'ACCEPTED' THEN NOW() ELSE NULL END)
            ON CONFLICT (user_a_id, user_b_id) DO NOTHING
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, a)
            stmt.setObject(2, b)
            stmt.setString(3, status)
            if (initialRequestedBy != null && status == "PENDING") stmt.setObject(4, initialRequestedBy) else stmt.setNull(4, Types.OTHER)
            stmt.setString(5, status)
            stmt.executeUpdate()
        }
        return conn.prepareStatement(
            "SELECT id FROM chat_conversations WHERE user_a_id = ? AND user_b_id = ? LIMIT 1"
        ).use { stmt ->
            stmt.setObject(1, a)
            stmt.setObject(2, b)
            stmt.executeQuery().use { rs ->
                rs.next()
                rs.getObject("id", UUID::class.java)
            }
        }
    }

    data class OutgoingEnvelopeInput(
        val clientMessageId: String,
        val recipientDeviceId: String,
        val messageType: Int,
        val contentKind: String,
        val ciphertextB64: String,
        val replyToId: String?,
        val isViewOnce: Boolean,
        val forwardedFromUserId: UUID? = null,
        val forwardChainOriginUserId: UUID? = null
    )

    fun storeEnvelopes(
        senderId: UUID,
        senderDeviceId: String,
        recipientId: UUID,
        envelopes: List<OutgoingEnvelopeInput>
    ): SendMessageResult = withServiceTx { conn ->
        if (senderId == recipientId) return@withServiceTx SendMessageResult.InvalidRecipient

        val recipientExists = conn.prepareStatement(
            "SELECT 1 FROM users WHERE id = ? AND is_active = TRUE LIMIT 1"
        ).use { stmt ->
            stmt.setObject(1, recipientId)
            stmt.executeQuery().use { it.next() }
        }
        if (!recipientExists) return@withServiceTx SendMessageResult.InvalidRecipient

        if (isBlockedEitherWayTx(conn, senderId, recipientId)) return@withServiceTx SendMessageResult.Blocked

        val isMutualFriend = areMutualFriendsTx(conn, senderId, recipientId)
        val recipientPrivacy = readPrivacyTx(conn, recipientId)
        val (a, b) = if (senderId.toString() < recipientId.toString()) senderId to recipientId else recipientId to senderId

        val existingConv = conn.prepareStatement(
            """
            SELECT id, request_status, requested_by_id, disappearing_ttl_sec
            FROM chat_conversations
            WHERE user_a_id = ? AND user_b_id = ?
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, a)
            stmt.setObject(2, b)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) null
                else Triple(
                    rs.getObject("id", UUID::class.java),
                    rs.getString("request_status") ?: "ACCEPTED",
                    (rs.getObject("requested_by_id") as? UUID) to rs.getInt("disappearing_ttl_sec")
                )
            }
        }

        val convId: UUID
        var ttlSec = 0
        var finalRequestStatus: String
        var notifyRecipientPending = false

        if (existingConv == null) {
            val evaluated = ChatPrivacyPolicyMath.evaluateNewConversationSend(
                recipientWhoCanMessage = recipientPrivacy.whoCanMessage,
                isMutualFriend = isMutualFriend
            ) ?: return@withServiceTx SendMessageResult.MessagingRestricted(recipientPrivacy.whoCanMessage)
            finalRequestStatus = evaluated
            notifyRecipientPending = evaluated == "PENDING"
            convId = ensureConversationTx(
                conn = conn,
                userId = senderId,
                peerUserId = recipientId,
                initialRequestStatus = evaluated,
                initialRequestedBy = if (evaluated == "PENDING") senderId else null
            )
        } else {
            convId = existingConv.first
            val prevStatus = existingConv.second
            val prevRequester = existingConv.third.first
            ttlSec = existingConv.third.second

            when {
                prevStatus == "ACCEPTED" -> {
                    finalRequestStatus = "ACCEPTED"
                }
                prevStatus == "PENDING" && prevRequester == recipientId -> {
                    // Recipient replied to sender's pending request -> auto-accept!
                    finalRequestStatus = "ACCEPTED"
                    conn.prepareStatement(
                        "UPDATE chat_conversations SET request_status = 'ACCEPTED', accepted_at = NOW() WHERE id = ?"
                    ).use { stmt ->
                        stmt.setObject(1, convId)
                        stmt.executeUpdate()
                    }
                }
                isMutualFriend -> {
                    finalRequestStatus = "ACCEPTED"
                    conn.prepareStatement(
                        "UPDATE chat_conversations SET request_status = 'ACCEPTED', accepted_at = NOW() WHERE id = ?"
                    ).use { stmt ->
                        stmt.setObject(1, convId)
                        stmt.executeUpdate()
                    }
                }
                recipientPrivacy.whoCanMessage == "NOBODY" -> {
                    return@withServiceTx SendMessageResult.MessagingRestricted("NOBODY")
                }
                recipientPrivacy.whoCanMessage == "FRIENDS" -> {
                    return@withServiceTx SendMessageResult.MessagingRestricted("FRIENDS")
                }
                prevStatus == "DECLINED" && prevRequester == senderId -> {
                    return@withServiceTx SendMessageResult.MessagingRestricted("DECLINED")
                }
                else -> {
                    finalRequestStatus = "PENDING"
                    notifyRecipientPending = true
                    conn.prepareStatement(
                        "UPDATE chat_conversations SET request_status = 'PENDING', requested_by_id = ? WHERE id = ?"
                    ).use { stmt ->
                        stmt.setObject(1, senderId)
                        stmt.setObject(2, convId)
                        stmt.executeUpdate()
                    }
                }
            }
        }

        val expiresAt = if (ttlSec > 0) Timestamp.from(Instant.now().plusSeconds(ttlSec.toLong())) else null
        val stored = mutableListOf<ChatMessageEnvelopeRecord>()

        val forwardSummaryCache = mutableMapOf<UUID, ForwardedFromSummaryRecord?>()
        for (env in envelopes.take(16)) {
            val row = conn.prepareStatement(
                """
                INSERT INTO chat_messages (
                    conversation_id, client_message_id, sender_id, sender_device_id,
                    recipient_id, recipient_device_id, message_type, content_kind,
                    ciphertext_b64, reply_to_id, is_view_once, expires_at,
                    forwarded_from_user_id, forward_chain_origin_user_id
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (sender_id, recipient_device_id, client_message_id)
                DO UPDATE SET client_message_id = EXCLUDED.client_message_id
                RETURNING id, server_ts, expires_at, view_once_consumed_at, edited_at, unsent_at
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, convId)
                stmt.setString(2, env.clientMessageId)
                stmt.setObject(3, senderId)
                stmt.setString(4, senderDeviceId)
                stmt.setObject(5, recipientId)
                stmt.setString(6, env.recipientDeviceId)
                stmt.setInt(7, env.messageType)
                stmt.setString(8, env.contentKind)
                stmt.setString(9, env.ciphertextB64)
                if (env.replyToId != null) stmt.setString(10, env.replyToId) else stmt.setNull(10, Types.VARCHAR)
                stmt.setBoolean(11, env.isViewOnce)
                if (expiresAt != null) stmt.setTimestamp(12, expiresAt) else stmt.setNull(12, Types.TIMESTAMP_WITH_TIMEZONE)
                if (env.forwardedFromUserId != null) stmt.setObject(13, env.forwardedFromUserId) else stmt.setNull(13, Types.OTHER)
                if (env.forwardChainOriginUserId != null) stmt.setObject(14, env.forwardChainOriginUserId) else stmt.setNull(14, Types.OTHER)
                stmt.executeQuery().use { rs ->
                    rs.next()
                    val fwdSummary = env.forwardedFromUserId?.let { fUid ->
                        forwardSummaryCache.getOrPut(fUid) { getForwardedFromSummaryTx(conn, fUid) }
                    }
                    ChatMessageEnvelopeRecord(
                        id = rs.getObject("id", UUID::class.java),
                        conversationId = convId,
                        clientMessageId = env.clientMessageId,
                        senderId = senderId,
                        senderDeviceId = senderDeviceId,
                        recipientId = recipientId,
                        recipientDeviceId = env.recipientDeviceId,
                        messageType = env.messageType,
                        contentKind = env.contentKind,
                        ciphertextB64 = env.ciphertextB64,
                        replyToId = env.replyToId,
                        isViewOnce = env.isViewOnce,
                        viewOnceConsumed = rs.getTimestamp("view_once_consumed_at") != null,
                        expiresAtEpochMs = rs.getTimestamp("expires_at")?.toInstant()?.toEpochMilli(),
                        serverTsEpochMs = rs.getTimestamp("server_ts").toInstant().toEpochMilli(),
                        editedAtEpochMs = rs.getTimestamp("edited_at")?.toInstant()?.toEpochMilli(),
                        unsentAtEpochMs = rs.getTimestamp("unsent_at")?.toInstant()?.toEpochMilli(),
                        forwardedFrom = fwdSummary
                    )
                }
            }
            stored.add(row)
        }

        conn.prepareStatement(
            "UPDATE chat_conversations SET last_message_at = NOW() WHERE id = ?"
        ).use { stmt ->
            stmt.setObject(1, convId)
            stmt.executeUpdate()
        }

        SendMessageResult.Stored(
            conversationId = convId,
            messages = stored,
            requestStatus = finalRequestStatus,
            isPendingRequestForRecipient = notifyRecipientPending
        )
    }

    fun listMessages(
        userId: UUID,
        deviceId: String,
        conversationId: UUID,
        beforeEpochMs: Long?,
        limit: Int
    ): List<ChatMessageEnvelopeRecord> = withUserRls(userId) { conn ->
        val safeLimit = limit.coerceIn(1, 100)
        val beforeTs = if (beforeEpochMs != null && beforeEpochMs > 0) {
            Timestamp.from(Instant.ofEpochMilli(beforeEpochMs))
        } else null

        val sql = if (beforeTs != null) {
            """
            SELECT m.id, m.conversation_id, m.client_message_id, m.sender_id, m.sender_device_id,
                   m.recipient_id, m.recipient_device_id, m.message_type, m.content_kind,
                   m.ciphertext_b64, m.reply_to_id, m.is_view_once, m.view_once_consumed_at,
                   m.expires_at, m.server_ts, m.edited_at, m.unsent_at, m.forwarded_from_user_id,
                   fu.display_name AS fwd_display_name, fu.username AS fwd_username, fu.avatar_key AS fwd_avatar_key
            FROM chat_messages m
            LEFT JOIN users fu ON fu.id = m.forwarded_from_user_id
            WHERE m.conversation_id = ?
              AND m.recipient_id = ? AND m.recipient_device_id = ?
              AND m.server_ts < ?
              AND m.unsent_at IS NULL
              AND (m.expires_at IS NULL OR m.expires_at > NOW())
              AND NOT EXISTS (
                  SELECT 1 FROM chat_message_deletions d
                  WHERE d.conversation_id = m.conversation_id
                    AND d.client_message_id = m.client_message_id
                    AND d.user_id = ?
              )
            ORDER BY m.server_ts DESC
            LIMIT ?
            """.trimIndent()
        } else {
            """
            SELECT m.id, m.conversation_id, m.client_message_id, m.sender_id, m.sender_device_id,
                   m.recipient_id, m.recipient_device_id, m.message_type, m.content_kind,
                   m.ciphertext_b64, m.reply_to_id, m.is_view_once, m.view_once_consumed_at,
                   m.expires_at, m.server_ts, m.edited_at, m.unsent_at, m.forwarded_from_user_id,
                   fu.display_name AS fwd_display_name, fu.username AS fwd_username, fu.avatar_key AS fwd_avatar_key
            FROM chat_messages m
            LEFT JOIN users fu ON fu.id = m.forwarded_from_user_id
            WHERE m.conversation_id = ?
              AND m.recipient_id = ? AND m.recipient_device_id = ?
              AND m.unsent_at IS NULL
              AND (m.expires_at IS NULL OR m.expires_at > NOW())
              AND NOT EXISTS (
                  SELECT 1 FROM chat_message_deletions d
                  WHERE d.conversation_id = m.conversation_id
                    AND d.client_message_id = m.client_message_id
                    AND d.user_id = ?
              )
            ORDER BY m.server_ts DESC
            LIMIT ?
            """.trimIndent()
        }

        val items = mutableListOf<ChatMessageEnvelopeRecord>()
        conn.prepareStatement(sql).use { stmt ->
            var idx = 1
            stmt.setObject(idx++, conversationId)
            stmt.setObject(idx++, userId)
            stmt.setString(idx++, deviceId)
            if (beforeTs != null) stmt.setTimestamp(idx++, beforeTs)
            stmt.setObject(idx++, userId)
            stmt.setInt(idx, safeLimit)
            stmt.executeQuery().use { rs ->
                while (rs.next()) {
                    val consumed = rs.getTimestamp("view_once_consumed_at") != null
                    val unsentTs = rs.getTimestamp("unsent_at")?.toInstant()?.toEpochMilli()
                    val fwdId = rs.getObject("forwarded_from_user_id") as? UUID
                    val fwd = if (fwdId != null) {
                        ForwardedFromSummaryRecord(
                            userId = fwdId,
                            displayName = rs.getString("fwd_display_name").orEmpty(),
                            username = rs.getString("fwd_username").orEmpty(),
                            avatarKey = rs.getString("fwd_avatar_key")
                        )
                    } else null
                    items.add(
                        ChatMessageEnvelopeRecord(
                            id = rs.getObject("id", UUID::class.java),
                            conversationId = rs.getObject("conversation_id", UUID::class.java),
                            clientMessageId = rs.getString("client_message_id"),
                            senderId = rs.getObject("sender_id", UUID::class.java),
                            senderDeviceId = rs.getString("sender_device_id"),
                            recipientId = rs.getObject("recipient_id", UUID::class.java),
                            recipientDeviceId = rs.getString("recipient_device_id"),
                            messageType = rs.getInt("message_type"),
                            contentKind = rs.getString("content_kind"),
                            ciphertextB64 = if (consumed || unsentTs != null) "" else rs.getString("ciphertext_b64"),
                            replyToId = rs.getString("reply_to_id"),
                            isViewOnce = rs.getBoolean("is_view_once"),
                            viewOnceConsumed = consumed,
                            expiresAtEpochMs = rs.getTimestamp("expires_at")?.toInstant()?.toEpochMilli(),
                            serverTsEpochMs = rs.getTimestamp("server_ts").toInstant().toEpochMilli(),
                            editedAtEpochMs = rs.getTimestamp("edited_at")?.toInstant()?.toEpochMilli(),
                            unsentAtEpochMs = unsentTs,
                            forwardedFrom = fwd
                        )
                    )
                }
            }
        }
        if (items.isEmpty()) return@withUserRls items
        val reactionsByMsg = loadReactionsMapTx(conn, conversationId, items.map { it.clientMessageId }.distinct())
        items.map { it.copy(reactions = reactionsByMsg[it.clientMessageId].orEmpty()) }
    }

    fun getMessageEnvelope(
        userId: UUID,
        deviceId: String,
        messageId: UUID
    ): ChatMessageEnvelopeRecord? = withUserRls(userId) { conn ->
        conn.prepareStatement(
            """
            SELECT id, conversation_id, client_message_id, sender_id, sender_device_id,
                   recipient_id, recipient_device_id, message_type, content_kind,
                   ciphertext_b64, reply_to_id, is_view_once, view_once_consumed_at,
                   expires_at, server_ts
            FROM chat_messages
            WHERE id = ?
              AND recipient_id = ?
              AND recipient_device_id = ?
              AND (expires_at IS NULL OR expires_at > NOW())
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, messageId)
            stmt.setObject(2, userId)
            stmt.setString(3, deviceId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) null
                else {
                    val consumed = rs.getTimestamp("view_once_consumed_at") != null
                    ChatMessageEnvelopeRecord(
                        id = rs.getObject("id", UUID::class.java),
                        conversationId = rs.getObject("conversation_id", UUID::class.java),
                        clientMessageId = rs.getString("client_message_id"),
                        senderId = rs.getObject("sender_id", UUID::class.java),
                        senderDeviceId = rs.getString("sender_device_id"),
                        recipientId = rs.getObject("recipient_id", UUID::class.java),
                        recipientDeviceId = rs.getString("recipient_device_id"),
                        messageType = rs.getInt("message_type"),
                        contentKind = rs.getString("content_kind"),
                        ciphertextB64 = if (consumed) "" else rs.getString("ciphertext_b64"),
                        replyToId = rs.getString("reply_to_id"),
                        isViewOnce = rs.getBoolean("is_view_once"),
                        viewOnceConsumed = consumed,
                        expiresAtEpochMs = rs.getTimestamp("expires_at")?.toInstant()?.toEpochMilli(),
                        serverTsEpochMs = rs.getTimestamp("server_ts").toInstant().toEpochMilli()
                    )
                }
            }
        }
    }

    fun markConversationRead(userId: UUID, conversationId: UUID, readUpToEpochMs: Long): ReadOrDeliveryUpdateResult =
        withServiceTx { conn ->
            val peerId = conn.prepareStatement(
                """
                SELECT CASE WHEN user_a_id = ? THEN user_b_id ELSE user_a_id END AS peer_id
                FROM chat_conversations
                WHERE id = ? AND (user_a_id = ? OR user_b_id = ?)
                LIMIT 1
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, userId)
                stmt.setObject(2, conversationId)
                stmt.setObject(3, userId)
                stmt.setObject(4, userId)
                stmt.executeQuery().use { rs -> if (rs.next()) rs.getObject("peer_id", UUID::class.java) else null }
            } ?: return@withServiceTx ReadOrDeliveryUpdateResult(null, false)

            val ts = Timestamp.from(Instant.ofEpochMilli(readUpToEpochMs.coerceAtLeast(1L)))
            conn.prepareStatement(
                """
                INSERT INTO chat_user_settings (user_id, conversation_id, last_read_ts, last_delivered_ts)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id, conversation_id)
                DO UPDATE SET
                    last_read_ts = GREATEST(chat_user_settings.last_read_ts, EXCLUDED.last_read_ts),
                    last_delivered_ts = GREATEST(chat_user_settings.last_delivered_ts, EXCLUDED.last_delivered_ts)
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, userId)
                stmt.setObject(2, conversationId)
                stmt.setTimestamp(3, ts)
                stmt.setTimestamp(4, ts)
                stmt.executeUpdate()
            }

            val blocked = isBlockedEitherWayTx(conn, userId, peerId)
            val viewerPrivacy = readPrivacyTx(conn, userId)
            val peerPrivacy = readPrivacyTx(conn, peerId)
            val allowed = !blocked && viewerPrivacy.readReceipts == "ANYONE" && peerPrivacy.readReceipts == "ANYONE"
            ReadOrDeliveryUpdateResult(peerId, allowed)
        }

    fun markConversationDelivered(userId: UUID, conversationId: UUID, deliveredUpToEpochMs: Long): ReadOrDeliveryUpdateResult =
        withServiceTx { conn ->
            val peerId = conn.prepareStatement(
                """
                SELECT CASE WHEN user_a_id = ? THEN user_b_id ELSE user_a_id END AS peer_id
                FROM chat_conversations
                WHERE id = ? AND (user_a_id = ? OR user_b_id = ?)
                LIMIT 1
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, userId)
                stmt.setObject(2, conversationId)
                stmt.setObject(3, userId)
                stmt.setObject(4, userId)
                stmt.executeQuery().use { rs -> if (rs.next()) rs.getObject("peer_id", UUID::class.java) else null }
            } ?: return@withServiceTx ReadOrDeliveryUpdateResult(null, false)

            val ts = Timestamp.from(Instant.ofEpochMilli(deliveredUpToEpochMs.coerceAtLeast(1L)))
            conn.prepareStatement(
                """
                INSERT INTO chat_user_settings (user_id, conversation_id, last_delivered_ts)
                VALUES (?, ?, ?)
                ON CONFLICT (user_id, conversation_id)
                DO UPDATE SET last_delivered_ts = GREATEST(chat_user_settings.last_delivered_ts, EXCLUDED.last_delivered_ts)
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, userId)
                stmt.setObject(2, conversationId)
                stmt.setTimestamp(3, ts)
                stmt.executeUpdate()
            }

            val blocked = isBlockedEitherWayTx(conn, userId, peerId)
            val viewerPrivacy = readPrivacyTx(conn, userId)
            val peerPrivacy = readPrivacyTx(conn, peerId)
            val allowed = !blocked && viewerPrivacy.deliveryStatus == "ANYONE" && peerPrivacy.deliveryStatus == "ANYONE"
            ReadOrDeliveryUpdateResult(peerId, allowed)
        }

    fun updateConversationSettings(
        userId: UUID,
        conversationId: UUID,
        isMuted: Boolean?,
        disappearingTtlSec: Int?
    ): Boolean = withUserRls(userId) { conn ->
        val isMember = conn.prepareStatement(
            "SELECT 1 FROM chat_conversations WHERE id = ? AND (user_a_id = ? OR user_b_id = ?) LIMIT 1"
        ).use { stmt ->
            stmt.setObject(1, conversationId)
            stmt.setObject(2, userId)
            stmt.setObject(3, userId)
            stmt.executeQuery().use { it.next() }
        }
        if (!isMember) return@withUserRls false

        if (isMuted != null) {
            conn.prepareStatement(
                """
                INSERT INTO chat_user_settings (user_id, conversation_id, is_muted)
                VALUES (?, ?, ?)
                ON CONFLICT (user_id, conversation_id)
                DO UPDATE SET is_muted = EXCLUDED.is_muted
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, userId)
                stmt.setObject(2, conversationId)
                stmt.setBoolean(3, isMuted)
                stmt.executeUpdate()
            }
        }
        if (disappearingTtlSec != null) {
            val allowed = if (disappearingTtlSec in setOf(0, 86_400, 604_800, 2_592_000)) disappearingTtlSec else 0
            conn.prepareStatement(
                "UPDATE chat_conversations SET disappearing_ttl_sec = ? WHERE id = ?"
            ).use { stmt ->
                stmt.setInt(1, allowed)
                stmt.setObject(2, conversationId)
                stmt.executeUpdate()
            }
        }
        true
    }

    fun consumeViewOnce(userId: UUID, messageId: UUID): UUID? = withUserRls(userId) { conn ->
        conn.prepareStatement(
            """
            UPDATE chat_messages
            SET view_once_consumed_at = NOW(), ciphertext_b64 = ''
            WHERE id = ? AND recipient_id = ? AND is_view_once = TRUE AND view_once_consumed_at IS NULL
            RETURNING sender_id
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, messageId)
            stmt.setObject(2, userId)
            stmt.executeQuery().use { rs ->
                if (rs.next()) rs.getObject("sender_id", UUID::class.java) else null
            }
        }
    }

    fun upsertPinBackup(
        userId: UUID,
        saltB64: String,
        iterations: Int,
        nonceB64: String,
        ciphertextB64: String,
        version: Int
    ) = withUserRls(userId) { conn ->
        conn.prepareStatement(
            """
            INSERT INTO chat_pin_backups (user_id, salt_b64, iterations, nonce_b64, ciphertext_b64, version, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, NOW())
            ON CONFLICT (user_id) DO UPDATE SET
                salt_b64 = EXCLUDED.salt_b64,
                iterations = EXCLUDED.iterations,
                nonce_b64 = EXCLUDED.nonce_b64,
                ciphertext_b64 = EXCLUDED.ciphertext_b64,
                version = EXCLUDED.version,
                updated_at = NOW()
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.setString(2, saltB64)
            stmt.setInt(3, iterations.coerceIn(100_000, 600_000))
            stmt.setString(4, nonceB64)
            stmt.setString(5, ciphertextB64)
            stmt.setInt(6, version.coerceAtLeast(1))
            stmt.executeUpdate()
        }
    }

    fun getPinBackup(userId: UUID): PinBackupRecord? = withUserRls(userId) { conn ->
        conn.prepareStatement(
            """
            SELECT salt_b64, iterations, nonce_b64, ciphertext_b64, version, updated_at
            FROM chat_pin_backups
            WHERE user_id = ?
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) null
                else PinBackupRecord(
                    saltB64 = rs.getString("salt_b64"),
                    iterations = rs.getInt("iterations"),
                    nonceB64 = rs.getString("nonce_b64"),
                    ciphertextB64 = rs.getString("ciphertext_b64"),
                    version = rs.getInt("version"),
                    updatedAtEpochMs = rs.getTimestamp("updated_at").toInstant().toEpochMilli()
                )
            }
        }
    }

    fun deletePinBackup(userId: UUID) = withUserRls(userId) { conn ->
        conn.prepareStatement("DELETE FROM chat_pin_backups WHERE user_id = ?").use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeUpdate()
        }
    }

    fun createDeviceLinkSession(userId: UUID, sessionToken: String, newDeviceEphemeralPub: String): DeviceLinkSessionRecord =
        withUserRls(userId) { conn ->
            val expiresAt = Instant.now().plusSeconds(180L)
            conn.prepareStatement(
                """
                INSERT INTO chat_device_link_sessions (session_token, owner_user_id, new_device_ephemeral_pub, status, expires_at)
                VALUES (?, ?, ?, 'PENDING', ?)
                """.trimIndent()
            ).use { stmt ->
                stmt.setString(1, sessionToken)
                stmt.setObject(2, userId)
                stmt.setString(3, newDeviceEphemeralPub)
                stmt.setTimestamp(4, Timestamp.from(expiresAt))
                stmt.executeUpdate()
            }
            DeviceLinkSessionRecord(
                sessionToken = sessionToken,
                ownerUserId = userId,
                newDeviceEphemeralPub = newDeviceEphemeralPub,
                encryptedTransferBlobB64 = null,
                transferNonceB64 = null,
                primaryEphemeralPub = null,
                status = "PENDING",
                expiresAtEpochMs = expiresAt.toEpochMilli()
            )
        }

    fun approveDeviceLinkSession(
        userId: UUID,
        sessionToken: String,
        primaryEphemeralPub: String,
        transferNonceB64: String,
        encryptedTransferBlobB64: String
    ): Boolean = withUserRls(userId) { conn ->
        val updated = conn.prepareStatement(
            """
            UPDATE chat_device_link_sessions
            SET primary_ephemeral_pub = ?,
                transfer_nonce_b64 = ?,
                encrypted_transfer_blob_b64 = ?,
                status = 'APPROVED'
            WHERE session_token = ?
              AND owner_user_id = ?
              AND status = 'PENDING'
              AND expires_at > NOW()
            """.trimIndent()
        ).use { stmt ->
            stmt.setString(1, primaryEphemeralPub)
            stmt.setString(2, transferNonceB64)
            stmt.setString(3, encryptedTransferBlobB64)
            stmt.setString(4, sessionToken)
            stmt.setObject(5, userId)
            stmt.executeUpdate()
        }
        updated > 0
    }

    fun pollAndConsumeDeviceLinkSession(userId: UUID, sessionToken: String): DeviceLinkSessionRecord? =
        withUserRls(userId) { conn ->
            val record = conn.prepareStatement(
                """
                SELECT session_token, owner_user_id, new_device_ephemeral_pub,
                       encrypted_transfer_blob_b64, transfer_nonce_b64, primary_ephemeral_pub,
                       status, expires_at
                FROM chat_device_link_sessions
                WHERE session_token = ? AND owner_user_id = ? AND expires_at > NOW()
                LIMIT 1
                FOR UPDATE
                """.trimIndent()
            ).use { stmt ->
                stmt.setString(1, sessionToken)
                stmt.setObject(2, userId)
                stmt.executeQuery().use { rs ->
                    if (!rs.next()) null
                    else DeviceLinkSessionRecord(
                        sessionToken = rs.getString("session_token"),
                        ownerUserId = rs.getObject("owner_user_id", UUID::class.java),
                        newDeviceEphemeralPub = rs.getString("new_device_ephemeral_pub"),
                        encryptedTransferBlobB64 = rs.getString("encrypted_transfer_blob_b64"),
                        transferNonceB64 = rs.getString("transfer_nonce_b64"),
                        primaryEphemeralPub = rs.getString("primary_ephemeral_pub"),
                        status = rs.getString("status"),
                        expiresAtEpochMs = rs.getTimestamp("expires_at").toInstant().toEpochMilli()
                    )
                }
            }
            if (record?.status == "APPROVED") {
                conn.prepareStatement(
                    """
                    UPDATE chat_device_link_sessions
                    SET status = 'CONSUMED', encrypted_transfer_blob_b64 = NULL
                    WHERE session_token = ? AND owner_user_id = ?
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setString(1, sessionToken)
                    stmt.setObject(2, userId)
                    stmt.executeUpdate()
                }
            }
            record
        }

    // ---- Message Actions: Reactions, Edits, 3-Pin Cap, Delete-for-Me, Unsend, Forwarding Privacy ----

    private fun findConversationPeerTx(conn: Connection, userId: UUID, conversationId: UUID): UUID? =
        conn.prepareStatement(
            """
            SELECT CASE WHEN user_a_id = ? THEN user_b_id ELSE user_a_id END AS peer_id
            FROM chat_conversations
            WHERE id = ? AND (user_a_id = ? OR user_b_id = ?)
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.setObject(2, conversationId)
            stmt.setObject(3, userId)
            stmt.setObject(4, userId)
            stmt.executeQuery().use { rs ->
                if (rs.next()) rs.getObject("peer_id", UUID::class.java) else null
            }
        }

    private fun listPinnedMessagesTx(conn: Connection, conversationId: UUID): List<PinnedMessageRecord> =
        conn.prepareStatement(
            """
            SELECT conversation_id, client_message_id, content_kind, pinned_by_user_id, pinned_at
            FROM chat_pinned_messages
            WHERE conversation_id = ?
            ORDER BY pinned_at DESC
            LIMIT 3
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, conversationId)
            stmt.executeQuery().use { rs ->
                val list = mutableListOf<PinnedMessageRecord>()
                while (rs.next()) {
                    list.add(
                        PinnedMessageRecord(
                            conversationId = rs.getObject("conversation_id", UUID::class.java),
                            clientMessageId = rs.getString("client_message_id"),
                            contentKind = rs.getString("content_kind").orEmpty(),
                            pinnedByUserId = rs.getObject("pinned_by_user_id") as? UUID,
                            pinnedAtEpochMs = rs.getTimestamp("pinned_at").toInstant().toEpochMilli()
                        )
                    )
                }
                list
            }
        }

    private fun loadReactionsForMessageTx(
        conn: Connection,
        conversationId: UUID,
        clientMessageId: String
    ): List<MessageReactionRecord> = conn.prepareStatement(
        """
        SELECT user_id, emoji
        FROM chat_message_reactions
        WHERE conversation_id = ? AND client_message_id = ?
        ORDER BY created_at ASC
        """.trimIndent()
    ).use { stmt ->
        stmt.setObject(1, conversationId)
        stmt.setString(2, clientMessageId)
        stmt.executeQuery().use { rs ->
            val list = mutableListOf<MessageReactionRecord>()
            while (rs.next()) {
                list.add(MessageReactionRecord(rs.getObject("user_id", UUID::class.java), rs.getString("emoji")))
            }
            list
        }
    }

    private fun loadReactionsMapTx(
        conn: Connection,
        conversationId: UUID,
        clientMessageIds: List<String>
    ): Map<String, List<MessageReactionRecord>> {
        if (clientMessageIds.isEmpty()) return emptyMap()
        val placeholders = clientMessageIds.joinToString(",") { "?" }
        val result = mutableMapOf<String, MutableList<MessageReactionRecord>>()
        conn.prepareStatement(
            """
            SELECT client_message_id, user_id, emoji
            FROM chat_message_reactions
            WHERE conversation_id = ? AND client_message_id IN ($placeholders)
            ORDER BY created_at ASC
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, conversationId)
            clientMessageIds.forEachIndexed { idx, id -> stmt.setString(idx + 2, id) }
            stmt.executeQuery().use { rs ->
                while (rs.next()) {
                    val mid = rs.getString("client_message_id")
                    result.getOrPut(mid) { mutableListOf() }
                        .add(MessageReactionRecord(rs.getObject("user_id", UUID::class.java), rs.getString("emoji")))
                }
            }
        }
        return result
    }

    fun getForwardedFromSummaryTx(conn: Connection, userId: UUID): ForwardedFromSummaryRecord? =
        conn.prepareStatement(
            "SELECT id, display_name, username, avatar_key FROM users WHERE id = ? LIMIT 1"
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) null
                else ForwardedFromSummaryRecord(
                    userId = rs.getObject("id", UUID::class.java),
                    displayName = rs.getString("display_name").orEmpty(),
                    username = rs.getString("username").orEmpty(),
                    avatarKey = rs.getString("avatar_key")
                )
            }
        }

    fun toggleReaction(
        userId: UUID,
        conversationId: UUID,
        clientMessageId: String,
        emoji: String
    ): ReactionToggleResult = withServiceTx { conn ->
        val peerId = findConversationPeerTx(conn, userId, conversationId)
            ?: return@withServiceTx ReactionToggleResult.NotFound

        val msgExists = conn.prepareStatement(
            """
            SELECT 1 FROM chat_messages
            WHERE conversation_id = ? AND client_message_id = ? AND unsent_at IS NULL
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, conversationId)
            stmt.setString(2, clientMessageId)
            stmt.executeQuery().use { it.next() }
        }
        if (!msgExists) return@withServiceTx ReactionToggleResult.NotFound

        val deleted = conn.prepareStatement(
            """
            DELETE FROM chat_message_reactions
            WHERE conversation_id = ? AND client_message_id = ? AND user_id = ? AND emoji = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, conversationId)
            stmt.setString(2, clientMessageId)
            stmt.setObject(3, userId)
            stmt.setString(4, emoji)
            stmt.executeUpdate()
        }

        val active: Boolean
        if (deleted > 0) {
            active = false
        } else {
            conn.prepareStatement(
                """
                INSERT INTO chat_message_reactions (conversation_id, client_message_id, user_id, emoji)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (conversation_id, client_message_id, user_id, emoji) DO NOTHING
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, conversationId)
                stmt.setString(2, clientMessageId)
                stmt.setObject(3, userId)
                stmt.setString(4, emoji)
                stmt.executeUpdate()
            }
            active = true
        }
        ReactionToggleResult.Updated(
            peerUserId = peerId,
            active = active,
            emoji = emoji,
            reactions = loadReactionsForMessageTx(conn, conversationId, clientMessageId)
        )
    }

    fun editMessage(
        actorId: UUID,
        conversationId: UUID,
        clientMessageId: String,
        envelopes: List<OutgoingEnvelopeInput>
    ): EditMessageResult = withServiceTx { conn ->
        val peerId = findConversationPeerTx(conn, actorId, conversationId)
            ?: return@withServiceTx EditMessageResult.NotFound

        val ownership = conn.prepareStatement(
            """
            SELECT sender_id, unsent_at
            FROM chat_messages
            WHERE conversation_id = ? AND client_message_id = ?
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, conversationId)
            stmt.setString(2, clientMessageId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) null
                else rs.getObject("sender_id", UUID::class.java) to (rs.getTimestamp("unsent_at") != null)
            }
        } ?: return@withServiceTx EditMessageResult.NotFound

        if (!ChatMessageActionsPolicy.canEditOrUnsend(actorId, ownership.first, ownership.second)) {
            return@withServiceTx EditMessageResult.Forbidden
        }

        val editedAt = Instant.now()
        val editedTs = Timestamp.from(editedAt)
        val updatedEnvelopes = mutableListOf<ChatMessageEnvelopeRecord>()

        for (env in envelopes.take(16)) {
            val row = conn.prepareStatement(
                """
                UPDATE chat_messages
                SET ciphertext_b64 = ?, message_type = ?, edited_at = ?
                WHERE conversation_id = ?
                  AND client_message_id = ?
                  AND sender_id = ?
                  AND recipient_device_id = ?
                  AND unsent_at IS NULL
                RETURNING id, sender_device_id, recipient_id, recipient_device_id,
                          content_kind, reply_to_id, is_view_once, view_once_consumed_at,
                          expires_at, server_ts
                """.trimIndent()
            ).use { stmt ->
                stmt.setString(1, env.ciphertextB64)
                stmt.setInt(2, env.messageType)
                stmt.setTimestamp(3, editedTs)
                stmt.setObject(4, conversationId)
                stmt.setString(5, clientMessageId)
                stmt.setObject(6, actorId)
                stmt.setString(7, env.recipientDeviceId)
                stmt.executeQuery().use { rs ->
                    if (!rs.next()) null
                    else ChatMessageEnvelopeRecord(
                        id = rs.getObject("id", UUID::class.java),
                        conversationId = conversationId,
                        clientMessageId = clientMessageId,
                        senderId = actorId,
                        senderDeviceId = rs.getString("sender_device_id"),
                        recipientId = rs.getObject("recipient_id", UUID::class.java),
                        recipientDeviceId = rs.getString("recipient_device_id"),
                        messageType = env.messageType,
                        contentKind = rs.getString("content_kind"),
                        ciphertextB64 = env.ciphertextB64,
                        replyToId = rs.getString("reply_to_id"),
                        isViewOnce = rs.getBoolean("is_view_once"),
                        viewOnceConsumed = rs.getTimestamp("view_once_consumed_at") != null,
                        expiresAtEpochMs = rs.getTimestamp("expires_at")?.toInstant()?.toEpochMilli(),
                        serverTsEpochMs = rs.getTimestamp("server_ts").toInstant().toEpochMilli(),
                        editedAtEpochMs = editedAt.toEpochMilli()
                    )
                }
            }
            if (row != null) updatedEnvelopes.add(row)
        }

        // Ensure all copies of this message record the edited timestamp even for devices not in payload.
        conn.prepareStatement(
            "UPDATE chat_messages SET edited_at = ? WHERE conversation_id = ? AND client_message_id = ? AND sender_id = ? AND unsent_at IS NULL"
        ).use { stmt ->
            stmt.setTimestamp(1, editedTs)
            stmt.setObject(2, conversationId)
            stmt.setString(3, clientMessageId)
            stmt.setObject(4, actorId)
            stmt.executeUpdate()
        }

        EditMessageResult.Updated(
            peerUserId = peerId,
            conversationId = conversationId,
            clientMessageId = clientMessageId,
            editedAtEpochMs = editedAt.toEpochMilli(),
            envelopes = updatedEnvelopes
        )
    }

    fun listPinnedMessages(userId: UUID, conversationId: UUID): List<PinnedMessageRecord> =
        withServiceTx { conn ->
            if (findConversationPeerTx(conn, userId, conversationId) == null) return@withServiceTx emptyList()
            listPinnedMessagesTx(conn, conversationId)
        }

    fun pinMessage(userId: UUID, conversationId: UUID, clientMessageId: String): PinMessageResult =
        withServiceTx { conn ->
            val peerId = conn.prepareStatement(
                """
                SELECT CASE WHEN user_a_id = ? THEN user_b_id ELSE user_a_id END AS peer_id
                FROM chat_conversations
                WHERE id = ? AND (user_a_id = ? OR user_b_id = ?)
                LIMIT 1
                FOR UPDATE
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, userId)
                stmt.setObject(2, conversationId)
                stmt.setObject(3, userId)
                stmt.setObject(4, userId)
                stmt.executeQuery().use { rs ->
                    if (rs.next()) rs.getObject("peer_id", UUID::class.java) else null
                }
            } ?: return@withServiceTx PinMessageResult.NotFound

            val contentKind = conn.prepareStatement(
                """
                SELECT content_kind, is_view_once
                FROM chat_messages
                WHERE conversation_id = ? AND client_message_id = ? AND unsent_at IS NULL
                LIMIT 1
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, conversationId)
                stmt.setString(2, clientMessageId)
                stmt.executeQuery().use { rs ->
                    if (!rs.next()) null
                    else if (rs.getBoolean("is_view_once")) "view_once_blocked"
                    else rs.getString("content_kind").orEmpty()
                }
            } ?: return@withServiceTx PinMessageResult.NotFound
            if (contentKind == "view_once_blocked") return@withServiceTx PinMessageResult.NotFound

            val existingPins = listPinnedMessagesTx(conn, conversationId)
            val alreadyPinned = existingPins.any { it.clientMessageId == clientMessageId }
            if (!ChatMessageActionsPolicy.canPinWithCount(existingPins.size, alreadyPinned)) {
                return@withServiceTx PinMessageResult.LimitReached(existingPins)
            }

            if (!alreadyPinned) {
                conn.prepareStatement(
                    """
                    INSERT INTO chat_pinned_messages (conversation_id, client_message_id, content_kind, pinned_by_user_id)
                    VALUES (?, ?, ?, ?)
                    ON CONFLICT (conversation_id, client_message_id) DO NOTHING
                    """.trimIndent()
                ).use { stmt ->
                    stmt.setObject(1, conversationId)
                    stmt.setString(2, clientMessageId)
                    stmt.setString(3, contentKind)
                    stmt.setObject(4, userId)
                    stmt.executeUpdate()
                }
            }
            PinMessageResult.Pinned(peerId, listPinnedMessagesTx(conn, conversationId))
        }

    fun unpinMessage(userId: UUID, conversationId: UUID, clientMessageId: String): UnpinMessageResult =
        withServiceTx { conn ->
            val peerId = findConversationPeerTx(conn, userId, conversationId)
                ?: return@withServiceTx UnpinMessageResult.NotFound
            conn.prepareStatement(
                "DELETE FROM chat_pinned_messages WHERE conversation_id = ? AND client_message_id = ?"
            ).use { stmt ->
                stmt.setObject(1, conversationId)
                stmt.setString(2, clientMessageId)
                stmt.executeUpdate()
            }
            UnpinMessageResult.Unpinned(peerId, listPinnedMessagesTx(conn, conversationId))
        }

    fun deleteMessageForMe(userId: UUID, conversationId: UUID, clientMessageId: String): Boolean =
        withServiceTx { conn ->
            if (findConversationPeerTx(conn, userId, conversationId) == null) return@withServiceTx false
            conn.prepareStatement(
                """
                INSERT INTO chat_message_deletions (conversation_id, client_message_id, user_id)
                VALUES (?, ?, ?)
                ON CONFLICT (conversation_id, client_message_id, user_id) DO NOTHING
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, conversationId)
                stmt.setString(2, clientMessageId)
                stmt.setObject(3, userId)
                stmt.executeUpdate()
            }
            true
        }

    fun unsendMessageForEveryone(
        actorId: UUID,
        conversationId: UUID,
        clientMessageId: String
    ): UnsendMessageResult = withServiceTx { conn ->
        val peerId = conn.prepareStatement(
            """
            SELECT CASE WHEN user_a_id = ? THEN user_b_id ELSE user_a_id END AS peer_id
            FROM chat_conversations
            WHERE id = ? AND (user_a_id = ? OR user_b_id = ?)
            LIMIT 1
            FOR UPDATE
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, actorId)
            stmt.setObject(2, conversationId)
            stmt.setObject(3, actorId)
            stmt.setObject(4, actorId)
            stmt.executeQuery().use { rs ->
                if (rs.next()) rs.getObject("peer_id", UUID::class.java) else null
            }
        } ?: return@withServiceTx UnsendMessageResult.NotFound

        val meta = conn.prepareStatement(
            """
            SELECT sender_id, server_ts, unsent_at
            FROM chat_messages
            WHERE conversation_id = ? AND client_message_id = ?
            ORDER BY server_ts DESC
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, conversationId)
            stmt.setString(2, clientMessageId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) null
                else Triple(
                    rs.getObject("sender_id", UUID::class.java),
                    rs.getTimestamp("server_ts").toInstant().toEpochMilli(),
                    rs.getTimestamp("unsent_at") != null
                )
            }
        } ?: return@withServiceTx UnsendMessageResult.NotFound

        if (meta.first != actorId) return@withServiceTx UnsendMessageResult.Forbidden

        val wasAlreadyUnsent = meta.third
        val msgServerTsMs = meta.second

        val peerLastReadMs = conn.prepareStatement(
            """
            SELECT COALESCE(last_read_ts, to_timestamp(0)) AS last_read_ts
            FROM chat_user_settings
            WHERE user_id = ? AND conversation_id = ?
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, peerId)
            stmt.setObject(2, conversationId)
            stmt.executeQuery().use { rs ->
                if (rs.next()) rs.getTimestamp("last_read_ts").toInstant().toEpochMilli() else 0L
            }
        }

        // Compute unread count across recipient's most recent active device before marking unsent.
        val recipientUnreadBefore = conn.prepareStatement(
            """
            SELECT COUNT(DISTINCT m.client_message_id) AS cnt
            FROM chat_messages m
            WHERE m.conversation_id = ?
              AND m.recipient_id = ?
              AND m.unsent_at IS NULL
              AND m.server_ts > to_timestamp(? / 1000.0)
              AND (m.expires_at IS NULL OR m.expires_at > NOW())
              AND NOT EXISTS (
                  SELECT 1 FROM chat_message_deletions d
                  WHERE d.conversation_id = m.conversation_id
                    AND d.client_message_id = m.client_message_id
                    AND d.user_id = ?
              )
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, conversationId)
            stmt.setObject(2, peerId)
            stmt.setLong(3, peerLastReadMs)
            stmt.setObject(4, peerId)
            stmt.executeQuery().use { rs -> if (rs.next()) rs.getInt("cnt") else 0 }
        }

        val unsentAt = Instant.now()
        if (!wasAlreadyUnsent) {
            conn.prepareStatement(
                """
                UPDATE chat_messages
                SET unsent_at = ?, ciphertext_b64 = ''
                WHERE conversation_id = ? AND client_message_id = ? AND sender_id = ?
                """.trimIndent()
            ).use { stmt ->
                stmt.setTimestamp(1, Timestamp.from(unsentAt))
                stmt.setObject(2, conversationId)
                stmt.setString(3, clientMessageId)
                stmt.setObject(4, actorId)
                stmt.executeUpdate()
            }
            conn.prepareStatement(
                "DELETE FROM chat_pinned_messages WHERE conversation_id = ? AND client_message_id = ?"
            ).use { stmt ->
                stmt.setObject(1, conversationId)
                stmt.setString(2, clientMessageId)
                stmt.executeUpdate()
            }
            conn.prepareStatement(
                "DELETE FROM chat_message_reactions WHERE conversation_id = ? AND client_message_id = ?"
            ).use { stmt ->
                stmt.setObject(1, conversationId)
                stmt.setString(2, clientMessageId)
                stmt.executeUpdate()
            }
        }

        val (unreadAfter, delta) = ChatMessageActionsPolicy.computeRecipientUnreadAfterUnsend(
            currentRecipientUnreadCount = recipientUnreadBefore,
            messageServerTsEpochMs = msgServerTsMs,
            recipientLastReadTsEpochMs = peerLastReadMs,
            wasAlreadyUnsent = wasAlreadyUnsent
        )

        UnsendMessageResult.Unsent(
            peerUserId = peerId,
            recipientUnreadCount = unreadAfter,
            unreadCountDelta = delta,
            unsentAtEpochMs = unsentAt.toEpochMilli(),
            activePins = listPinnedMessagesTx(conn, conversationId)
        )
    }

    /**
     * Authoritatively verifies forwarding permission against both immediate sender and
     * chain origin author privacy settings. Returns the verified (forwardedFromUserId, chainOriginUserId)
     * pair, or null if blocked by privacy or missing membership.
     */
    fun authorizeForwardSource(
        actorId: UUID,
        sourceConversationId: UUID,
        sourceClientMessageId: String
    ): Pair<UUID, UUID>? = withServiceTx { conn ->
        if (findConversationPeerTx(conn, actorId, sourceConversationId) == null) return@withServiceTx null
        val row = conn.prepareStatement(
            """
            SELECT sender_id, forward_chain_origin_user_id, is_view_once, unsent_at
            FROM chat_messages
            WHERE conversation_id = ? AND client_message_id = ?
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, sourceConversationId)
            stmt.setString(2, sourceClientMessageId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) null
                else arrayOf<Any?>(
                    rs.getObject("sender_id", UUID::class.java),
                    rs.getObject("forward_chain_origin_user_id") as? UUID,
                    rs.getBoolean("is_view_once"),
                    rs.getTimestamp("unsent_at") != null
                )
            }
        } ?: return@withServiceTx null

        val immediateSender = row[0] as UUID
        val originAuthor = (row[1] as? UUID) ?: immediateSender
        val isViewOnce = row[2] as Boolean
        val isUnsent = row[3] as Boolean
        if (isUnsent || isViewOnce) return@withServiceTx null

        val senderPrivacy = readPrivacyTx(conn, immediateSender)
        val originPrivacy = if (originAuthor == immediateSender) senderPrivacy else readPrivacyTx(conn, originAuthor)
        if (!ChatMessageActionsPolicy.isForwardingAllowed(
                originAuthorCanForward = originPrivacy.whoCanForward == "ANYONE",
                immediateSenderCanForward = senderPrivacy.whoCanForward == "ANYONE",
                isViewOnce = false
            )
        ) {
            return@withServiceTx null
        }
        immediateSender to originAuthor
    }
}
