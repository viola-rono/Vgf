package com.telefam.forrum.backend.push

import com.telefam.forrum.backend.auth.AuthDatabase
import java.sql.Connection
import java.util.UUID

data class PushTokenRecord(
    val userId: UUID,
    val deviceId: String,
    val platform: String,
    val token: String,
    val sandbox: Boolean
)

data class NotificationPreferencesRecord(
    val muted: Boolean = false,
    val showPreview: Boolean = true,
    val soundEnabled: Boolean = true,
    val vibrateEnabled: Boolean = true
)

data class PushDeliveryContext(
    val senderDisplayName: String,
    val senderUsername: String,
    val senderAvatarKey: String?,
    val conversationMuted: Boolean,
    val isBlocked: Boolean,
    val preferences: NotificationPreferencesRecord,
    val unreadCountForDevice: Int,
    val target: PushTokenRecord
)

/**
 * RLS-enforced PostgreSQL persistence for device push tokens and notification preferences.
 * Raw push tokens are never logged and are revoked immediately on logout or invalidation.
 */
class PushDatabase(private val authDb: AuthDatabase) {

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

    fun upsertToken(
        userId: UUID,
        deviceId: String,
        platform: String,
        token: String,
        sandbox: Boolean,
        appVersion: String
    ) = withServiceTx { conn ->
        // Prevent the same physical device push token from delivering alerts to a previous account.
        conn.prepareStatement(
            """
            UPDATE user_push_tokens
            SET revoked_at = NOW(), updated_at = NOW()
            WHERE token = ? AND NOT (user_id = ? AND device_id = ?) AND revoked_at IS NULL
            """.trimIndent()
        ).use { stmt ->
            stmt.setString(1, token)
            stmt.setObject(2, userId)
            stmt.setString(3, deviceId)
            stmt.executeUpdate()
        }

        conn.prepareStatement(
            """
            INSERT INTO user_push_tokens (user_id, device_id, platform, token, sandbox, app_version, revoked_at, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, NULL, NOW())
            ON CONFLICT (user_id, device_id) DO UPDATE SET
                platform = EXCLUDED.platform,
                token = EXCLUDED.token,
                sandbox = EXCLUDED.sandbox,
                app_version = EXCLUDED.app_version,
                revoked_at = NULL,
                updated_at = NOW()
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.setString(2, deviceId)
            stmt.setString(3, platform)
            stmt.setString(4, token)
            stmt.setBoolean(5, sandbox)
            stmt.setString(6, appVersion.take(32))
            stmt.executeUpdate()
        }
    }

    fun revokeToken(userId: UUID, deviceId: String) = withUserRls(userId) { conn ->
        conn.prepareStatement(
            """
            UPDATE user_push_tokens
            SET revoked_at = NOW(), updated_at = NOW()
            WHERE user_id = ? AND device_id = ? AND revoked_at IS NULL
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.setString(2, deviceId)
            stmt.executeUpdate()
        }
    }

    fun revokeTokenByValue(token: String) = withServiceTx { conn ->
        conn.prepareStatement(
            """
            UPDATE user_push_tokens
            SET revoked_at = NOW(), updated_at = NOW()
            WHERE token = ? AND revoked_at IS NULL
            """.trimIndent()
        ).use { stmt ->
            stmt.setString(1, token)
            stmt.executeUpdate()
        }
    }

    fun getPreferences(userId: UUID): NotificationPreferencesRecord = withUserRls(userId) { conn ->
        conn.prepareStatement(
            """
            SELECT muted, show_preview, sound_enabled, vibrate_enabled
            FROM user_notification_preferences
            WHERE user_id = ?
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) NotificationPreferencesRecord()
                else NotificationPreferencesRecord(
                    muted = rs.getBoolean("muted"),
                    showPreview = rs.getBoolean("show_preview"),
                    soundEnabled = rs.getBoolean("sound_enabled"),
                    vibrateEnabled = rs.getBoolean("vibrate_enabled")
                )
            }
        }
    }

    fun upsertPreferences(
        userId: UUID,
        prefs: NotificationPreferencesRecord
    ): NotificationPreferencesRecord = withUserRls(userId) { conn ->
        conn.prepareStatement(
            """
            INSERT INTO user_notification_preferences (user_id, muted, show_preview, sound_enabled, vibrate_enabled, updated_at)
            VALUES (?, ?, ?, ?, ?, NOW())
            ON CONFLICT (user_id) DO UPDATE SET
                muted = EXCLUDED.muted,
                show_preview = EXCLUDED.show_preview,
                sound_enabled = EXCLUDED.sound_enabled,
                vibrate_enabled = EXCLUDED.vibrate_enabled,
                updated_at = NOW()
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, userId)
            stmt.setBoolean(2, prefs.muted)
            stmt.setBoolean(3, prefs.showPreview)
            stmt.setBoolean(4, prefs.soundEnabled)
            stmt.setBoolean(5, prefs.vibrateEnabled)
            stmt.executeUpdate()
        }
        prefs
    }

    /**
     * Resolves delivery context for a single recipient device while enforcing
     * block relationships, per-conversation mute, and global notification preferences.
     */
    fun resolveDeliveryContext(
        senderId: UUID,
        recipientId: UUID,
        recipientDeviceId: String,
        conversationId: UUID
    ): PushDeliveryContext? = withServiceTx { conn ->
        val tokenRow = conn.prepareStatement(
            """
            SELECT platform, token, sandbox
            FROM user_push_tokens
            WHERE user_id = ? AND device_id = ? AND revoked_at IS NULL
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, recipientId)
            stmt.setString(2, recipientDeviceId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) null
                else PushTokenRecord(
                    userId = recipientId,
                    deviceId = recipientDeviceId,
                    platform = rs.getString("platform"),
                    token = rs.getString("token"),
                    sandbox = rs.getBoolean("sandbox")
                )
            }
        } ?: return@withServiceTx null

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
        if (isBlocked) return@withServiceTx null

        val convMutedAndUnread = conn.prepareStatement(
            """
            SELECT
                COALESCE(s.is_muted, FALSE) AS is_muted,
                (
                    SELECT COUNT(*) FROM chat_messages m
                    WHERE m.conversation_id = ?
                      AND m.recipient_id = ?
                      AND m.recipient_device_id = ?
                      AND m.server_ts > COALESCE(s.last_read_ts, to_timestamp(0))
                      AND (m.expires_at IS NULL OR m.expires_at > NOW())
                ) AS unread_cnt
            FROM (SELECT 1) one
            LEFT JOIN chat_user_settings s
              ON s.user_id = ? AND s.conversation_id = ?
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, conversationId)
            stmt.setObject(2, recipientId)
            stmt.setString(3, recipientDeviceId)
            stmt.setObject(4, recipientId)
            stmt.setObject(5, conversationId)
            stmt.executeQuery().use { rs ->
                if (rs.next()) rs.getBoolean("is_muted") to rs.getInt("unread_cnt") else false to 1
            }
        }

        val prefs = conn.prepareStatement(
            """
            SELECT muted, show_preview, sound_enabled, vibrate_enabled
            FROM user_notification_preferences
            WHERE user_id = ?
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, recipientId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) NotificationPreferencesRecord()
                else NotificationPreferencesRecord(
                    muted = rs.getBoolean("muted"),
                    showPreview = rs.getBoolean("show_preview"),
                    soundEnabled = rs.getBoolean("sound_enabled"),
                    vibrateEnabled = rs.getBoolean("vibrate_enabled")
                )
            }
        }

        val senderRow = conn.prepareStatement(
            """
            SELECT u.display_name, u.username, u.avatar_key, un.nickname
            FROM users u
            LEFT JOIN user_nicknames un ON un.viewer_id = ? AND un.target_id = u.id
            WHERE u.id = ?
            LIMIT 1
            """.trimIndent()
        ).use { stmt ->
            stmt.setObject(1, recipientId)
            stmt.setObject(2, senderId)
            stmt.executeQuery().use { rs ->
                if (!rs.next()) return@withServiceTx null
                val nick = rs.getString("nickname")?.takeIf { it.isNotBlank() }
                val name = nick ?: rs.getString("display_name")?.takeIf { it.isNotBlank() }
                    ?: rs.getString("username").orEmpty()
                Triple(name, rs.getString("username").orEmpty(), rs.getString("avatar_key"))
            }
        }

        PushDeliveryContext(
            senderDisplayName = senderRow.first,
            senderUsername = senderRow.second,
            senderAvatarKey = senderRow.third,
            conversationMuted = convMutedAndUnread.first,
            isBlocked = false,
            preferences = prefs,
            unreadCountForDevice = convMutedAndUnread.second.coerceAtLeast(1),
            target = tokenRow
        )
    }
}
