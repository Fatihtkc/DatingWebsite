-- V8 (Phase 8): account deletion keeps an anonymised row (tombstone) instead of deleting it, so complaints and
-- moderation records keep pointing at an account. deleted_at marks it; every member- and staff-facing query
-- excludes such rows. Additive only.
ALTER TABLE users ADD COLUMN deleted_at DATETIME(6) NULL;

CREATE INDEX idx_users_deleted_at ON users (deleted_at);
