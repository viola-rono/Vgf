-- Telefam Migration 011: E2EE Push Notification Tokens & User Preferences
-- Zero plaintext message content is ever stored or transmitted through push providers.
-- All tables enforce PostgreSQL Row-Level Security (RLS) with FORCE ROW LEVEL SECURITY.

CREATE TABLE IF NOT EXISTS user_push_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    device_id TEXT NOT NULL,
    platform TEXT NOT NULL CHECK (platform IN ('android', 'ios')),
    token TEXT NOT NULL,
    sandbox BOOLEAN NOT NULL DEFAULT FALSE,
    app_version TEXT NOT NULL DEFAULT '',
    revoked_at TIMESTAMPTZ,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, device_id)
);

CREATE INDEX IF NOT EXISTS idx_push_tokens_user_active
    ON user_push_tokens(user_id)
    WHERE revoked_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_push_tokens_token_active
    ON user_push_tokens(token)
    WHERE revoked_at IS NULL;

CREATE TABLE IF NOT EXISTS user_notification_preferences (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    muted BOOLEAN NOT NULL DEFAULT FALSE,
    show_preview BOOLEAN NOT NULL DEFAULT TRUE,
    sound_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    vibrate_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Strict Row-Level Security
ALTER TABLE user_push_tokens ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_push_tokens FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS user_push_tokens_rls ON user_push_tokens;
CREATE POLICY user_push_tokens_rls ON user_push_tokens
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id::text = current_setting('app.current_user_id', true)
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id::text = current_setting('app.current_user_id', true)
    );

ALTER TABLE user_notification_preferences ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_notification_preferences FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS user_notification_prefs_rls ON user_notification_preferences;
CREATE POLICY user_notification_prefs_rls ON user_notification_preferences
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id::text = current_setting('app.current_user_id', true)
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id::text = current_setting('app.current_user_id', true)
    );
