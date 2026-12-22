-- Vgf compatibility migration
-- The replacement schema stores federated identities in provider-specific subject
-- columns. Older deployments added a users_at_least_one_identity check whose
-- expression is incompatible with this schema and rejects valid Google users.
ALTER TABLE users DROP CONSTRAINT IF EXISTS users_at_least_one_identity;
