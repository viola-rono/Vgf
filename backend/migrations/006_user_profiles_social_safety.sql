-- Telefam Public User Profiles, Private Nicknames, Safety Reporting & Realtime SSE
-- Preserves FORCE ROW LEVEL SECURITY and extends server-side rate-limit scopes.

CREATE TABLE IF NOT EXISTS user_nicknames (
    viewer_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    target_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    nickname TEXT NOT NULL CHECK (char_length(nickname) BETWEEN 1 AND 40),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (viewer_id, target_id),
    CONSTRAINT user_nicknames_no_self CHECK (viewer_id <> target_id)
);

CREATE INDEX IF NOT EXISTS idx_user_nicknames_target
    ON user_nicknames (target_id);

ALTER TABLE user_nicknames ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_nicknames FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS user_nicknames_isolation ON user_nicknames;
CREATE POLICY user_nicknames_isolation ON user_nicknames
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR viewer_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR viewer_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

CREATE TABLE IF NOT EXISTS user_reports (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    reporter_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    target_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    reason_code TEXT NOT NULL CHECK (
        reason_code IN (
            'IMPERSONATION',
            'HARASSMENT',
            'SPAM',
            'INAPPROPRIATE_CONTENT',
            'SCAM',
            'OTHER'
        )
    ),
    impersonated_username TEXT NULL CHECK (
        impersonated_username IS NULL
        OR char_length(impersonated_username) BETWEEN 3 AND 24
    ),
    impersonated_user_id UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    details TEXT NOT NULL DEFAULT '' CHECK (char_length(details) <= 500),
    idempotency_key TEXT NOT NULL CHECK (char_length(idempotency_key) BETWEEN 8 AND 128),
    status TEXT NOT NULL DEFAULT 'PENDING' CHECK (
        status IN ('PENDING', 'REVIEWING', 'RESOLVED', 'DISMISSED')
    ),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (reporter_id, idempotency_key),
    CONSTRAINT user_reports_no_self CHECK (reporter_id <> target_id)
);

CREATE INDEX IF NOT EXISTS idx_user_reports_target_created
    ON user_reports (target_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_user_reports_status_created
    ON user_reports (status, created_at DESC);

ALTER TABLE user_reports ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_reports FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS user_reports_isolation ON user_reports;
CREATE POLICY user_reports_isolation ON user_reports
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR reporter_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR reporter_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- Preserve all existing rate-limit scopes from 005_security_hardening.sql and add new scopes.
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
        'EVENTS_STREAM_USER'
    )
);
