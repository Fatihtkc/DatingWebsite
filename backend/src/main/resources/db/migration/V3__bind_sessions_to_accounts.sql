-- V3 (Phase 5): bind sessions to one account, and converge older databases with the V1 keys.
--
-- Runs on a fresh database (after V1, V2) and on a database baselined at V1 that was originally built by
-- ddl-auto=update (the local dev database, root CLAUDE.md A11). Every key below is added only when it is
-- missing, so both end up identical.
--
-- Can fail on existing data: if a database holds duplicate users.email / users.username or duplicate staff
-- e-mail / phone values, the matching ADD UNIQUE fails and the whole migration rolls back where MySQL allows
-- (DDL is not transactional in MySQL: fix the duplicates and repair before retrying).


-- 1. Token version: bumped to invalidate every access token of an account at once.
ALTER TABLE users       ADD COLUMN token_version INT NOT NULL DEFAULT 0;
ALTER TABLE moderators  ADD COLUMN token_version INT NOT NULL DEFAULT 0;
ALTER TABLE managers    ADD COLUMN token_version INT NOT NULL DEFAULT 0;


-- 2. Refresh tokens name the account they belong to (table + id), not only its e-mail.
ALTER TABLE refresh_tokens
    ADD COLUMN account_type ENUM('MANAGER','MODERATOR','USER') NULL,
    ADD COLUMN account_id BIGINT NULL;

CREATE INDEX idx_refresh_token_account ON refresh_tokens (account_type, account_id);

-- Older tokens cannot be bound safely (an e-mail may resolve to the wrong table, root issue S3), so every
-- one of them is revoked: everybody logs in once more. Approved by the owner on 2026-11-23.
UPDATE refresh_tokens SET revoked = b'1' WHERE account_id IS NULL;


-- 3. A11: keys that V1 declares but databases built by ddl-auto=update may lack. Same names as V1.
SET @ddl = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE users ADD CONSTRAINT UK6dotkott2kjsp8vw4d0m25fb7 UNIQUE (email)', 'DO 0')
    FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'users' AND index_name = 'UK6dotkott2kjsp8vw4d0m25fb7');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE users ADD CONSTRAINT UKr43af9ap4edm43mmtq01oddj6 UNIQUE (username)', 'DO 0')
    FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'users' AND index_name = 'UKr43af9ap4edm43mmtq01oddj6');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE moderators ADD CONSTRAINT UK97fmhw4ymusmxlnofbsf12q9x UNIQUE (email)', 'DO 0')
    FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'moderators' AND index_name = 'UK97fmhw4ymusmxlnofbsf12q9x');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE moderators ADD CONSTRAINT UKq4aemt0j4v89r2omfdc99rklj UNIQUE (phone)', 'DO 0')
    FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'moderators' AND index_name = 'UKq4aemt0j4v89r2omfdc99rklj');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE managers ADD CONSTRAINT UK9t1pttj95csyjl4it8lxgl7jj UNIQUE (email)', 'DO 0')
    FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'managers' AND index_name = 'UK9t1pttj95csyjl4it8lxgl7jj');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = (SELECT IF(COUNT(*) = 0,
    'ALTER TABLE managers ADD CONSTRAINT UKswrj50u5pdxlks1jh54175n38 UNIQUE (phone)', 'DO 0')
    FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'managers' AND index_name = 'UKswrj50u5pdxlks1jh54175n38');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- The spatial index the dev database already has and fresh databases lacked (nearby query performance).
SET @ddl = (SELECT IF(COUNT(*) = 0,
    'CREATE SPATIAL INDEX idx_users_location_point ON users (location_point)', 'DO 0')
    FROM information_schema.statistics
    WHERE table_schema = DATABASE() AND table_name = 'users' AND index_name = 'idx_users_location_point');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
