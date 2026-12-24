-- Telefam Migration 009: End-to-End Encrypted Chats, PQXDH Device PreKeys, PIN Backups & QR Linking
-- All tables enforce PostgreSQL Row-Level Security with FORCE ROW LEVEL SECURITY.

-- Some early deployments used a different chat schema. Preserve those tables
-- rather than dropping them, but only archive them automatically when empty;
-- non-empty legacy data requires an explicit data migration.
DO $$
BEGIN
    IF to_regclass('public.chat_conversations') IS NOT NULL
       AND NOT EXISTS (
           SELECT 1 FROM information_schema.columns
           WHERE table_schema = 'public' AND table_name = 'chat_conversations' AND column_name = 'id'
       ) THEN
        IF (SELECT COUNT(*) FROM chat_conversations) = 0 THEN
            ALTER TABLE chat_conversations RENAME TO chat_conversations_legacy_20261224;
        ELSE
            RAISE EXCEPTION 'legacy chat_conversations contains data; migrate before applying migration 009';
        END IF;
    END IF;

    IF to_regclass('public.chat_messages') IS NOT NULL
       AND NOT EXISTS (
           SELECT 1 FROM information_schema.columns
           WHERE table_schema = 'public' AND table_name = 'chat_messages' AND column_name = 'id'
       ) THEN
        IF (SELECT COUNT(*) FROM chat_messages) = 0 THEN
            ALTER TABLE chat_messages RENAME TO chat_messages_legacy_20261224;
        ELSE
            RAISE EXCEPTION 'legacy chat_messages contains data; migrate before applying migration 009';
        END IF;
    END IF;
END
$$;

CREATE TABLE IF NOT EXISTS user_devices (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    device_id TEXT NOT NULL,
    device_name TEXT NOT NULL DEFAULT '',
    platform TEXT NOT NULL DEFAULT 'android',
    registration_id INTEGER NOT NULL,
    identity_key_pub TEXT NOT NULL,
    signed_prekey_id INTEGER NOT NULL,
    signed_prekey_pub TEXT NOT NULL,
    signed_prekey_sig TEXT NOT NULL,
    kyber_prekey_id INTEGER,
    kyber_prekey_pub TEXT,
    kyber_prekey_sig TEXT,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, device_id)
);

CREATE INDEX IF NOT EXISTS idx_user_devices_user_active ON user_devices(user_id) WHERE is_active = TRUE;

CREATE TABLE IF NOT EXISTS user_one_time_prekeys (
    id BIGSERIAL PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    device_id TEXT NOT NULL,
    key_id INTEGER NOT NULL,
    public_key TEXT NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, device_id, key_id)
);

CREATE INDEX IF NOT EXISTS idx_otpk_available
    ON user_one_time_prekeys(user_id, device_id, id)
    WHERE consumed_at IS NULL;

CREATE TABLE IF NOT EXISTS chat_conversations (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_a_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    user_b_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    disappearing_ttl_sec INTEGER NOT NULL DEFAULT 0,
    last_message_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CHECK (user_a_id <> user_b_id),
    CHECK (user_a_id < user_b_id),
    UNIQUE (user_a_id, user_b_id)
);

CREATE INDEX IF NOT EXISTS idx_chat_conv_user_a ON chat_conversations(user_a_id, last_message_at DESC NULLS LAST);
CREATE INDEX IF NOT EXISTS idx_chat_conv_user_b ON chat_conversations(user_b_id, last_message_at DESC NULLS LAST);

CREATE TABLE IF NOT EXISTS chat_messages (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id UUID NOT NULL REFERENCES chat_conversations(id) ON DELETE CASCADE,
    client_message_id TEXT NOT NULL,
    sender_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    sender_device_id TEXT NOT NULL,
    recipient_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    recipient_device_id TEXT NOT NULL,
    message_type INTEGER NOT NULL, -- Signal ciphertext type: 2=WHISPER, 3=PREKEY
    content_kind TEXT NOT NULL DEFAULT 'text', -- text | gif | sticker | clip | voice | voice_view_once
    ciphertext_b64 TEXT NOT NULL,
    reply_to_id TEXT,
    is_view_once BOOLEAN NOT NULL DEFAULT FALSE,
    view_once_consumed_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ,
    server_ts TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (sender_id, recipient_device_id, client_message_id)
);

CREATE INDEX IF NOT EXISTS idx_chat_msg_conv_ts ON chat_messages(conversation_id, server_ts DESC);
CREATE INDEX IF NOT EXISTS idx_chat_msg_recipient_unread
    ON chat_messages(recipient_id, recipient_device_id, server_ts DESC)
    WHERE view_once_consumed_at IS NULL;

CREATE TABLE IF NOT EXISTS chat_user_settings (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    conversation_id UUID NOT NULL REFERENCES chat_conversations(id) ON DELETE CASCADE,
    is_muted BOOLEAN NOT NULL DEFAULT FALSE,
    last_read_ts TIMESTAMPTZ NOT NULL DEFAULT to_timestamp(0),
    PRIMARY KEY (user_id, conversation_id)
);

CREATE TABLE IF NOT EXISTS chat_pin_backups (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    salt_b64 TEXT NOT NULL,
    iterations INTEGER NOT NULL CHECK (iterations >= 100000 AND iterations <= 600000),
    nonce_b64 TEXT NOT NULL,
    ciphertext_b64 TEXT NOT NULL,
    version INTEGER NOT NULL DEFAULT 1,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS chat_device_link_sessions (
    session_token TEXT PRIMARY KEY,
    owner_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    new_device_ephemeral_pub TEXT NOT NULL,
    encrypted_transfer_blob_b64 TEXT,
    transfer_nonce_b64 TEXT,
    primary_ephemeral_pub TEXT,
    status TEXT NOT NULL DEFAULT 'PENDING', -- PENDING | APPROVED | CONSUMED
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_device_link_expires ON chat_device_link_sessions(expires_at);

-- Strict Row-Level Security on every chat & cryptographic table
ALTER TABLE user_devices ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_devices FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS user_devices_rls ON user_devices;
CREATE POLICY user_devices_rls ON user_devices
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id::text = current_setting('app.current_user_id', true)
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id::text = current_setting('app.current_user_id', true)
    );

ALTER TABLE user_one_time_prekeys ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_one_time_prekeys FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS user_otpk_rls ON user_one_time_prekeys;
CREATE POLICY user_otpk_rls ON user_one_time_prekeys
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id::text = current_setting('app.current_user_id', true)
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id::text = current_setting('app.current_user_id', true)
    );

ALTER TABLE chat_conversations ENABLE ROW LEVEL SECURITY;
ALTER TABLE chat_conversations FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS chat_conversations_rls ON chat_conversations;
CREATE POLICY chat_conversations_rls ON chat_conversations
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_a_id::text = current_setting('app.current_user_id', true)
        OR user_b_id::text = current_setting('app.current_user_id', true)
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_a_id::text = current_setting('app.current_user_id', true)
        OR user_b_id::text = current_setting('app.current_user_id', true)
    );

ALTER TABLE chat_messages ENABLE ROW LEVEL SECURITY;
ALTER TABLE chat_messages FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS chat_messages_rls ON chat_messages;
CREATE POLICY chat_messages_rls ON chat_messages
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR sender_id::text = current_setting('app.current_user_id', true)
        OR recipient_id::text = current_setting('app.current_user_id', true)
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR sender_id::text = current_setting('app.current_user_id', true)
    );

ALTER TABLE chat_user_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE chat_user_settings FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS chat_user_settings_rls ON chat_user_settings;
CREATE POLICY chat_user_settings_rls ON chat_user_settings
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id::text = current_setting('app.current_user_id', true)
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id::text = current_setting('app.current_user_id', true)
    );

ALTER TABLE chat_pin_backups ENABLE ROW LEVEL SECURITY;
ALTER TABLE chat_pin_backups FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS chat_pin_backups_rls ON chat_pin_backups;
CREATE POLICY chat_pin_backups_rls ON chat_pin_backups
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id::text = current_setting('app.current_user_id', true)
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id::text = current_setting('app.current_user_id', true)
    );

ALTER TABLE chat_device_link_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE chat_device_link_sessions FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS chat_device_link_sessions_rls ON chat_device_link_sessions;
CREATE POLICY chat_device_link_sessions_rls ON chat_device_link_sessions
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id::text = current_setting('app.current_user_id', true)
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id::text = current_setting('app.current_user_id', true)
    );
