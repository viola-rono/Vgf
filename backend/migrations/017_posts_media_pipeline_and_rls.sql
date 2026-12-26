-- Telefam Posts, Resumable Chunked Uploads, Reusable Extracted Audio,
-- Per-Frame Fingerprinting, Duplicate Attribution/Appeals, Topics, Mentions,
-- Internal Moderation Audit & Strict FORCE Row-Level Security.

-- 1. Reusable extracted & curated audio library (searchable for future posts).
CREATE TABLE IF NOT EXISTS post_audio_tracks (
    id UUID PRIMARY KEY,
    owner_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    source_post_id UUID NULL,
    title VARCHAR(120) NOT NULL,
    artist VARCHAR(120) NOT NULL,
    storage_key VARCHAR(260) NULL,
    preview_url VARCHAR(1000) NULL,
    artwork_url VARCHAR(1000) NULL,
    duration_ms BIGINT NOT NULL DEFAULT 0 CHECK (duration_ms >= 0),
    is_original_sound BOOLEAN NOT NULL DEFAULT TRUE,
    usage_count BIGINT NOT NULL DEFAULT 0 CHECK (usage_count >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_post_audio_tracks_search
    ON post_audio_tracks (usage_count DESC, created_at DESC);

-- 2. Resumable chunked upload sessions (up to 200 MB per media file).
CREATE TABLE IF NOT EXISTS post_upload_sessions (
    id UUID PRIMARY KEY,
    owner_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    media_kind VARCHAR(16) NOT NULL CHECK (media_kind IN ('PHOTO', 'VIDEO', 'THUMBNAIL')),
    mime_type VARCHAR(64) NOT NULL,
    total_size_bytes BIGINT NOT NULL CHECK (total_size_bytes > 0 AND total_size_bytes <= 209715200),
    chunk_size_bytes INT NOT NULL CHECK (chunk_size_bytes >= 65536 AND chunk_size_bytes <= 8388608),
    total_chunks INT NOT NULL CHECK (total_chunks >= 1 AND total_chunks <= 1024),
    expected_sha256 CHAR(64) NULL,
    storage_key VARCHAR(260) NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'UPLOADING'
        CHECK (status IN ('UPLOADING', 'COMPLETED', 'EXPIRED', 'ABORTED')),
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at TIMESTAMPTZ NULL
);

CREATE INDEX IF NOT EXISTS idx_post_upload_sessions_owner
    ON post_upload_sessions (owner_user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS post_upload_chunks (
    upload_id UUID NOT NULL REFERENCES post_upload_sessions(id) ON DELETE CASCADE,
    chunk_index INT NOT NULL CHECK (chunk_index >= 0),
    size_bytes INT NOT NULL CHECK (size_bytes > 0),
    sha256_hex CHAR(64) NOT NULL,
    temp_key VARCHAR(260) NOT NULL,
    uploaded_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (upload_id, chunk_index)
);

-- 3. Core posts table (internal moderation_state is never exposed to clients).
CREATE TABLE IF NOT EXISTS posts (
    id UUID PRIMARY KEY,
    owner_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    post_kind VARCHAR(16) NOT NULL CHECK (post_kind IN ('TEXT', 'PHOTO', 'VIDEO')),
    caption TEXT NOT NULL DEFAULT '',
    background_id VARCHAR(40) NULL,
    font_id VARCHAR(40) NOT NULL DEFAULT 'inter',
    visibility VARCHAR(20) NOT NULL DEFAULT 'PUBLIC'
        CHECK (visibility IN ('PUBLIC', 'FRIENDS', 'PRIVATE', 'SUBSCRIBERS')),
    allow_comments BOOLEAN NOT NULL DEFAULT TRUE,
    comment_audience VARCHAR(20) NOT NULL DEFAULT 'EVERYONE'
        CHECK (comment_audience IN ('EVERYONE', 'FRIENDS', 'SUBSCRIBERS', 'NONE')),
    allow_downloads BOOLEAN NOT NULL DEFAULT TRUE,
    ai_labeled_by_owner BOOLEAN NOT NULL DEFAULT FALSE,
    ai_detected BOOLEAN NOT NULL DEFAULT FALSE,
    ai_detection_source VARCHAR(120) NULL,
    music_track_id VARCHAR(120) NULL,
    music_title VARCHAR(120) NULL,
    music_artist VARCHAR(120) NULL,
    music_preview_url VARCHAR(1000) NULL,
    music_artwork_url VARCHAR(1000) NULL,
    music_source VARCHAR(24) NULL CHECK (music_source IS NULL OR music_source IN ('TELEFAM_AUDIO', 'API_CATALOG')),
    publish_state VARCHAR(28) NOT NULL DEFAULT 'PROCESSING'
        CHECK (publish_state IN ('PROCESSING', 'PUBLISHED', 'DUPLICATE_REVIEW', 'REMOVED')),
    moderation_state VARCHAR(28) NOT NULL DEFAULT 'PENDING'
        CHECK (moderation_state IN ('PENDING', 'PASSED', 'FLAGGED', 'REJECTED', 'PENDING_REVIEW')),
    moderation_attempts INT NOT NULL DEFAULT 0,
    attributed_to_post_id UUID NULL REFERENCES posts(id) ON DELETE SET NULL,
    attributed_to_user_id UUID NULL REFERENCES users(id) ON DELETE SET NULL,
    processing_stage VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    processing_progress INT NOT NULL DEFAULT 0 CHECK (processing_progress BETWEEN 0 AND 100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    deleted_at TIMESTAMPTZ NULL
);

CREATE INDEX IF NOT EXISTS idx_posts_owner_created
    ON posts (owner_user_id, created_at DESC) WHERE deleted_at IS NULL;
CREATE INDEX IF NOT EXISTS idx_posts_visibility_published
    ON posts (visibility, created_at DESC)
    WHERE deleted_at IS NULL AND publish_state = 'PUBLISHED';

-- 4. Post media items (up to 20 photos or 1 video per post).
CREATE TABLE IF NOT EXISTS post_media (
    id UUID PRIMARY KEY,
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    owner_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    sort_order INT NOT NULL DEFAULT 0 CHECK (sort_order BETWEEN 0 AND 19),
    media_kind VARCHAR(16) NOT NULL CHECK (media_kind IN ('PHOTO', 'VIDEO')),
    mime_type VARCHAR(64) NULL,
    file_size_bytes BIGINT NOT NULL DEFAULT 0,
    natural_width INT NOT NULL DEFAULT 0,
    natural_height INT NOT NULL DEFAULT 0,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    trim_start_ms BIGINT NOT NULL DEFAULT 0,
    trim_end_ms BIGINT NOT NULL DEFAULT 0,
    auto_trimmed BOOLEAN NOT NULL DEFAULT FALSE,
    original_storage_key VARCHAR(260) NULL,
    processed_media_key VARCHAR(260) NULL,
    hls_playlist_key VARCHAR(260) NULL,
    qualities_json TEXT NOT NULL DEFAULT '[]',
    thumbnail_key VARCHAR(260) NULL,
    manual_thumbnail_key VARCHAR(260) NULL,
    cover_frame_ms BIGINT NOT NULL DEFAULT 0,
    extracted_audio_track_id UUID NULL REFERENCES post_audio_tracks(id) ON DELETE SET NULL,
    caption_vtt_key VARCHAR(260) NULL,
    transcript_text TEXT NOT NULL DEFAULT '',
    sha256_hex CHAR(64) NULL,
    processing_state VARCHAR(24) NOT NULL DEFAULT 'QUEUED',
    processing_error VARCHAR(240) NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_post_media_post_order
    ON post_media (post_id, sort_order ASC);
CREATE INDEX IF NOT EXISTS idx_post_media_sha256
    ON post_media (sha256_hex) WHERE sha256_hex IS NOT NULL;

-- 5. Per-frame & photo perceptual fingerprints (64-bit dHash + exact SHA-256).
CREATE TABLE IF NOT EXISTS post_media_fingerprints (
    id UUID PRIMARY KEY,
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    post_media_id UUID NOT NULL REFERENCES post_media(id) ON DELETE CASCADE,
    owner_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    frame_index INT NOT NULL CHECK (frame_index >= 0),
    frame_ts_ms BIGINT NOT NULL DEFAULT 0,
    sha256_hex CHAR(64) NULL,
    dhash_hex CHAR(16) NOT NULL,
    dhash_bits BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_post_fp_dhash_bits
    ON post_media_fingerprints (dhash_bits);
CREATE INDEX IF NOT EXISTS idx_post_fp_sha256
    ON post_media_fingerprints (sha256_hex) WHERE sha256_hex IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_post_fp_post
    ON post_media_fingerprints (post_id);

-- 6. Duplicate fingerprint matches & dispute appeals.
CREATE TABLE IF NOT EXISTS post_duplicate_matches (
    id UUID PRIMARY KEY,
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    original_post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    original_owner_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    match_type VARCHAR(16) NOT NULL CHECK (match_type IN ('EXACT', 'SIMILAR')),
    matched_frames INT NOT NULL DEFAULT 1,
    similarity_ratio DOUBLE PRECISION NOT NULL DEFAULT 1.0,
    resolution VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (resolution IN ('PENDING', 'REMOVED', 'APPEALED', 'POST_ANYWAY')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    resolved_at TIMESTAMPTZ NULL
);

CREATE INDEX IF NOT EXISTS idx_post_dup_matches_post
    ON post_duplicate_matches (post_id, created_at DESC);

CREATE TABLE IF NOT EXISTS post_duplicate_appeals (
    id UUID PRIMARY KEY,
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    match_id UUID NOT NULL REFERENCES post_duplicate_matches(id) ON DELETE CASCADE,
    appellant_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    reason TEXT NOT NULL DEFAULT '',
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 7. Extracted topics, hashtags, and @mentions for recommendation & discovery.
CREATE TABLE IF NOT EXISTS post_topics (
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    topic VARCHAR(48) NOT NULL,
    source VARCHAR(20) NOT NULL CHECK (source IN ('HASHTAG', 'CAPTION', 'TRANSCRIPT', 'AUDIO')),
    weight DOUBLE PRECISION NOT NULL DEFAULT 1.0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (post_id, topic)
);

CREATE INDEX IF NOT EXISTS idx_post_topics_topic
    ON post_topics (topic, created_at DESC);

CREATE TABLE IF NOT EXISTS post_mentions (
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    mentioned_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (post_id, mentioned_user_id)
);

CREATE INDEX IF NOT EXISTS idx_post_mentions_user
    ON post_mentions (mentioned_user_id, created_at DESC);

-- 8. Durable sandboxed background job queue (FOR UPDATE SKIP LOCKED).
CREATE TABLE IF NOT EXISTS post_processing_jobs (
    id UUID PRIMARY KEY,
    idempotency_key VARCHAR(96) NOT NULL UNIQUE,
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    status VARCHAR(20) NOT NULL DEFAULT 'QUEUED'
        CHECK (status IN ('QUEUED', 'RUNNING', 'COMPLETED', 'FAILED', 'DEAD_LETTER')),
    stage VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    attempts INT NOT NULL DEFAULT 0,
    max_attempts INT NOT NULL DEFAULT 3,
    worker_id VARCHAR(48) NULL,
    next_run_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_error TEXT NULL,
    processing_duration_ms BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_post_jobs_claim
    ON post_processing_jobs (status, next_run_at ASC)
    WHERE status = 'QUEUED';

-- 9. Internal-only moderation audit table (NEVER exposed to clients).
CREATE TABLE IF NOT EXISTS post_moderation_events (
    id UUID PRIMARY KEY,
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    provider VARCHAR(48) NOT NULL,
    model VARCHAR(64) NULL,
    flagged BOOLEAN NOT NULL DEFAULT FALSE,
    ai_source_detected BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(32) NOT NULL,
    categories_json TEXT NOT NULL DEFAULT '[]',
    profanity_hits_json TEXT NOT NULL DEFAULT '[]',
    details_json TEXT NOT NULL DEFAULT '{}',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_post_mod_events_post
    ON post_moderation_events (post_id, created_at DESC);

-- 10. Extend rate-limit scope constraint preserving all 52 existing scopes + 5 new post scopes.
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
        'STORIES_MUSIC_USER', 'STORIES_METRICS_USER',
        'CHAT_ACTION_USER', 'CHAT_FORWARD_USER',
        'POST_UPLOAD_USER', 'POST_CREATE_USER',
        'POST_AUDIO_SEARCH_USER', 'POST_MENTIONS_USER',
        'POST_DUPLICATE_USER'
    )
);

-- 11. Strict FORCE Row-Level Security on ALL new tables targeting telefam_app.
ALTER TABLE post_audio_tracks ENABLE ROW LEVEL SECURITY;
ALTER TABLE post_audio_tracks FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS post_audio_tracks_rls ON post_audio_tracks;
CREATE POLICY post_audio_tracks_rls ON post_audio_tracks
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR true
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE post_upload_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE post_upload_sessions FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS post_upload_sessions_rls ON post_upload_sessions;
CREATE POLICY post_upload_sessions_rls ON post_upload_sessions
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE post_upload_chunks ENABLE ROW LEVEL SECURITY;
ALTER TABLE post_upload_chunks FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS post_upload_chunks_rls ON post_upload_chunks;
CREATE POLICY post_upload_chunks_rls ON post_upload_chunks
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR EXISTS (
            SELECT 1 FROM post_upload_sessions s
            WHERE s.id = post_upload_chunks.upload_id
              AND s.owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        )
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR EXISTS (
            SELECT 1 FROM post_upload_sessions s
            WHERE s.id = post_upload_chunks.upload_id
              AND s.owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        )
    );

ALTER TABLE posts ENABLE ROW LEVEL SECURITY;
ALTER TABLE posts FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS posts_select_rls ON posts;
CREATE POLICY posts_select_rls ON posts
    FOR SELECT TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR (deleted_at IS NULL AND publish_state = 'PUBLISHED' AND visibility = 'PUBLIC')
        OR (
            deleted_at IS NULL AND publish_state = 'PUBLISHED' AND visibility = 'FRIENDS'
            AND EXISTS (
                SELECT 1 FROM user_follows f1
                JOIN user_follows f2 ON f1.follower_id = f2.followee_id AND f1.followee_id = f2.follower_id
                WHERE f1.follower_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
                  AND f1.followee_id = posts.owner_user_id
            )
        )
        OR (
            deleted_at IS NULL AND publish_state = 'PUBLISHED' AND visibility = 'SUBSCRIBERS'
            AND EXISTS (
                SELECT 1 FROM user_follows f
                WHERE f.follower_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
                  AND f.followee_id = posts.owner_user_id
            )
        )
    );
DROP POLICY IF EXISTS posts_write_rls ON posts;
CREATE POLICY posts_write_rls ON posts
    FOR INSERT TO telefam_app
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );
DROP POLICY IF EXISTS posts_update_rls ON posts;
CREATE POLICY posts_update_rls ON posts
    FOR UPDATE TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );
DROP POLICY IF EXISTS posts_delete_rls ON posts;
CREATE POLICY posts_delete_rls ON posts
    FOR DELETE TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE post_media ENABLE ROW LEVEL SECURITY;
ALTER TABLE post_media FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS post_media_rls ON post_media;
CREATE POLICY post_media_rls ON post_media
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR EXISTS (SELECT 1 FROM posts p WHERE p.id = post_media.post_id AND p.deleted_at IS NULL AND p.publish_state = 'PUBLISHED' AND p.visibility = 'PUBLIC')
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE post_media_fingerprints ENABLE ROW LEVEL SECURITY;
ALTER TABLE post_media_fingerprints FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS post_media_fingerprints_rls ON post_media_fingerprints;
CREATE POLICY post_media_fingerprints_rls ON post_media_fingerprints
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE post_duplicate_matches ENABLE ROW LEVEL SECURITY;
ALTER TABLE post_duplicate_matches FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS post_duplicate_matches_rls ON post_duplicate_matches;
CREATE POLICY post_duplicate_matches_rls ON post_duplicate_matches
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR original_owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR EXISTS (
            SELECT 1 FROM posts p
            WHERE p.id = post_duplicate_matches.post_id
              AND p.owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        )
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR EXISTS (
            SELECT 1 FROM posts p
            WHERE p.id = post_duplicate_matches.post_id
              AND p.owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        )
    );

ALTER TABLE post_duplicate_appeals ENABLE ROW LEVEL SECURITY;
ALTER TABLE post_duplicate_appeals FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS post_duplicate_appeals_rls ON post_duplicate_appeals;
CREATE POLICY post_duplicate_appeals_rls ON post_duplicate_appeals
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR appellant_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR appellant_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE post_topics ENABLE ROW LEVEL SECURITY;
ALTER TABLE post_topics FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS post_topics_rls ON post_topics;
CREATE POLICY post_topics_rls ON post_topics
    FOR ALL TO telefam_app
    USING (current_setting('app.auth_service', true) = 'true' OR true)
    WITH CHECK (current_setting('app.auth_service', true) = 'true');

ALTER TABLE post_mentions ENABLE ROW LEVEL SECURITY;
ALTER TABLE post_mentions FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS post_mentions_rls ON post_mentions;
CREATE POLICY post_mentions_rls ON post_mentions
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR mentioned_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR EXISTS (SELECT 1 FROM posts p WHERE p.id = post_mentions.post_id AND p.owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid)
    )
    WITH CHECK (current_setting('app.auth_service', true) = 'true');

ALTER TABLE post_processing_jobs ENABLE ROW LEVEL SECURITY;
ALTER TABLE post_processing_jobs FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS post_processing_jobs_rls ON post_processing_jobs;
CREATE POLICY post_processing_jobs_rls ON post_processing_jobs
    FOR ALL TO telefam_app
    USING (current_setting('app.auth_service', true) = 'true')
    WITH CHECK (current_setting('app.auth_service', true) = 'true');

ALTER TABLE post_moderation_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE post_moderation_events FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS post_moderation_events_rls ON post_moderation_events;
CREATE POLICY post_moderation_events_rls ON post_moderation_events
    FOR ALL TO telefam_app
    USING (current_setting('app.auth_service', true) = 'true')
    WITH CHECK (current_setting('app.auth_service', true) = 'true');

-- 12. Least-privilege runtime grants for telefam_app.
GRANT SELECT, INSERT, UPDATE, DELETE ON post_audio_tracks TO telefam_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON post_upload_sessions TO telefam_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON post_upload_chunks TO telefam_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON posts TO telefam_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON post_media TO telefam_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON post_media_fingerprints TO telefam_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON post_duplicate_matches TO telefam_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON post_duplicate_appeals TO telefam_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON post_topics TO telefam_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON post_mentions TO telefam_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON post_processing_jobs TO telefam_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON post_moderation_events TO telefam_app;
