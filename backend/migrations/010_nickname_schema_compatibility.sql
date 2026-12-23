-- Align the legacy nickname table with the current Vgf backend contract.
-- Existing nickname rows are preserved while column names are normalized.

DO $$
BEGIN
    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'user_nicknames'
          AND column_name = 'viewer_user_id'
    ) AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'user_nicknames'
          AND column_name = 'viewer_id'
    ) THEN
        ALTER TABLE user_nicknames RENAME COLUMN viewer_user_id TO viewer_id;
    END IF;

    IF EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'user_nicknames'
          AND column_name = 'target_user_id'
    ) AND NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'user_nicknames'
          AND column_name = 'target_id'
    ) THEN
        ALTER TABLE user_nicknames RENAME COLUMN target_user_id TO target_id;
    END IF;
END $$;

CREATE INDEX IF NOT EXISTS idx_user_nicknames_target
    ON user_nicknames (target_id);

ALTER TABLE user_nicknames ENABLE ROW LEVEL SECURITY;
ALTER TABLE user_nicknames FORCE ROW LEVEL SECURITY;

DROP POLICY IF EXISTS user_nicknames_viewer_only ON user_nicknames;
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
