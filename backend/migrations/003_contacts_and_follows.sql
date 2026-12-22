-- Telefam Contacts, Follows, Discovery Signals & API Rate Limiting Schema
-- Enforces strict PostgreSQL FORCE ROW LEVEL SECURITY and least-privilege access.

-- 1. Coarse, non-PII discovery signals on users (never exposed raw to other users)
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS country_iso TEXT,
    ADD COLUMN IF NOT EXISTS timezone_id TEXT,
    ADD COLUMN IF NOT EXISTS language_tag TEXT,
    ADD COLUMN IF NOT EXISTS last_active_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_users_country_iso_format') THEN
        ALTER TABLE users
            ADD CONSTRAINT chk_users_country_iso_format
            CHECK (country_iso IS NULL OR country_iso ~ '^[A-Z]{2}$');
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_users_timezone_len') THEN
        ALTER TABLE users
            ADD CONSTRAINT chk_users_timezone_len
            CHECK (timezone_id IS NULL OR (char_length(timezone_id) BETWEEN 2 AND 64 AND timezone_id ~ '^[A-Za-z0-9_/+.-]+$'));
    END IF;

    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'chk_users_language_format') THEN
        ALTER TABLE users
            ADD CONSTRAINT chk_users_language_format
            CHECK (language_tag IS NULL OR language_tag ~ '^[a-z]{2,3}(-[A-Za-z0-9]{2,8})?$');
    END IF;
END
$$;

CREATE INDEX IF NOT EXISTS idx_users_discoverable
    ON users (country_iso, timezone_id, last_active_at DESC)
    WHERE is_active = TRUE AND profile_completed = TRUE AND username IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_users_display_name_lower
    ON users (LOWER(display_name))
    WHERE is_active = TRUE AND profile_completed = TRUE AND username IS NOT NULL;

-- 2. Social follow graph (strict self-follow prohibition)
CREATE TABLE IF NOT EXISTS user_follows (
    follower_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    followee_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (follower_id, followee_id),
    CONSTRAINT chk_user_follows_not_self CHECK (follower_id <> followee_id)
);

CREATE INDEX IF NOT EXISTS idx_user_follows_followee
    ON user_follows (followee_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_user_follows_follower
    ON user_follows (follower_id, created_at DESC);

-- 3. Block list (defense-in-depth: blocked users never appear in Contacts or follow)
CREATE TABLE IF NOT EXISTS user_blocks (
    blocker_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    blocked_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (blocker_id, blocked_id),
    CONSTRAINT chk_user_blocks_not_self CHECK (blocker_id <> blocked_id)
);

CREATE INDEX IF NOT EXISTS idx_user_blocks_blocked
    ON user_blocks (blocked_id);

-- 4. Idempotency log for offline-queued follow/unfollow retries
CREATE TABLE IF NOT EXISTS follow_mutation_idempotency (
    actor_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    idempotency_key TEXT NOT NULL CHECK (char_length(idempotency_key) BETWEEN 8 AND 128),
    target_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    action TEXT NOT NULL CHECK (action IN ('FOLLOW', 'UNFOLLOW')),
    resulting_relationship TEXT NOT NULL CHECK (resulting_relationship IN ('NONE', 'FOLLOWING', 'FOLLOW_BACK', 'FRIENDS')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (actor_user_id, idempotency_key)
);

CREATE INDEX IF NOT EXISTS idx_follow_idempotency_created
    ON follow_mutation_idempotency (created_at);

-- 5. Distributed atomic fixed-window API rate limits across Ktor instances
CREATE TABLE IF NOT EXISTS api_rate_limits (
    scope TEXT NOT NULL CHECK (scope IN (
        'CONTACTS_LIST_USER', 'CONTACTS_LIST_IP',
        'CONTACTS_SEARCH_USER', 'CONTACTS_SEARCH_IP',
        'FOLLOW_MUTATION_USER', 'FOLLOW_MUTATION_IP',
        'SIGNALS_UPDATE_USER'
    )),
    key_hash TEXT NOT NULL,
    bucket_start TIMESTAMPTZ NOT NULL,
    request_count INTEGER NOT NULL DEFAULT 0 CHECK (request_count >= 0),
    PRIMARY KEY (scope, key_hash, bucket_start)
);

CREATE INDEX IF NOT EXISTS idx_api_rate_limits_bucket
    ON api_rate_limits (bucket_start);

-- Enable and FORCE Row-Level Security on every new table
ALTER TABLE user_follows ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_follows FORCE ROW LEVEL SECURITY;

ALTER TABLE user_blocks ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_blocks FORCE ROW LEVEL SECURITY;

ALTER TABLE follow_mutation_idempotency ENABLE ROW LEVEL SECURITY;
ALTER TABLE follow_mutation_idempotency FORCE ROW LEVEL SECURITY;

ALTER TABLE api_rate_limits ENABLE ROW LEVEL SECURITY;
ALTER TABLE api_rate_limits FORCE ROW LEVEL SECURITY;

-- user_follows: actors may read edges involving themselves, and insert/delete only their own follower_id
DROP POLICY IF EXISTS user_follows_select_policy ON user_follows;
CREATE POLICY user_follows_select_policy ON user_follows
    FOR SELECT
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR follower_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR followee_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

DROP POLICY IF EXISTS user_follows_insert_policy ON user_follows;
CREATE POLICY user_follows_insert_policy ON user_follows
    FOR INSERT
    TO telefam_app
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR follower_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

DROP POLICY IF EXISTS user_follows_delete_policy ON user_follows;
CREATE POLICY user_follows_delete_policy ON user_follows
    FOR DELETE
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR follower_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- user_blocks: actors only see or mutate their own blocks (or controlled server query)
DROP POLICY IF EXISTS user_blocks_policy ON user_blocks;
CREATE POLICY user_blocks_policy ON user_blocks
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR blocker_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR blocker_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- follow_mutation_idempotency: strict actor ownership
DROP POLICY IF EXISTS follow_idempotency_policy ON follow_mutation_idempotency;
CREATE POLICY follow_idempotency_policy ON follow_mutation_idempotency
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR actor_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR actor_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- api_rate_limits: service-context only
DROP POLICY IF EXISTS api_rate_limits_service_only ON api_rate_limits;
CREATE POLICY api_rate_limits_service_only ON api_rate_limits
    FOR ALL
    TO telefam_app
    USING (current_setting('app.auth_service', true) = 'true')
    WITH CHECK (current_setting('app.auth_service', true) = 'true');

GRANT SELECT, INSERT, DELETE ON user_follows, user_blocks TO telefam_app;
GRANT SELECT, INSERT, DELETE ON follow_mutation_idempotency TO telefam_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON api_rate_limits TO telefam_app;
