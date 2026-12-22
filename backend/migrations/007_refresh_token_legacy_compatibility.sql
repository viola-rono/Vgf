-- Vgf compatibility migration
-- Vgf refresh-token families use family_id. Older deployments retain a
-- session_id column with a NOT NULL constraint, which rejects valid Vgf tokens.
ALTER TABLE refresh_tokens ALTER COLUMN session_id DROP NOT NULL;
