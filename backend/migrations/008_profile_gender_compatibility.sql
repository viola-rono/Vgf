-- Vgf compatibility migration
-- ProfileValidator is the source of truth for the Vgf gender wire values.
-- An older database constraint conflicts with valid Vgf profile submissions.
ALTER TABLE users DROP CONSTRAINT IF EXISTS chk_users_gender_allowlist;
