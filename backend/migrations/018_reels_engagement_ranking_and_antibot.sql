-- Telefam Migration 018: Reels Feed, Engagement, Interests, Recommendations,
-- Monetization-Ready Verified Views/Watch Time, Silent Internal Anti-Bot Risk Ledger
-- & Strict FORCE Row-Level Security.
-- Safe and idempotent on fresh and existing PostgreSQL databases.

-- 1. Extend posts with real-time engagement counters and profile pinning.
ALTER TABLE posts ADD COLUMN IF NOT EXISTS likes_count BIGINT NOT NULL DEFAULT 0;
ALTER TABLE posts ADD COLUMN IF NOT EXISTS comments_count BIGINT NOT NULL DEFAULT 0;
ALTER TABLE posts ADD COLUMN IF NOT EXISTS shares_count BIGINT NOT NULL DEFAULT 0;
ALTER TABLE posts ADD COLUMN IF NOT EXISTS saves_count BIGINT NOT NULL DEFAULT 0;
ALTER TABLE posts ADD COLUMN IF NOT EXISTS views_count BIGINT NOT NULL DEFAULT 0;
ALTER TABLE posts ADD COLUMN IF NOT EXISTS verified_watch_ms BIGINT NOT NULL DEFAULT 0;
ALTER TABLE posts ADD COLUMN IF NOT EXISTS is_pinned_on_profile BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE posts ADD COLUMN IF NOT EXISTS pinned_at TIMESTAMPTZ NULL;

CREATE INDEX IF NOT EXISTS idx_posts_reels_feed
    ON posts (created_at DESC, views_count DESC)
    WHERE deleted_at IS NULL AND publish_state = 'PUBLISHED' AND post_kind = 'VIDEO';

CREATE INDEX IF NOT EXISTS idx_posts_owner_profile_videos
    ON posts (owner_user_id, is_pinned_on_profile DESC, pinned_at DESC NULLS LAST, created_at DESC)
    WHERE deleted_at IS NULL AND post_kind = 'VIDEO';

-- 2. Likes, saves, shares.
CREATE TABLE IF NOT EXISTS reel_likes (
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    monetization_eligible BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (post_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_reel_likes_post_created
    ON reel_likes (post_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_reel_likes_user_created
    ON reel_likes (user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS reel_saves (
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (post_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_reel_saves_user_created
    ON reel_saves (user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS reel_shares (
    id UUID PRIMARY KEY,
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    channel VARCHAR(32) NOT NULL DEFAULT 'SYSTEM',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_reel_shares_post_created
    ON reel_shares (post_id, created_at DESC);

-- 3. Cold-start onboarding state & dynamic interest affinity weights.
CREATE TABLE IF NOT EXISTS reel_user_onboarding (
    user_id UUID PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    interests_completed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS reel_user_interests (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    topic VARCHAR(48) NOT NULL,
    weight DOUBLE PRECISION NOT NULL DEFAULT 1.0,
    is_explicit BOOLEAN NOT NULL DEFAULT FALSE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, topic)
);

CREATE INDEX IF NOT EXISTS idx_reel_user_interests_user_weight
    ON reel_user_interests (user_id, weight DESC);

-- 4. Negative personalization signals (stop seeing creator, not interested, fewer similar) & reports.
CREATE TABLE IF NOT EXISTS reel_creator_preferences (
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    creator_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    preference VARCHAR(16) NOT NULL CHECK (preference IN ('HIDDEN', 'MUTED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, creator_user_id),
    CONSTRAINT chk_reel_pref_not_self CHECK (user_id <> creator_user_id)
);

CREATE TABLE IF NOT EXISTS reel_feedback (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    feedback_type VARCHAR(24) NOT NULL CHECK (feedback_type IN ('NOT_INTERESTED', 'LESS_SIMILAR')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, post_id, feedback_type)
);

CREATE INDEX IF NOT EXISTS idx_reel_feedback_user_created
    ON reel_feedback (user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS reel_reports (
    id UUID PRIMARY KEY,
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    reporter_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    reason VARCHAR(40) NOT NULL,
    note TEXT NOT NULL DEFAULT '',
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'REVIEWED', 'DISMISSED', 'ACTIONED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_reel_reports_post
    ON reel_reports (post_id, created_at DESC);

-- 5. Server-authoritative watch sessions & unique verified views (monetization-ready).
CREATE TABLE IF NOT EXISTS reel_watch_sessions (
    id UUID PRIMARY KEY,
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    viewer_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    session_token_hash CHAR(64) NOT NULL,
    device_id VARCHAR(128) NOT NULL DEFAULT '',
    ip_hash CHAR(64) NULL,
    video_duration_ms BIGINT NOT NULL DEFAULT 0 CHECK (video_duration_ms >= 0),
    reported_watch_ms BIGINT NOT NULL DEFAULT 0 CHECK (reported_watch_ms >= 0),
    verified_watch_ms BIGINT NOT NULL DEFAULT 0 CHECK (verified_watch_ms >= 0),
    replay_count INT NOT NULL DEFAULT 0 CHECK (replay_count >= 0),
    completed BOOLEAN NOT NULL DEFAULT FALSE,
    counted_view BOOLEAN NOT NULL DEFAULT FALSE,
    monetization_status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (monetization_status IN ('PENDING', 'VERIFIED', 'HELD_REVIEW')),
    last_heartbeat_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_reel_watch_sessions_post_created
    ON reel_watch_sessions (post_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_reel_watch_sessions_viewer_created
    ON reel_watch_sessions (viewer_user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS reel_views (
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    viewer_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    first_verified_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    total_verified_watch_ms BIGINT NOT NULL DEFAULT 0 CHECK (total_verified_watch_ms >= 0),
    replay_count INT NOT NULL DEFAULT 0 CHECK (replay_count >= 0),
    completed_once BOOLEAN NOT NULL DEFAULT FALSE,
    monetization_eligible BOOLEAN NOT NULL DEFAULT TRUE,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (post_id, viewer_user_id)
);

CREATE INDEX IF NOT EXISTS idx_reel_views_post
    ON reel_views (post_id, first_verified_at DESC);
CREATE INDEX IF NOT EXISTS idx_reel_views_viewer
    ON reel_views (viewer_user_id, updated_at DESC);

-- 6. Internal-only bot risk & confidence ledger (NEVER exposed to clients).
CREATE TABLE IF NOT EXISTS reel_bot_risk_events (
    id UUID PRIMARY KEY,
    event_type VARCHAR(16) NOT NULL CHECK (event_type IN ('VIEW', 'LIKE')),
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    actor_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    device_id VARCHAR(128) NULL,
    ip_hash CHAR(64) NULL,
    risk_score DOUBLE PRECISION NOT NULL CHECK (risk_score >= 0.0 AND risk_score <= 1.0),
    confidence_level DOUBLE PRECISION NOT NULL CHECK (confidence_level >= 0.0 AND confidence_level <= 1.0),
    viral_burst_detected BOOLEAN NOT NULL DEFAULT FALSE,
    decision VARCHAR(20) NOT NULL CHECK (decision IN ('VERIFIED', 'HELD_REVIEW')),
    signals_json TEXT NOT NULL DEFAULT '{}',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_reel_bot_risk_post_created
    ON reel_bot_risk_events (post_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_reel_bot_risk_actor_created
    ON reel_bot_risk_events (actor_user_id, created_at DESC);

-- 7. Extend api_rate_limits scope constraint preserving all 57 existing scopes + 6 Reels scopes.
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
        'POST_DUPLICATE_USER',
        'REELS_FEED_USER', 'REELS_SEARCH_USER',
        'REELS_ENGAGE_USER', 'REELS_WATCH_USER',
        'REELS_INTERESTS_USER', 'REELS_OWNER_USER'
    )
);

-- 8. Strict FORCE Row-Level Security on ALL new tables targeting telefam_app.
ALTER TABLE reel_likes ENABLE ROW LEVEL SECURITY;
ALTER TABLE reel_likes FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS reel_likes_rls ON reel_likes;
CREATE POLICY reel_likes_rls ON reel_likes
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR EXISTS (
            SELECT 1 FROM posts p
            WHERE p.id = reel_likes.post_id
              AND (p.owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
                   OR (p.deleted_at IS NULL AND p.publish_state = 'PUBLISHED' AND p.visibility = 'PUBLIC'))
        )
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE reel_saves ENABLE ROW LEVEL SECURITY;
ALTER TABLE reel_saves FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS reel_saves_rls ON reel_saves;
CREATE POLICY reel_saves_rls ON reel_saves
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE reel_shares ENABLE ROW LEVEL SECURITY;
ALTER TABLE reel_shares FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS reel_shares_rls ON reel_shares;
CREATE POLICY reel_shares_rls ON reel_shares
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE reel_user_onboarding ENABLE ROW LEVEL SECURITY;
ALTER TABLE reel_user_onboarding FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS reel_user_onboarding_rls ON reel_user_onboarding;
CREATE POLICY reel_user_onboarding_rls ON reel_user_onboarding
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE reel_user_interests ENABLE ROW LEVEL SECURITY;
ALTER TABLE reel_user_interests FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS reel_user_interests_rls ON reel_user_interests;
CREATE POLICY reel_user_interests_rls ON reel_user_interests
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE reel_creator_preferences ENABLE ROW LEVEL SECURITY;
ALTER TABLE reel_creator_preferences FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS reel_creator_preferences_rls ON reel_creator_preferences;
CREATE POLICY reel_creator_preferences_rls ON reel_creator_preferences
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE reel_feedback ENABLE ROW LEVEL SECURITY;
ALTER TABLE reel_feedback FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS reel_feedback_rls ON reel_feedback;
CREATE POLICY reel_feedback_rls ON reel_feedback
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE reel_reports ENABLE ROW LEVEL SECURITY;
ALTER TABLE reel_reports FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS reel_reports_rls ON reel_reports;
CREATE POLICY reel_reports_rls ON reel_reports
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR reporter_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR reporter_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE reel_watch_sessions ENABLE ROW LEVEL SECURITY;
ALTER TABLE reel_watch_sessions FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS reel_watch_sessions_rls ON reel_watch_sessions;
CREATE POLICY reel_watch_sessions_rls ON reel_watch_sessions
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR viewer_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR viewer_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE reel_views ENABLE ROW LEVEL SECURITY;
ALTER TABLE reel_views FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS reel_views_rls ON reel_views;
CREATE POLICY reel_views_rls ON reel_views
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR viewer_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR EXISTS (
            SELECT 1 FROM posts p
            WHERE p.id = reel_views.post_id
              AND p.owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        )
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR viewer_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- Internal anti-bot risk table: auth_service ONLY (clients can never read or write).
ALTER TABLE reel_bot_risk_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE reel_bot_risk_events FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS reel_bot_risk_events_rls ON reel_bot_risk_events;
CREATE POLICY reel_bot_risk_events_rls ON reel_bot_risk_events
    FOR ALL TO telefam_app
    USING (current_setting('app.auth_service', true) = 'true')
    WITH CHECK (current_setting('app.auth_service', true) = 'true');

GRANT SELECT, INSERT, UPDATE, DELETE ON
    reel_likes,
    reel_saves,
    reel_shares,
    reel_user_onboarding,
    reel_user_interests,
    reel_creator_preferences,
    reel_feedback,
    reel_reports,
    reel_watch_sessions,
    reel_views,
    reel_bot_risk_events
TO telefam_app;

-- Align posts_select_rls with existing user_follows & user_blocks tables.
DROP POLICY IF EXISTS posts_select_rls ON posts;
CREATE POLICY posts_select_rls ON posts
    FOR SELECT TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR (
            deleted_at IS NULL
            AND publish_state = 'PUBLISHED'
            AND NOT EXISTS (
                SELECT 1 FROM user_blocks ub
                WHERE (ub.blocker_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid AND ub.blocked_id = posts.owner_user_id)
                   OR (ub.blocker_id = posts.owner_user_id AND ub.blocked_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid)
            )
            AND (
                visibility = 'PUBLIC'
                OR (
                    visibility = 'FRIENDS'
                    AND EXISTS (
                        SELECT 1 FROM user_follows f1
                        JOIN user_follows f2 ON f1.follower_id = f2.followee_id AND f1.followee_id = f2.follower_id
                        WHERE f1.follower_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
                          AND f1.followee_id = posts.owner_user_id
                    )
                )
                OR (
                    visibility = 'SUBSCRIBERS'
                    AND EXISTS (
                        SELECT 1 FROM user_follows f
                        WHERE f.follower_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
                          AND f.followee_id = posts.owner_user_id
                    )
                )
            )
        )
    );
