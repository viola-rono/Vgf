-- Telefam Migration 015: AI Moderation Risk Scores, Confidence Levels, Reasons & Owner Appeals.
-- Safe and idempotent on both fresh and already-migrated PostgreSQL databases.

ALTER TABLE stories
    ADD COLUMN IF NOT EXISTS moderation_risk_score DOUBLE PRECISION NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS moderation_confidence_level TEXT NOT NULL DEFAULT 'LOW',
    ADD COLUMN IF NOT EXISTS moderation_reason TEXT,
    ADD COLUMN IF NOT EXISTS moderation_categories_json TEXT NOT NULL DEFAULT '[]';

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'stories_moderation_confidence_check'
    ) THEN
        ALTER TABLE stories
            ADD CONSTRAINT stories_moderation_confidence_check
            CHECK (moderation_confidence_level IN ('LOW', 'MEDIUM', 'HIGH'));
    END IF;
END $$;

ALTER TABLE story_moderation_events
    ADD COLUMN IF NOT EXISTS risk_score DOUBLE PRECISION NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS confidence_level TEXT NOT NULL DEFAULT 'LOW',
    ADD COLUMN IF NOT EXISTS reason TEXT,
    ADD COLUMN IF NOT EXISTS categories_json TEXT NOT NULL DEFAULT '[]';

CREATE TABLE IF NOT EXISTS story_moderation_appeals (
    id UUID PRIMARY KEY,
    story_id UUID NOT NULL REFERENCES stories(id) ON DELETE CASCADE,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    note TEXT NOT NULL DEFAULT '',
    status TEXT NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'UNDER_REVIEW', 'APPROVED', 'DENIED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (story_id, owner_id)
);

CREATE INDEX IF NOT EXISTS idx_story_appeals_owner_status
    ON story_moderation_appeals (owner_id, status, created_at DESC);

ALTER TABLE story_moderation_appeals ENABLE ROW LEVEL SECURITY;
ALTER TABLE story_moderation_appeals FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS story_moderation_appeals_rls ON story_moderation_appeals;
CREATE POLICY story_moderation_appeals_rls ON story_moderation_appeals
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR owner_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR owner_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

GRANT SELECT, INSERT, UPDATE, DELETE ON story_moderation_appeals TO telefam_app;
