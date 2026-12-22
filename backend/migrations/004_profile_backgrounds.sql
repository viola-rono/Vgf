-- Telefam Owner Profile Backgrounds & Server-Authoritative Badge Verification
-- Enforces strict PostgreSQL FORCE ROW LEVEL SECURITY and least-privilege grants.

-- 1. Distinct server-authoritative verified badge flag (never writable via client APIs)
ALTER TABLE users
    ADD COLUMN IF NOT EXISTS is_badge_verified BOOLEAN NOT NULL DEFAULT FALSE;

-- 2. Owner profile background photos (max 5 per user enforced atomically in transaction)
CREATE TABLE IF NOT EXISTS profile_background_photos (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    image_key TEXT NOT NULL UNIQUE CHECK (
        image_key ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.jpg$'
    ),
    sort_order SMALLINT NOT NULL CHECK (sort_order BETWEEN 0 AND 4),
    width INTEGER NOT NULL CHECK (width BETWEEN 1 AND 1280),
    height INTEGER NOT NULL CHECK (height BETWEEN 1 AND 720),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_profile_backgrounds_user_sort
    ON profile_background_photos (user_id, sort_order ASC);

-- Trigger defense-in-depth enforcing <= 5 photos per user even outside app code
CREATE OR REPLACE FUNCTION enforce_max_profile_backgrounds()
RETURNS TRIGGER AS $$
BEGIN
    IF (SELECT COUNT(*) FROM profile_background_photos WHERE user_id = NEW.user_id) >= 5 THEN
        RAISE EXCEPTION 'MAX_BACKGROUNDS_EXCEEDED' USING ERRCODE = 'check_violation';
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_max_profile_backgrounds ON profile_background_photos;
CREATE TRIGGER trg_max_profile_backgrounds
    BEFORE INSERT ON profile_background_photos
    FOR EACH ROW
    EXECUTE FUNCTION enforce_max_profile_backgrounds();

-- 3. Extend API rate limit scopes for profile refresh & background photo mutations
ALTER TABLE api_rate_limits DROP CONSTRAINT IF EXISTS api_rate_limits_scope_check;
ALTER TABLE api_rate_limits ADD CONSTRAINT api_rate_limits_scope_check CHECK (
    scope IN (
        'CONTACTS_LIST_USER', 'CONTACTS_LIST_IP',
        'CONTACTS_SEARCH_USER', 'CONTACTS_SEARCH_IP',
        'FOLLOW_MUTATION_USER', 'FOLLOW_MUTATION_IP',
        'SIGNALS_UPDATE_USER',
        'PROFILE_REFRESH_USER',
        'PROFILE_BG_UPLOAD_USER', 'PROFILE_BG_UPLOAD_IP',
        'PROFILE_BG_MUTATE_USER'
    )
);

-- 4. Enable and FORCE Row-Level Security on profile_background_photos
ALTER TABLE profile_background_photos ENABLE ROW LEVEL SECURITY;
ALTER TABLE profile_background_photos FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS profile_backgrounds_select_policy ON profile_background_photos;
CREATE POLICY profile_backgrounds_select_policy ON profile_background_photos
    FOR SELECT
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

DROP POLICY IF EXISTS profile_backgrounds_insert_policy ON profile_background_photos;
CREATE POLICY profile_backgrounds_insert_policy ON profile_background_photos
    FOR INSERT
    TO telefam_app
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

DROP POLICY IF EXISTS profile_backgrounds_update_policy ON profile_background_photos;
CREATE POLICY profile_backgrounds_update_policy ON profile_background_photos
    FOR UPDATE
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

DROP POLICY IF EXISTS profile_backgrounds_delete_policy ON profile_background_photos;
CREATE POLICY profile_backgrounds_delete_policy ON profile_background_photos
    FOR DELETE
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

GRANT SELECT, INSERT, UPDATE, DELETE ON profile_background_photos TO telefam_app;
