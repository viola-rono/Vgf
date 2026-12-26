-- Telefam Migration 016: Message Actions (Reactions, Edits, Pins, Delete-for-Me, Unsend, Forwarding Privacy).
-- Safe and idempotent on both fresh and already-migrated PostgreSQL databases.

-- 1. Extend user_chat_privacy with explicit forwarding privacy toggle.
ALTER TABLE user_chat_privacy
    ADD COLUMN IF NOT EXISTS who_can_forward TEXT NOT NULL DEFAULT 'ANYONE';

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'user_chat_privacy_who_can_forward_check'
    ) THEN
        ALTER TABLE user_chat_privacy
            ADD CONSTRAINT user_chat_privacy_who_can_forward_check
            CHECK (who_can_forward IN ('ANYONE', 'NO_ONE'));
    END IF;
END $$;

-- 2. Extend chat_messages with edit/unsend timestamps and verified forward origin attribution.
ALTER TABLE chat_messages
    ADD COLUMN IF NOT EXISTS edited_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS unsent_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS forwarded_from_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    ADD COLUMN IF NOT EXISTS forward_chain_origin_user_id UUID REFERENCES users(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_chat_messages_conv_client
    ON chat_messages (conversation_id, client_message_id);

CREATE INDEX IF NOT EXISTS idx_chat_messages_conv_unsent
    ON chat_messages (conversation_id, server_ts DESC)
    WHERE unsent_at IS NULL;

-- 3. Per-user emoji reactions (multiple users can react to the same message; toggled per user+emoji).
-- Early deployments created an empty legacy reaction table keyed by message_id.
-- Preserve it when empty so the new conversation-aware schema can be created.
DO $$
BEGIN
    IF to_regclass('public.chat_message_reactions') IS NOT NULL
       AND NOT EXISTS (
           SELECT 1 FROM information_schema.columns
           WHERE table_schema = 'public'
             AND table_name = 'chat_message_reactions'
             AND column_name = 'conversation_id'
       ) THEN
        IF (SELECT COUNT(*) FROM chat_message_reactions) = 0 THEN
            ALTER TABLE chat_message_reactions RENAME TO chat_message_reactions_legacy_20261226;
        ELSE
            RAISE EXCEPTION 'legacy chat_message_reactions contains data; migrate before applying migration 016';
        END IF;
    END IF;
END
$$;

CREATE TABLE IF NOT EXISTS chat_message_reactions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    conversation_id UUID NOT NULL REFERENCES chat_conversations(id) ON DELETE CASCADE,
    client_message_id VARCHAR(64) NOT NULL,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    emoji VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (conversation_id, client_message_id, user_id, emoji)
);

CREATE INDEX IF NOT EXISTS idx_chat_reactions_conv_msg
    ON chat_message_reactions (conversation_id, client_message_id);

-- 4. Pinned messages (maximum 3 per conversation enforced transactionally in backend).
CREATE TABLE IF NOT EXISTS chat_pinned_messages (
    conversation_id UUID NOT NULL REFERENCES chat_conversations(id) ON DELETE CASCADE,
    client_message_id VARCHAR(64) NOT NULL,
    content_kind VARCHAR(32) NOT NULL DEFAULT 'text',
    pinned_by_user_id UUID REFERENCES users(id) ON DELETE SET NULL,
    pinned_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (conversation_id, client_message_id)
);

CREATE INDEX IF NOT EXISTS idx_chat_pinned_conv_time
    ON chat_pinned_messages (conversation_id, pinned_at DESC);

-- 5. Per-user "Delete for me" tombstones.
CREATE TABLE IF NOT EXISTS chat_message_deletions (
    conversation_id UUID NOT NULL REFERENCES chat_conversations(id) ON DELETE CASCADE,
    client_message_id VARCHAR(64) NOT NULL,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    deleted_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (conversation_id, client_message_id, user_id)
);

CREATE INDEX IF NOT EXISTS idx_chat_deletions_user_conv
    ON chat_message_deletions (user_id, conversation_id);

-- 6. Extend rate-limit scope constraint preserving all 50 existing scopes + 2 new chat action scopes.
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
        'CHAT_ACTION_USER', 'CHAT_FORWARD_USER'
    )
);

-- 7. Strict FORCE Row-Level Security on all new tables targeting telefam_app.
ALTER TABLE chat_message_reactions ENABLE ROW LEVEL SECURITY;
ALTER TABLE chat_message_reactions FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS chat_message_reactions_rls ON chat_message_reactions;
CREATE POLICY chat_message_reactions_rls ON chat_message_reactions
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR EXISTS (
            SELECT 1 FROM chat_conversations c
            WHERE c.id = chat_message_reactions.conversation_id
              AND (
                  c.user_a_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
                  OR c.user_b_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
              )
        )
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR user_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
    );

ALTER TABLE chat_pinned_messages ENABLE ROW LEVEL SECURITY;
ALTER TABLE chat_pinned_messages FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS chat_pinned_messages_rls ON chat_pinned_messages;
CREATE POLICY chat_pinned_messages_rls ON chat_pinned_messages
    FOR ALL
    TO telefam_app
    USING (
        current_setting('app.auth_service', true) = 'true'
        OR EXISTS (
            SELECT 1 FROM chat_conversations c
            WHERE c.id = chat_pinned_messages.conversation_id
              AND (
                  c.user_a_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
                  OR c.user_b_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
              )
        )
    )
    WITH CHECK (
        current_setting('app.auth_service', true) = 'true'
        OR EXISTS (
            SELECT 1 FROM chat_conversations c
            WHERE c.id = chat_pinned_messages.conversation_id
              AND (
                  c.user_a_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
                  OR c.user_b_id = NULLIF(current_setting('app.current_user_id', true), '')::uuid
              )
        )
    );

ALTER TABLE chat_message_deletions ENABLE ROW LEVEL SECURITY;
ALTER TABLE chat_message_deletions FORCE ROW LEVEL SECURITY;
DROP POLICY IF EXISTS chat_message_deletions_rls ON chat_message_deletions;
CREATE POLICY chat_message_deletions_rls ON chat_message_deletions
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

-- 8. Least-privilege runtime grants for telefam_app.
GRANT SELECT, INSERT, UPDATE, DELETE ON chat_message_reactions TO telefam_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON chat_pinned_messages TO telefam_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON chat_message_deletions TO telefam_app;
