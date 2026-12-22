-- Telefam Profile Setup Migration
-- Preserves strict FORCE ROW LEVEL SECURITY and least-privilege telefam_app role.

ALTER TABLE users
    ADD COLUMN IF NOT EXISTS display_name TEXT,
    ADD COLUMN IF NOT EXISTS username TEXT,
    ADD COLUMN IF NOT EXISTS date_of_birth DATE,
    ADD COLUMN IF NOT EXISTS gender TEXT,
    ADD COLUMN IF NOT EXISTS bio TEXT,
    ADD COLUMN IF NOT EXISTS avatar_key TEXT,
    ADD COLUMN IF NOT EXISTS profile_completed BOOLEAN NOT NULL DEFAULT FALSE;

-- Enforce allowlisted constraints at the database layer
DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_users_display_name_len'
    ) THEN
        ALTER TABLE users
            ADD CONSTRAINT chk_users_display_name_len
            CHECK (display_name IS NULL OR char_length(display_name) BETWEEN 2 AND 50);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_users_username_format'
    ) THEN
        ALTER TABLE users
            ADD CONSTRAINT chk_users_username_format
            CHECK (
                username IS NULL
                OR (
                    char_length(username) BETWEEN 3 AND 24
                    AND username ~ '^[a-z0-9._]+$'
                )
            );
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_users_gender_allowlist'
    ) THEN
        ALTER TABLE users
            ADD CONSTRAINT chk_users_gender_allowlist
            CHECK (
                gender IS NULL
                OR gender IN ('male', 'female', 'non_binary', 'prefer_not_to_say')
            );
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_users_bio_len'
    ) THEN
        ALTER TABLE users
            ADD CONSTRAINT chk_users_bio_len
            CHECK (bio IS NULL OR char_length(bio) <= 160);
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'chk_users_avatar_key_format'
    ) THEN
        ALTER TABLE users
            ADD CONSTRAINT chk_users_avatar_key_format
            CHECK (
                avatar_key IS NULL
                OR avatar_key ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}\.jpg$'
            );
    END IF;
END
$$;

-- Case-insensitive uniqueness guarantee for usernames
CREATE UNIQUE INDEX IF NOT EXISTS idx_users_username_lower
    ON users (LOWER(username))
    WHERE username IS NOT NULL;
