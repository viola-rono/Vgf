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
    val lastMessageSenderId: UUID?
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
    val serverTsEpochMs: Long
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
    data class Stored(val conversationId: UUID, val messages: List<ChatMessageEnvelopeRecord>) : SendMessageResult
    data object Blocked : SendMessageResult
    data object InvalidRecipient : SendMessageResult
}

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

    fun listConversations(viewerId: UUID, deviceId: String): List<ChatConversationSummaryRecord> =
        withServiceTx { conn ->
            val items = mutableListOf<ChatConversationSummaryRecord>()
            conn.prepareStatement(
                """
                SELECT c.id AS conv_id,
                       CASE WHEN c.user_a_id = ? THEN c.user_b_id ELSE c.user_a_id END AS peer_id,
                       c.disappearing_ttl_sec,
                       c.last_message_at,
                       u.display_name,
                       u.username,
                       u.avatar_key,
                       u.last_active_at,
                       un.nickname,
                       COALESCE(s.is_muted, FALSE) AS is_muted,
                       COALESCE(s.last_read_ts, to_timestamp(0)) AS last_read_ts,
                       EXISTS (SELECT 1 FROM user_blocks b WHERE b.blocker_id = ? AND b.blocked_id = u.id) AS blocked_by_viewer,
                       EXISTS (SELECT 1 FROM user_blocks b WHERE b.blocker_id = u.id AND b.blocked_id = ?) AS blocked_by_peer,
                       (
                           SELECT COUNT(*) FROM chat_messages m
                           WHERE m.conversation_id = c.id
                             AND m.recipient_id = ?
                             AND m.recipient_device_id = ?
                             AND m.server_ts > COALESCE(s.last_read_ts, to_timestamp(0))
                             AND (m.expires_at IS NULL OR m.expires_at > NOW())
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
                LEFT JOIN LATERAL (
                    SELECT id, server_ts, content_kind, is_view_once, sender_id
                    FROM chat_messages
                    WHERE conversation_id = c.id
                      AND (
                          (recipient_id = ? AND recipient_device_id = ?)
                          OR (sender_id = ? AND sender_device_id = ?)
                      )
                      AND (expires_at IS NULL OR expires_at > NOW())
                    ORDER BY server_ts DESC
                    LIMIT 1
                ) lm ON TRUE
                WHERE c.user_a_id = ? OR c.user_b_id = ?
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
                stmt.setString(i++, deviceId)
                stmt.setObject(i++, viewerId)
                stmt.setString(i++, deviceId)
                stmt.setObject(i++, viewerId)
                stmt.setObject(i, viewerId)
                stmt.executeQuery().use { rs ->
                    while (rs.next()) {
                        val blockedViewer = rs.getBoolean("blocked_by_viewer")
                        val blockedPeer = rs.getBoolean("blocked_by_peer")
                        items.add(
                            ChatConversationSummaryRecord(
                                conversationId = rs.getObject("conv_id", UUID::class.java),
                                peerUserId = rs.getObject("peer_id", UUID::class.java),
                                peerDisplayName = rs.getString("display_name").orEmpty(),
                                peerUsername = rs.getString("username").orEmpty(),
                                peerAvatarKey = if (blockedViewer || blockedPeer) null else rs.getString("avatar_key"),
                                peerNickname = rs.getString("nickname"),
                                peerLastActiveAtEpochMs = rs.getTimestamp("last_active_at")?.toInstant()?.toEpochMilli() ?: 0L,
                                isBlockedByViewer = blockedViewer,
                                isBlockedByPeer = blockedPeer,
                                isMuted = rs.getBoolean("is_muted"),
                                disappearingTtlSec = rs.getInt("disappearing_ttl_sec"),
                                unreadCount = rs.getInt("unread_cnt"),
                                lastMessageId = rs.getObject("last_msg_id") as? UUID,
                                lastMessageAtEpochMs = rs.getTimestamp("last_msg_ts")?.toInstant()?.toEpochMilli(),
                                lastMessageContentKind = rs.getString("last_msg_kind"),
                                lastMessageIsViewOnce = rs.getBoolean("last_msg_view_once"),
                                lastMessageSenderId = rs.getObject("last_msg_sender_id") as? UUID
                            )
                        )
                    }
                }
            }
            items
        }

    fun getOrCreateConversation(userId: UUID, peerUserId: UUID): UUID = withServiceTx { conn ->
        ensureConversationTx(conn, userId, peerUserId)
    }

    private fun ensureConversationTx(conn: Connection, userId: UUID, peerUserId: UUID): UUID {
        val (a, b) = if (userId.toString() < peerUserId.toString()) userId to peerUserId else peerUserId to userId
        conn.prepareStatement(
            """
            INSERT INTO chat_conversations (user_a_id, user_b_id)
            VALUES (?, ?)
            ON CONFLICT (user_a_id, user_b_id) DO NOTHING
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, a)
            stmt.setObject(2, b)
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
        val isViewOnce: Boolean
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

        val isBlocked = conn.prepareStatement(
            """
            SELECT 1 FROM user_blocks
            WHERE (blocker_id = ? AND blocked_id = ?) OR (blocker_id = ? AND blocked_id = ?)
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, senderId)
            stmt.setObject(2, recipientId)
            stmt.setObject(3, recipientId)
            stmt.setObject(4, senderId)
            stmt.executeQuery().use { it.next() }
        }
        if (isBlocked) return@withServiceTx SendMessageResult.Blocked

        val convId = ensureConversationTx(conn, senderId, recipientId)
        val ttlSec = conn.prepareStatement(
            "SELECT disappearing_ttl_sec FROM chat_conversations WHERE id = ? LIMIT 1"
        ).use { stmt ->
            stmt.setObject(1, convId)
            stmt.executeQuery().use { rs -> if (rs.next()) rs.getInt("disappearing_ttl_sec") else 0 }
        }
        val expiresAt = if (ttlSec > 0) Timestamp.from(Instant.now().plusSeconds(ttlSec.toLong())) else null
        val stored = mutableListOf<ChatMessageEnvelopeRecord>()

        for (env in envelopes.take(16)) {
            val row = conn.prepareStatement(
                """
                INSERT INTO chat_messages (
                    conversation_id, client_message_id, sender_id, sender_device_id,
                    recipient_id, recipient_device_id, message_type, content_kind,
                    ciphertext_b64, reply_to_id, is_view_once, expires_at
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (sender_id, recipient_device_id, client_message_id)
                DO UPDATE SET client_message_id = EXCLUDED.client_message_id
                RETURNING id, server_ts, expires_at, view_once_consumed_at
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
                stmt.executeQuery().use { rs ->
                    rs.next()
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
                        serverTsEpochMs = rs.getTimestamp("server_ts").toInstant().toEpochMilli()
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

        SendMessageResult.Stored(convId, stored)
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
            SELECT id, conversation_id, client_message_id, sender_id, sender_device_id,
                   recipient_id, recipient_device_id, message_type, content_kind,
                   ciphertext_b64, reply_to_id, is_view_once, view_once_consumed_at,
                   expires_at, server_ts
            FROM chat_messages
            WHERE conversation_id = ?
              AND recipient_id = ? AND recipient_device_id = ?
              AND server_ts < ?
              AND (expires_at IS NULL OR expires_at > NOW())
            ORDER BY server_ts DESC
            LIMIT ?
            """.trimIndent()
        } else {
            """
            SELECT id, conversation_id, client_message_id, sender_id, sender_device_id,
                   recipient_id, recipient_device_id, message_type, content_kind,
                   ciphertext_b64, reply_to_id, is_view_once, view_once_consumed_at,
                   expires_at, server_ts
            FROM chat_messages
            WHERE conversation_id = ?
              AND recipient_id = ? AND recipient_device_id = ?
              AND (expires_at IS NULL OR expires_at > NOW())
            ORDER BY server_ts DESC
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
            stmt.setInt(idx, safeLimit)
            stmt.executeQuery().use { rs ->
                while (rs.next()) {
                    val consumed = rs.getTimestamp("view_once_consumed_at") != null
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
                            ciphertextB64 = if (consumed) "" else rs.getString("ciphertext_b64"),
                            replyToId = rs.getString("reply_to_id"),
                            isViewOnce = rs.getBoolean("is_view_once"),
                            viewOnceConsumed = consumed,
                            expiresAtEpochMs = rs.getTimestamp("expires_at")?.toInstant()?.toEpochMilli(),
                            serverTsEpochMs = rs.getTimestamp("server_ts").toInstant().toEpochMilli()
                        )
                    )
                }
            }
        }
        items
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

    fun markConversationRead(userId: UUID, conversationId: UUID, readUpToEpochMs: Long) =
        withUserRls(userId) { conn ->
            val ts = Timestamp.from(Instant.ofEpochMilli(readUpToEpochMs.coerceAtLeast(1L)))
            conn.prepareStatement(
                """
                INSERT INTO chat_user_settings (user_id, conversation_id, last_read_ts)
                VALUES (?, ?, ?)
                ON CONFLICT (user_id, conversation_id)
                DO UPDATE SET last_read_ts = GREATEST(chat_user_settings.last_read_ts, EXCLUDED.last_read_ts)
                """.trimIndent()
            ).use { stmt ->
                stmt.setObject(1, userId)
                stmt.setObject(2, conversationId)
                stmt.setTimestamp(3, ts)
                stmt.executeUpdate()
            }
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
}
