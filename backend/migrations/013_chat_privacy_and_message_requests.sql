-- Telefam Migration 013: Chat Privacy Controls, Reciprocal Visibility & Message Requests
-- Safe and idempotent on both fresh and already-migrated PostgreSQL databases.

-- 1. User-owned chat privacy settings with strict CHECK constraints and FORCE RLS.
CREATE TABLE IF NOT EXISTS user_chat_privacy (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    read_receipts TEXT NOT NULL DEFAULT 'ANYONE' CHECK (read_receipts IN ('ANYONE', 'NO_ONE')),
    delivery_status TEXT NOT NULL DEFAULT 'ANYONE' CHECK (delivery_status IN ('ANYONE', 'NO_ONE')),
    typing_indicators TEXT NOT NULL DEFAULT 'ANYONE' CHECK (typing_indicators IN ('ANYONE', 'NO_ONE')),
    who_can_screenshot TEXT NOT NULL DEFAULT 'ANYONE' CHECK (who_can_screenshot IN ('ANYONE', 'NO_ONE')),
    who_can_share_chats TEXT NOT NULL DEFAULT 'ANYONE' CHECK (who_can_share_chats IN ('ANYONE', 'NO_ONE')),
    who_can_save_media TEXT NOT NULL DEFAULT 'ANYONE' CHECK (who_can_save_media IN ('ANYONE', 'NO_ONE')),
    who_can_copy_message TEXT NOT NULL DEFAULT 'ANYONE' CHECK (who_can_copy_message IN ('ANYONE', 'NO_ONE')),
    online_indicators TEXT NOT NULL DEFAULT 'ANYONE' CHECK (online_indicators IN ('ANYONE', 'NO_ONE')),
    last_seen TEXT NOT NULL DEFAULT 'ANYONE' CHECK (last_seen IN ('ANYONE', 'NO_ONE')),
    who_can_message TEXT NOT NULL DEFAULT 'ANYONE' CHECK (who_can_message IN ('ANYONE', 'FRIENDS', 'NOBODY')),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 2. Extend chat_conversations with message request lifecycle (existing rows backfill to ACCEPTED).
ALTER TABLE chat_conversations
    ADD COLUMN IF NOT EXISTS request_status TEXT NOT NULL DEFAULT 'ACCEPTED'
        CHECK (request_status IN ('ACCEPTED', 'PENDING', 'DECLINED'));

ALTER TABLE chat_conversations
    ADD COLUMN IF NOT EXISTS requested_by_id UUID REFERENCES users(id) ON DELETE SET NULL;

ALTER TABLE chat_conversations
    ADD COLUMN IF NOT EXISTS accepted_at TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_chat_conv_pending_a
    ON chat_conversations (user_a_id, last_message_at DESC NULLS LAST)
    WHERE request_status = 'PENDING';

CREATE INDEX IF NOT EXISTS idx_chat_conv_pending_b
    ON chat_conversations (user_b_id, last_message_at DESC NULLS LAST)
    WHERE request_status = 'PENDING';

-- 3. Track per-user delivery cursor for server-authoritative delivery ticks.
ALTER TABLE chat_user_settings
    ADD COLUMN IF NOT EXISTS last_delivered_ts TIMESTAMPTZ NOT NULL DEFAULT to_timestamp(0);

-- 4. Update rate-limit scope constraint (preserving all 42 existing scopes + 2 new scopes).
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
        'PUSH_TOKEN_USER', 'PUSH_PREFS_USER',
        'CHAT_PRIVACY_USER', 'CHAT_REQUESTS_USER'
    )
);

-- 5. Strict FORCE Row-Level Security on user_chat_privacy targeting telefam_app.
ALTER TABLE user_chat_privacy ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_chat_privacy FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS user_chat_privacy_rls ON user_chat_privacy;
CREATE POLICY user_chat_privacy_rls ON user_chat_privacy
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

-- 6. Least-privilege runtime grants for telefam_app.
GRANT SELECT, INSERT, UPDATE, DELETE ON user_chat_privacy TO telefam_app;
