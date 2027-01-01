-- V5 (Phase 6b): one normalised e-mail form everywhere, and a registry that makes an e-mail unique across
-- the three account tables in the database itself (root issue S3).
--
-- Can fail on existing data, and then nothing after the failing statement runs (MySQL DDL is not
-- transactional; fix the data and repair before retrying):
--   * two addresses in one table that differ only in letter case or surrounding spaces
--     (the users/moderators/managers UNIQUE keys refuse the UPDATE);
--   * one address used by accounts in two different tables (the registry's primary key refuses the INSERT).
-- Read-only checks to run first are in docs/database/flyway.md ("Before V5").


-- 1. Normalise: trimmed, lower case (EmailNormalizer uses Locale.ROOT; MySQL LOWER on utf8mb4 matches it for
--    the addresses SoulM accepts).
UPDATE users      SET email = LOWER(TRIM(email)) WHERE email <> LOWER(TRIM(email)) COLLATE utf8mb4_bin;
UPDATE moderators SET email = LOWER(TRIM(email)) WHERE email <> LOWER(TRIM(email)) COLLATE utf8mb4_bin;
UPDATE managers   SET email = LOWER(TRIM(email)) WHERE email <> LOWER(TRIM(email)) COLLATE utf8mb4_bin;

-- Sessions keep working where only the letter case changed: token checks compare the subject exactly.
UPDATE refresh_tokens SET subject = LOWER(TRIM(subject)) WHERE subject <> LOWER(TRIM(subject)) COLLATE utf8mb4_bin;

-- Short-lived rows keyed by e-mail; normalised so old and new keys don't split. otp_codes and
-- email_verifications have UNIQUE keys on the address: drop rows that would collide (they expire in minutes).
DELETE o FROM otp_codes o
    JOIN otp_codes keep ON LOWER(TRIM(keep.email)) = LOWER(TRIM(o.email)) AND keep.purpose = o.purpose AND keep.id > o.id;
UPDATE otp_codes SET email = LOWER(TRIM(email)) WHERE email <> LOWER(TRIM(email)) COLLATE utf8mb4_bin;

DELETE v FROM email_verifications v
    JOIN email_verifications keep ON LOWER(TRIM(keep.email)) = LOWER(TRIM(v.email)) AND keep.id > v.id;
UPDATE email_verifications SET email = LOWER(TRIM(email)) WHERE email <> LOWER(TRIM(email)) COLLATE utf8mb4_bin;

UPDATE login_attempts SET identifier = LOWER(TRIM(identifier))
    WHERE identifier_type = 'EMAIL' AND identifier <> LOWER(TRIM(identifier)) COLLATE utf8mb4_bin;


-- 2. The registry. utf8mb4_bin: addresses are already normalised, so they are compared byte for byte (the
--    default collation would also treat "é" and "e" as equal).
CREATE TABLE account_emails (
    email VARCHAR(255) COLLATE utf8mb4_bin NOT NULL,
    account_type ENUM('MANAGER','MODERATOR','USER') NOT NULL,
    account_id BIGINT NOT NULL,
    CONSTRAINT pk_account_emails PRIMARY KEY (email),
    CONSTRAINT uk_account_emails_account UNIQUE (account_type, account_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

INSERT INTO account_emails (email, account_type, account_id) SELECT email, 'USER', id FROM users;
INSERT INTO account_emails (email, account_type, account_id) SELECT email, 'MODERATOR', id FROM moderators;
INSERT INTO account_emails (email, account_type, account_id) SELECT email, 'MANAGER', id FROM managers;
