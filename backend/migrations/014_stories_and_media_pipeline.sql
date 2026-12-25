-- Telefam Migration 014: Stories, Custom Audiences, Background FFmpeg/HLS Jobs,
-- Per-Frame Fingerprinting, AI Provenance & Moderation Audit Logs.
-- Safe and idempotent on both fresh and already-migrated PostgreSQL databases.

CREATE TABLE IF NOT EXISTS stories (
    id UUID PRIMARY KEY,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    visibility TEXT NOT NULL DEFAULT 'PUBLIC' CHECK (visibility IN ('PUBLIC', 'FRIENDS', 'CUSTOM')),
    expires_hours INT NOT NULL DEFAULT 24 CHECK (expires_hours IN (6, 12, 24)),
    status TEXT NOT NULL DEFAULT 'UPLOADING'
        CHECK (status IN ('UPLOADING', 'UPLOADED', 'PROCESSING', 'READY', 'FAILED', 'EXPIRED', 'DELETED')),
    ai_labeled_by_owner BOOLEAN NOT NULL DEFAULT FALSE,
    ai_detected BOOLEAN NOT NULL DEFAULT FALSE,
    ai_detection_source TEXT,
    moderation_status TEXT NOT NULL DEFAULT 'PENDING'
        CHECK (moderation_status IN ('PENDING', 'PASSED', 'FLAGGED', 'REJECTED', 'SKIPPED_UNCONFIGURED')),
    location_label TEXT,
    link_url TEXT,
    link_label TEXT,
    music_track_id TEXT,
    music_title TEXT,
    music_artist TEXT,
    music_preview_url TEXT,
    music_artwork_url TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMPTZ NOT NULL,
    deleted_at TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS idx_stories_owner_active
    ON stories (owner_id, created_at DESC)
    WHERE deleted_at IS NULL;

CREATE INDEX IF NOT EXISTS idx_stories_active_feed
    ON stories (expires_at DESC, created_at DESC)
    WHERE deleted_at IS NULL AND status IN ('UPLOADED', 'PROCESSING', 'READY');

CREATE TABLE IF NOT EXISTS story_items (
    id UUID PRIMARY KEY,
    story_id UUID NOT NULL REFERENCES stories(id) ON DELETE CASCADE,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    sort_order INT NOT NULL DEFAULT 0,
    media_kind TEXT NOT NULL CHECK (media_kind IN ('PHOTO', 'VIDEO', 'TEXT')),
    mime_type TEXT,
    file_size_bytes BIGINT NOT NULL DEFAULT 0,
    natural_width INT NOT NULL DEFAULT 0,
    natural_height INT NOT NULL DEFAULT 0,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    trim_start_ms BIGINT NOT NULL DEFAULT 0,
    trim_end_ms BIGINT NOT NULL DEFAULT 0,
    original_storage_key TEXT,
    processed_media_key TEXT,
    hls_playlist_key TEXT,
    thumbnail_key TEXT,
    caption_vtt_key TEXT,
    text_body TEXT,
    text_bg_id TEXT,
    text_color_hex TEXT,
    text_font_id TEXT,
    overlays_json TEXT NOT NULL DEFAULT '[]',
    processing_state TEXT NOT NULL DEFAULT 'UPLOADING'
        CHECK (processing_state IN ('UPLOADING', 'UPLOADED', 'PROCESSING', 'READY', 'FAILED')),
    processing_error TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_story_items_story_order
    ON story_items (story_id, sort_order ASC);

CREATE TABLE IF NOT EXISTS story_custom_audience (
    story_id UUID NOT NULL REFERENCES stories(id) ON DELETE CASCADE,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    allowed_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    PRIMARY KEY (story_id, allowed_user_id)
);

CREATE INDEX IF NOT EXISTS idx_story_custom_audience_user
    ON story_custom_audience (allowed_user_id, story_id);

CREATE TABLE IF NOT EXISTS story_views (
    story_item_id UUID NOT NULL REFERENCES story_items(id) ON DELETE CASCADE,
    story_id UUID NOT NULL REFERENCES stories(id) ON DELETE CASCADE,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    viewer_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    viewed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (story_item_id, viewer_id)
);

CREATE INDEX IF NOT EXISTS idx_story_views_viewer
    ON story_views (viewer_id, viewed_at DESC);

CREATE INDEX IF NOT EXISTS idx_story_views_story_owner
    ON story_views (story_id, owner_id, viewed_at DESC);

CREATE TABLE IF NOT EXISTS story_likes (
    story_item_id UUID NOT NULL REFERENCES story_items(id) ON DELETE CASCADE,
    story_id UUID NOT NULL REFERENCES stories(id) ON DELETE CASCADE,
    owner_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    liker_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    liked_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (story_item_id, liker_id)
);

CREATE INDEX IF NOT EXISTS idx_story_likes_story_owner
    ON story_likes (story_id, owner_id, liked_at DESC);

CREATE TABLE IF NOT EXISTS story_mutes (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    muted_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, muted_user_id)
);

CREATE TABLE IF NOT EXISTS story_reports (
    id UUID PRIMARY KEY,
    story_item_id UUID NOT NULL REFERENCES story_items(id) ON DELETE CASCADE,
    story_id UUID NOT NULL REFERENCES stories(id) ON DELETE CASCADE,
    reporter_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    reason TEXT NOT NULL,
    details TEXT NOT NULL DEFAULT '',
    status TEXT NOT NULL DEFAULT 'OPEN',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS story_processing_jobs (
    id UUID PRIMARY KEY,
    idempotency_key TEXT NOT NULL UNIQUE,
    story_id UUID NOT NULL REFERENCES stories(id) ON DELETE CASCADE,
    story_item_id UUID NOT NULL REFERENCES story_items(id) ON DELETE CASCADE,
    status TEXT NOT NULL DEFAULT 'QUEUED'
        CHECK (status IN ('QUEUED', 'RUNNING', 'COMPLETED', 'FAILED', 'DEAD_LETTER')),
    stage TEXT NOT NULL DEFAULT 'VALIDATE',
    attempts INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 5,
    last_error TEXT,
    processing_duration_ms BIGINT NOT NULL DEFAULT 0,
    run_after TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    locked_by TEXT,
    locked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_story_jobs_claimable
    ON story_processing_jobs (status, run_after ASC)
    WHERE status IN ('QUEUED', 'FAILED');

CREATE TABLE IF NOT EXISTS story_media_fingerprints (
    id UUID PRIMARY KEY,
    story_item_id UUID NOT NULL REFERENCES story_items(id) ON DELETE CASCADE,
    frame_index INT NOT NULL DEFAULT 0,
    frame_ts_ms BIGINT NOT NULL DEFAULT 0,
    sha256_hex TEXT,
    dhash_hex TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_story_fingerprints_dhash
    ON story_media_fingerprints (dhash_hex);

CREATE TABLE IF NOT EXISTS story_moderation_events (
    id UUID PRIMARY KEY,
    story_item_id UUID NOT NULL REFERENCES story_items(id) ON DELETE CASCADE,
    provider TEXT NOT NULL,
    model TEXT,
    flagged BOOLEAN NOT NULL DEFAULT FALSE,
    ai_source_detected BOOLEAN NOT NULL DEFAULT FALSE,
    status TEXT NOT NULL,
    details_json TEXT NOT NULL DEFAULT '{}',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- Update rate-limit scope constraint (preserving all 44 existing scopes + 6 story scopes).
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
        'CHAT_PRIVACY_USER', 'CHAT_REQUESTS_USER',
        'STORIES_FEED_USER', 'STORIES_CREATE_USER',
        'STORIES_UPLOAD_USER', 'STORIES_ENGAGE_USER',
        'STORIES_MUSIC_USER', 'STORIES_METRICS_USER'
    )
);

-- Strict FORCE Row-Level Security on all story tables targeting telefam_app.
ALTER TABLE stories ENABLE ROW LEVEL SECURITY;
ALTER TABLE stories FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS stories_rls ON stories;
CREATE POLICY stories_rls ON stories
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR owner_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR (
            deleted_at IS NULL
            AND expires_at > NOW()
            AND status IN ('UPLOADED', 'PROCESSING', 'READY')
            AND moderation_status <> 'REJECTED'
            AND (
                visibility = 'PUBLIC'
                OR (
                    visibility = 'FRIENDS'
                    AND EXISTS (
                        SELECT 1 FROM user_follows f1
                        JOIN user_follows f2
                          ON f1.follower_id = f2.followee_id
                         AND f1.followee_id = f2.follower_id
                        WHERE f1.follower_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
                          AND f1.followee_id = stories.owner_id
                    )
                )
                OR (
                    visibility = 'CUSTOM'
                    AND EXISTS (
                        SELECT 1 FROM story_custom_audience sca
                        WHERE sca.story_id = stories.id
                          AND sca.allowed_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
                    )
                )
            )
        )
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR owner_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE story_items ENABLE ROW LEVEL SECURITY;
ALTER TABLE story_items FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS story_items_rls ON story_items;
CREATE POLICY story_items_rls ON story_items
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR owner_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR EXISTS (SELECT 1 FROM stories s WHERE s.id = story_items.story_id)
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR owner_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE story_custom_audience ENABLE ROW LEVEL SECURITY;
ALTER TABLE story_custom_audience FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS story_custom_audience_rls ON story_custom_audience;
CREATE POLICY story_custom_audience_rls ON story_custom_audience
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR owner_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR allowed_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR owner_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE story_views ENABLE ROW LEVEL SECURITY;
ALTER TABLE story_views FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS story_views_rls ON story_views;
CREATE POLICY story_views_rls ON story_views
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR owner_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR viewer_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR viewer_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE story_likes ENABLE ROW LEVEL SECURITY;
ALTER TABLE story_likes FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS story_likes_rls ON story_likes;
CREATE POLICY story_likes_rls ON story_likes
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR owner_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR liker_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR liker_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE story_mutes ENABLE ROW LEVEL SECURITY;
ALTER TABLE story_mutes FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS story_mutes_rls ON story_mutes;
CREATE POLICY story_mutes_rls ON story_mutes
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

ALTER TABLE story_reports ENABLE ROW LEVEL SECURITY;
ALTER TABLE story_reports FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS story_reports_rls ON story_reports;
CREATE POLICY story_reports_rls ON story_reports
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

ALTER TABLE story_processing_jobs ENABLE ROW LEVEL SECURITY;
ALTER TABLE story_processing_jobs FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS story_processing_jobs_rls ON story_processing_jobs;
CREATE POLICY story_processing_jobs_rls ON story_processing_jobs
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR EXISTS (
            SELECT 1 FROM stories s
            WHERE s.id = story_processing_jobs.story_id
              AND s.owner_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        )
    )
    WITH CHECK (current_setting('app.auth_service', true) = 'true');

ALTER TABLE story_media_fingerprints ENABLE ROW LEVEL SECURITY;
ALTER TABLE story_media_fingerprints FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS story_media_fingerprints_rls ON story_media_fingerprints;
CREATE POLICY story_media_fingerprints_rls ON story_media_fingerprints
    FOR ALL
    TO telefam_app
    USING (current_setting('app.auth_service', true) = 'true')
    WITH CHECK (current_setting('app.auth_service', true) = 'true');

ALTER TABLE story_moderation_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE story_moderation_events FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS story_moderation_events_rls ON story_moderation_events;
CREATE POLICY story_moderation_events_rls ON story_moderation_events
    FOR ALL
    TO telefam_app
    USING (current_setting('app.auth_service', true) = 'true')
    WITH CHECK (current_setting('app.auth_service', true) = 'true');

-- Least-privilege runtime grants for telefam_app.
GRANT SELECT, INSERT, UPDATE, DELETE ON
    stories,
    story_items,
    story_custom_audience,
    story_views,
    story_likes,
    story_mutes,
    story_reports,
    story_processing_jobs,
    story_media_fingerprints,
    story_moderation_events
TO telefam_app;
