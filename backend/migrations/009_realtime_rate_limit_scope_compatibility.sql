-- Add the realtime SSE rate-limit scope introduced by the profile/social-safety release.
-- Keep the full allowlist so this migration is safe regardless of which prior
-- security-hardening migration is present in the deployed database.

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
        'CHAT_HISTORY_USER', 'CHAT_PIN_USER',
        'CHAT_LINK_USER'
    )
);
