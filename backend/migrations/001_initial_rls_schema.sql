-- Telefam Auth Schema with Strict PostgreSQL Row-Level Security (RLS)
-- Execute with a migration role before starting the Ktor runtime service.

CREATE EXTENSION IF NOT EXISTS pgcrypto;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'telefam_app') THEN
        CREATE ROLE telefam_app NOINHERIT LOGIN NOBYPASSRLS;
    END IF;
END
$$;

CREATE TABLE IF NOT EXISTS users (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    phone_e164_hash TEXT UNIQUE,
    phone_e164_encrypted BYTEA,
    phone_masked TEXT,
    google_subject_hash TEXT UNIQUE,
    apple_subject_hash TEXT UNIQUE,
    email_masked TEXT,
    auth_provider TEXT NOT NULL CHECK (auth_provider IN ('phone', 'google', 'apple')),
    is_verified BOOLEAN NOT NULL DEFAULT TRUE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS otp_challenges (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    phone_hash TEXT NOT NULL,
    device_hash TEXT NOT NULL,
    ip_hash TEXT NOT NULL,
    code_hmac TEXT NOT NULL,
    salt_hex TEXT NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0 AND attempts <= 10),
    max_attempts INTEGER NOT NULL DEFAULT 5,
    idempotency_key TEXT UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_otp_challenges_phone_active
    ON otp_challenges (phone_hash, created_at DESC)
    WHERE consumed_at IS NULL;

CREATE TABLE IF NOT EXISTS otp_rate_limits (
    scope TEXT NOT NULL CHECK (scope IN ('DEVICE', 'IP', 'PHONE')),
    key_hash TEXT NOT NULL,
    window_started_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    send_count INTEGER NOT NULL DEFAULT 0 CHECK (send_count >= 0),
    PRIMARY KEY (scope, key_hash)
);

CREATE TABLE IF NOT EXISTS otp_send_events (
    id BIGSERIAL PRIMARY KEY,
    scope TEXT NOT NULL CHECK (scope IN ('DEVICE', 'IP', 'PHONE')),
    key_hash TEXT NOT NULL,
    sent_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_otp_send_events_lookup
    ON otp_send_events (scope, key_hash, sent_at DESC);

CREATE TABLE IF NOT EXISTS refresh_tokens (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    family_id UUID NOT NULL,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_sha256 TEXT NOT NULL UNIQUE,
    device_hash TEXT NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    replaced_by_id UUID REFERENCES refresh_tokens(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_refresh_tokens_family
    ON refresh_tokens (family_id);

CREATE INDEX IF NOT EXISTS idx_refresh_tokens_user
    ON refresh_tokens (user_id);

CREATE TABLE IF NOT EXISTS auth_audit_logs (
    id BIGSERIAL PRIMARY KEY,
    event_type TEXT NOT NULL,
    outcome TEXT NOT NULL,
    request_id TEXT NOT NULL,
    actor_user_id UUID,
    ip_hash TEXT,
    device_hash TEXT,
    details_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_auth_audit_logs_time
    ON auth_audit_logs (created_at DESC);

-- Enable and FORCE Row-Level Security on every table
ALTER TABLE users ENABLE ROW LEVEL SECURITY;
ALTER TABLE users FORCE ROW LEVEL SECURITY;

ALTER TABLE otp_challenges ENABLE ROW LEVEL SECURITY;
ALTER TABLE otp_challenges FORCE ROW LEVEL SECURITY;

ALTER TABLE otp_rate_limits ENABLE ROW LEVEL SECURITY;
ALTER TABLE otp_rate_limits FORCE ROW LEVEL SECURITY;

ALTER TABLE otp_send_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE otp_send_events FORCE ROW LEVEL SECURITY;

ALTER TABLE refresh_tokens ENABLE ROW LEVEL SECURITY;
ALTER TABLE refresh_tokens FORCE ROW LEVEL SECURITY;

ALTER TABLE auth_audit_logs ENABLE ROW LEVEL SECURITY;
ALTER TABLE auth_audit_logs FORCE ROW LEVEL SECURITY;

-- Users policy: callers only ever read/update their own row, or controlled auth transaction
DROP POLICY IF EXISTS users_self_isolation ON users;
CREATE POLICY users_self_isolation ON users
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- Refresh tokens: strict user isolation or auth service transaction
DROP POLICY IF EXISTS refresh_tokens_isolation ON refresh_tokens;
CREATE POLICY refresh_tokens_isolation ON refresh_tokens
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

-- Internal auth tables: locked completely unless inside explicit server auth context
DROP POLICY IF EXISTS otp_challenges_service_only ON otp_challenges;
CREATE POLICY otp_challenges_service_only ON otp_challenges
    FOR ALL
    TO telefam_app
    USING (current_setting('app.auth_service', true) = 'true')
    WITH CHECK (current_setting('app.auth_service', true) = 'true');

DROP POLICY IF EXISTS otp_rate_limits_service_only ON otp_rate_limits;
CREATE POLICY otp_rate_limits_service_only ON otp_rate_limits
    FOR ALL
    TO telefam_app
    USING (current_setting('app.auth_service', true) = 'true')
    WITH CHECK (current_setting('app.auth_service', true) = 'true');

DROP POLICY IF EXISTS otp_send_events_service_only ON otp_send_events;
CREATE POLICY otp_send_events_service_only ON otp_send_events
    FOR ALL
    TO telefam_app
    USING (current_setting('app.auth_service', true) = 'true')
    WITH CHECK (current_setting('app.auth_service', true) = 'true');

-- Append-only audit log: service may INSERT only (no UPDATE/DELETE)
DROP POLICY IF EXISTS auth_audit_logs_insert_only ON auth_audit_logs;
CREATE POLICY auth_audit_logs_insert_only ON auth_audit_logs
    FOR INSERT
    TO telefam_app
    WITH CHECK (current_setting('app.auth_service', true) = 'true');

GRANT USAGE ON SCHEMA public TO telefam_app;
GRANT SELECT, INSERT, UPDATE ON users, otp_challenges, otp_rate_limits, refresh_tokens TO telefam_app;
GRANT SELECT, INSERT, DELETE ON otp_send_events TO telefam_app;
GRANT INSERT ON auth_audit_logs TO telefam_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO telefam_app;
