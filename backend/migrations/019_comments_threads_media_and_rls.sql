-- 019_comments_threads_media_and_rls.sql
-- Telefam Threaded Comments: replies, single-pin uniqueness, frameless media/stickers/GIFs/clips,
-- likes, reports, internal silent moderation/anti-bot ledger, rate limits, and FORCE RLS.

-- 1. Core threaded comments table.
CREATE TABLE IF NOT EXISTS post_comments (
    id UUID PRIMARY KEY,
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    author_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    parent_comment_id UUID NULL REFERENCES post_comments(id) ON DELETE CASCADE,
    root_comment_id UUID NULL REFERENCES post_comments(id) ON DELETE CASCADE,
    depth SMALLINT NOT NULL DEFAULT 0 CHECK (depth BETWEEN 0 AND 2),
    body TEXT NOT NULL DEFAULT '' CHECK (char_length(body) <= 2000),
    media_kind TEXT NULL CHECK (media_kind IS NULL OR media_kind IN ('PHOTO', 'STICKER', 'GIF', 'CLIP')),
    media_storage_key TEXT NULL,
    media_external_url TEXT NULL,
    media_preview_url TEXT NULL,
    media_width INT NULL CHECK (media_width IS NULL OR (media_width > 0 AND media_width <= 4096)),
    media_height INT NULL CHECK (media_height IS NULL OR (media_height > 0 AND media_height <= 4096)),
    is_pinned BOOLEAN NOT NULL DEFAULT FALSE,
    pinned_at TIMESTAMPTZ NULL,
    likes_count BIGINT NOT NULL DEFAULT 0 CHECK (likes_count >= 0),
    replies_count BIGINT NOT NULL DEFAULT 0 CHECK (replies_count >= 0),
    is_edited BOOLEAN NOT NULL DEFAULT FALSE,
    edited_at TIMESTAMPTZ NULL,
    client_mutation_id UUID NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT post_comments_has_content CHECK (
        char_length(btrim(body)) > 0
        OR media_storage_key IS NOT NULL
        OR media_external_url IS NOT NULL
    )
);

-- Enforce strictly one pinned top-level comment per post.
CREATE UNIQUE INDEX IF NOT EXISTS idx_post_comments_single_pin
    ON post_comments (post_id)
    WHERE is_pinned = TRUE;

-- Idempotency index preventing duplicate comments on retries.
CREATE UNIQUE INDEX IF NOT EXISTS idx_post_comments_client_mutation
    ON post_comments (author_user_id, client_mutation_id)
    WHERE client_mutation_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_post_comments_post_root_top
    ON post_comments (post_id, is_pinned DESC, likes_count DESC, created_at DESC)
    WHERE parent_comment_id IS NULL;

CREATE INDEX IF NOT EXISTS idx_post_comments_post_root_newest
    ON post_comments (post_id, is_pinned DESC, created_at DESC)
    WHERE parent_comment_id IS NULL;

CREATE INDEX IF NOT EXISTS idx_post_comments_root_replies
    ON post_comments (root_comment_id, created_at ASC)
    WHERE root_comment_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_post_comments_author_recent
    ON post_comments (author_user_id, created_at DESC);

-- 2. Comment likes (atomic server-authoritative counters).
CREATE TABLE IF NOT EXISTS comment_likes (
    comment_id UUID NOT NULL REFERENCES post_comments(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (comment_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_comment_likes_user
    ON comment_likes (user_id, created_at DESC);

-- 3. Comment reports.
CREATE TABLE IF NOT EXISTS comment_reports (
    id UUID PRIMARY KEY,
    comment_id UUID NOT NULL REFERENCES post_comments(id) ON DELETE CASCADE,
    reporter_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    reason_code TEXT NOT NULL CHECK (
        reason_code IN ('SPAM', 'HARASSMENT', 'HATE_SPEECH', 'NUDITY', 'VIOLENCE', 'SCAM', 'IMPERSONATION', 'OTHER')
    ),
    details TEXT NOT NULL DEFAULT '' CHECK (char_length(details) <= 500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (comment_id, reporter_user_id)
);

CREATE INDEX IF NOT EXISTS idx_comment_reports_comment
    ON comment_reports (comment_id, created_at DESC);

-- 4. Internal-only moderation & anti-spam/bot risk ledger (auth_service ONLY; never exposed to clients).
CREATE TABLE IF NOT EXISTS comment_moderation_events (
    id UUID PRIMARY KEY,
    comment_id UUID NULL REFERENCES post_comments(id) ON DELETE CASCADE,
    post_id UUID NOT NULL REFERENCES posts(id) ON DELETE CASCADE,
    actor_user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    event_kind TEXT NOT NULL CHECK (
        event_kind IN ('PHOTO_REVIEW_HOLD', 'PROFANITY_FILTERED', 'SPAM_BURST', 'DUPLICATE_CONTENT', 'BOT_SIGNAL')
    ),
    review_status TEXT NOT NULL DEFAULT 'PENDING_REVIEW' CHECK (
        review_status IN ('PENDING_REVIEW', 'CLEARED', 'ACTIONED', 'LOGGED')
    ),
    risk_score NUMERIC(5, 2) NOT NULL DEFAULT 0.00 CHECK (risk_score >= 0 AND risk_score <= 100),
    metadata_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_comment_mod_events_status
    ON comment_moderation_events (review_status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_comment_mod_events_actor
    ON comment_moderation_events (actor_user_id, created_at DESC);

-- 5. Extend api_rate_limits scope constraint preserving all existing 63 scopes + 5 Comments scopes.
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
        'REELS_INTERESTS_USER', 'REELS_OWNER_USER',
        'COMMENTS_READ_USER', 'COMMENTS_CREATE_USER',
        'COMMENTS_UPLOAD_USER', 'COMMENTS_ENGAGE_USER',
        'COMMENTS_MODERATE_USER'
    )
);

-- 6. Strict FORCE Row-Level Security on all new tables targeting telefam_app.
ALTER TABLE post_comments ENABLE ROW LEVEL SECURITY;
ALTER TABLE post_comments FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS post_comments_select_rls ON post_comments;
CREATE POLICY post_comments_select_rls ON post_comments
    FOR SELECT TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR author_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR (
            NOT EXISTS (
                SELECT 1 FROM user_blocks ub
                WHERE (ub.blocker_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid AND ub.blocked_id = post_comments.author_user_id)
                   OR (ub.blocker_id = post_comments.author_user_id AND ub.blocked_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid)
            )
            AND EXISTS (
                SELECT 1 FROM posts p
                WHERE p.id = post_comments.post_id
                  AND p.deleted_at IS NULL
                  AND p.publish_state = 'PUBLISHED'
                  AND (
                      p.owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
                      OR p.visibility = 'PUBLIC'
                      OR (
                          p.visibility = 'FRIENDS'
                          AND EXISTS (
                              SELECT 1 FROM user_follows f1
                              JOIN user_follows f2 ON f1.follower_id = f2.followee_id AND f1.followee_id = f2.follower_id
                              WHERE f1.follower_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
                                AND f1.followee_id = p.owner_user_id
                          )
                      )
                      OR (
                          p.visibility = 'SUBSCRIBERS'
                          AND EXISTS (
                              SELECT 1 FROM user_follows f
                              WHERE f.follower_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
                                AND f.followee_id = p.owner_user_id
                          )
                      )
                  )
            )
        )
    );

DROP POLICY IF EXISTS post_comments_insert_rls ON post_comments;
CREATE POLICY post_comments_insert_rls ON post_comments
    FOR INSERT TO telefam_app
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR author_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

DROP POLICY IF EXISTS post_comments_update_rls ON post_comments;
CREATE POLICY post_comments_update_rls ON post_comments
    FOR UPDATE TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR author_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR EXISTS (
            SELECT 1 FROM posts p
            WHERE p.id = post_comments.post_id
              AND p.owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        )
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR author_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR EXISTS (
            SELECT 1 FROM posts p
            WHERE p.id = post_comments.post_id
              AND p.owner_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        )
    );

DROP POLICY IF EXISTS post_comments_delete_rls ON post_comments;
CREATE POLICY post_comments_delete_rls ON post_comments
    FOR DELETE TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR author_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE comment_likes ENABLE ROW LEVEL SECURITY;
ALTER TABLE comment_likes FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS comment_likes_rls ON comment_likes;
CREATE POLICY comment_likes_rls ON comment_likes
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
        OR EXISTS (
            SELECT 1 FROM post_comments c WHERE c.id = comment_likes.comment_id
        )
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE comment_reports ENABLE ROW LEVEL SECURITY;
ALTER TABLE comment_reports FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS comment_reports_rls ON comment_reports;
CREATE POLICY comment_reports_rls ON comment_reports
    FOR ALL TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR reporter_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR reporter_user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

-- Internal moderation/anti-spam table: auth_service ONLY (clients can never read or write).
ALTER TABLE comment_moderation_events ENABLE ROW LEVEL SECURITY;
ALTER TABLE comment_moderation_events FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS comment_moderation_events_rls ON comment_moderation_events;
CREATE POLICY comment_moderation_events_rls ON comment_moderation_events
    FOR ALL TO telefam_app
    USING (current_setting('app.auth_service', true) = 'true')
    WITH CHECK (current_setting('app.auth_service', true) = 'true');

GRANT SELECT, INSERT, UPDATE, DELETE ON
    post_comments,
    comment_likes,
    comment_reports,
    comment_moderation_events
TO telefam_app;
