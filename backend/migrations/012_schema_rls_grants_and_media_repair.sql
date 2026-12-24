-- Telefam Migration 012: Schema, RLS, Least-Privilege Grants & Persistent Media Storage Repair
-- Safe and idempotent on both fresh and already-migrated PostgreSQL databases.
-- Preserves prior migration history without renumbering earlier files.

-- 1. Ensure runtime role exists with strict least-privilege defaults.
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'telefam_app') THEN
        CREATE ROLE telefam_app NOINHERIT LOGIN NOBYPASSRLS;
    END IF;
END
$$;

-- 2. Normalize legacy user_nicknames column names if an older deployment still carries them.
DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'user_nicknames' AND column_name = 'owner_id'
    ) AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'user_nicknames' AND column_name = 'viewer_id'
    ) THEN
        ALTER TABLE user_nicknames RENAME COLUMN owner_id TO viewer_id;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'user_nicknames' AND column_name = 'viewer_user_id'
    ) AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'user_nicknames' AND column_name = 'viewer_id'
    ) THEN
        ALTER TABLE user_nicknames RENAME COLUMN viewer_user_id TO viewer_id;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'user_nicknames' AND column_name = 'target_user_id'
    ) AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public' AND table_name = 'user_nicknames' AND column_name = 'target_id'
    ) THEN
        ALTER TABLE user_nicknames RENAME COLUMN target_user_id TO target_id;
    END IF;
END
$$;

-- 3. Persistent PostgreSQL storage for validated avatars and profile background photos.
-- Survives container restarts and horizontal scaling without relying on ephemeral local disk.
CREATE TABLE IF NOT EXISTS media_blobs (
    media_type TEXT NOT NULL CHECK (media_type IN ('avatar', 'background')),
    object_key TEXT NOT NULL CHECK (
        object_key ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.jpg$'
    ),
    owner_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    content_type TEXT NOT NULL DEFAULT 'image/jpeg' CHECK (content_type = 'image/jpeg'),
    data BYTEA NOT NULL,
    byte_size INTEGER NOT NULL CHECK (byte_size > 0 AND byte_size <= 1048576),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (media_type, object_key)
);

CREATE INDEX IF NOT EXISTS idx_media_blobs_owner_type
    ON media_blobs (owner_user_id, media_type, created_at DESC);

-- 4. Complete union of every API rate-limit scope referenced across Application.kt, ChatRoutes.kt & PushRoutes.kt.
ALTER TABLE api_rate_limits DROP CONSTRAINT IF EXISTS api_rate_limits_scope_check;
ALTER TABLE api_rate_limits ADD CONSTRAINT api_rate_limits_scope_check CHECK (
    scope IN (
        'AUTH_VERIFY_IP', 'AUTH_VERIFY_DEVICE',
        'AUTH_FEDERATED_IP', 'AUTH_FEDERATED_DEVICE',
        'AUTH_REFRESH_IP', 'AUTH_REFRESH_DEVICE',
        'AUTH_LOGOUT_IP',
        'PROFILE_USERNAME_CHECK_USER',
        'PROFILE_UPDATE_USER',
        'PROFILE_AVATAR_UPLOAD_USER', 'PROFILE_AVATAR_UPLOAD_IP',
        'CONTACTS_LIST_USER', 'CONTACTS_LIST_IP',
        'CONTACTS_SEARCH_USER', 'CONTACTS_SEARCH_IP',
        'FOLLOW_MUTATION_USER', 'FOLLOW_MUTATION_IP',
        'SIGNALS_UPDATE_USER',
        'PROFILE_REFRESH_USER',
        'PROFILE_BG_UPLOAD_USER', 'PROFILE_BG_UPLOAD_IP',
        'PROFILE_BG_MUTATE_USER',
        'PROFILE_VIEW_USER', 'PROFILE_VIEW_IP',
        'PROFILE_SOCIAL_LIST_USER', 'PROFILE_SOCIAL_LIST_IP',
        'NICKNAME_MUTATE_USER',
        'BLOCK_MUTATE_USER',
        'REPORT_SUBMIT_USER', 'REPORT_SUBMIT_IP',
        'IMPERSONATION_LOOKUP_USER',
        'EVENTS_STREAM_USER',
        'CHAT_KEYS_USER', 'CHAT_PREKEYS_USER',
        'CHAT_LIST_USER', 'CHAT_SEND_USER',
        'CHAT_HISTORY_USER', 'CHAT_ENVELOPE_USER',
        'CHAT_PIN_USER', 'CHAT_LINK_USER',
        'PUSH_TOKEN_USER', 'PUSH_PREFS_USER'
    )
);

-- 5. Enable and FORCE Row-Level Security on every table created in 006, 009, 011 & 012,
--    and normalize policies to target telefam_app with NULLIF(...)::uuid guards.

-- user_nicknames
ALTER TABLE user_nicknames ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_nicknames FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS user_nicknames_isolation ON user_nicknames;
CREATE POLICY user_nicknames_isolation ON user_nicknames
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR viewer_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR viewer_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- user_reports (reporters can submit & read their own reports; backend uses service context)
ALTER TABLE user_reports ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_reports FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS user_reports_isolation ON user_reports;
CREATE POLICY user_reports_isolation ON user_reports
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR reporter_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR reporter_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- user_devices
ALTER TABLE user_devices ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_devices FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS user_devices_rls ON user_devices;
CREATE POLICY user_devices_rls ON user_devices
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- user_one_time_prekeys
ALTER TABLE user_one_time_prekeys ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_one_time_prekeys FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS user_otpk_rls ON user_one_time_prekeys;
CREATE POLICY user_otpk_rls ON user_one_time_prekeys
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- chat_conversations
ALTER TABLE chat_conversations ENABLE ROW LEVEL SECURITY;
ALTER TABLE chat_conversations FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS chat_conversations_rls ON chat_conversations;
CREATE POLICY chat_conversations_rls ON chat_conversations
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_a_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR user_b_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_a_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR user_b_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- chat_messages
ALTER TABLE chat_messages ENABLE ROW LEVEL SECURITY;
ALTER TABLE chat_messages FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS chat_messages_rls ON chat_messages;
CREATE POLICY chat_messages_rls ON chat_messages
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR sender_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR recipient_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR sender_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- chat_user_settings
ALTER TABLE chat_user_settings ENABLE ROW LEVEL SECURITY;
ALTER TABLE chat_user_settings FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS chat_user_settings_rls ON chat_user_settings;
CREATE POLICY chat_user_settings_rls ON chat_user_settings
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- chat_pin_backups
ALTER TABLE chat_pin_backups ENABLE ROW LEVEL SECURITY;
ALTER TABLE chat_pin_backups FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS chat_pin_backups_rls ON chat_pin_backups;
CREATE POLICY chat_pin_backups_rls ON chat_pin_backups
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- chat_device_link_sessions
ALTER TABLE chat_device_link_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE chat_device_link_sessions FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS chat_device_link_sessions_rls ON chat_device_link_sessions;
CREATE POLICY chat_device_link_sessions_rls ON chat_device_link_sessions
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- user_push_tokens
ALTER TABLE user_push_tokens ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_push_tokens FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS user_push_tokens_rls ON user_push_tokens;
CREATE POLICY user_push_tokens_rls ON user_push_tokens
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- user_notification_preferences
ALTER TABLE user_notification_preferences ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_notification_preferences FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS user_notification_prefs_rls ON user_notification_preferences;
CREATE POLICY user_notification_prefs_rls ON user_notification_preferences
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- media_blobs (signed GET reads execute in service context after HMAC signature verification)
ALTER TABLE media_blobs ENABLE ROW LEVEL SECURITY;
ALTER TABLE media_blobs FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS media_blobs_rls ON media_blobs;
CREATE POLICY media_blobs_rls ON media_blobs
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- 6. Restore least-privilege table & sequence grants to telefam_app across every feature table.
GRANT USAGE ON SCHEMA public TO telefam_app;

-- Existing core & social tables (idempotent reinforcement)
GRANT SELECT, INSERT, UPDATE ON users, otp_challenges, otp_rate_limits, refresh_tokens TO telefam_app;
GRANT SELECT, INSERT, DELETE ON otp_send_events TO telefam_app;
GRANT INSERT ON auth_audit_logs TO telefam_app;
GRANT SELECT, INSERT, DELETE ON user_follows, user_blocks, follow_mutation_idempotency TO telefam_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON api_rate_limits, profile_background_photos TO telefam_app;

-- Missing grants from 006_user_profiles_social_safety.sql
GRANT SELECT, INSERT, UPDATE, DELETE ON user_nicknames TO telefam_app;
GRANT SELECT, INSERT ON user_reports TO telefam_app;

-- Missing grants from 009_e2ee_chats_and_devices.sql
GRANT SELECT, INSERT, UPDATE, DELETE ON
    user_devices,
    user_one_time_prekeys,
    chat_conversations,
    chat_messages,
    chat_user_settings,
    chat_pin_backups,
    chat_device_link_sessions
TO telefam_app;

-- Missing grants from 011_push_notifications.sql
GRANT SELECT, INSERT, UPDATE, DELETE ON
    user_push_tokens,
    user_notification_preferences
TO telefam_app;

-- Grants for new persistent media_blobs table
GRANT SELECT, INSERT, DELETE ON media_blobs TO telefam_app;

-- Sequences (covers user_one_time_prekeys_id_seq, otp_send_events_id_seq, auth_audit_logs_id_seq)
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO telefam_app;
