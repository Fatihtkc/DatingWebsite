-- Read-only checks before the pending migrations (V3 to V13) run against the developer database.
-- Everything below is a SELECT inside a READ ONLY transaction: MySQL refuses any write in it.
-- It prints counts and column names only, never an e-mail address, token or password.
--
-- Run (it asks for the password; nothing is stored):
--   mysql -u <user> -p --table soulm_schema < docs/database/preflight-dev.sql
--
-- What each result means is in docs/database/dev-db-upgrade.md.

START TRANSACTION READ ONLY;

-- 0. Where the database is now.
SELECT installed_rank, version, description, type, success FROM flyway_schema_history ORDER BY installed_rank;

-- V3 fails on duplicates in the columns it makes UNIQUE (expect: no rows).
SELECT 'users.email' AS col, COUNT(*) AS duplicated_values FROM (SELECT email FROM users GROUP BY email HAVING COUNT(*) > 1) d
UNION ALL SELECT 'users.username', COUNT(*) FROM (SELECT username FROM users GROUP BY username HAVING COUNT(*) > 1) d
UNION ALL SELECT 'moderators.email', COUNT(*) FROM (SELECT email FROM moderators GROUP BY email HAVING COUNT(*) > 1) d
UNION ALL SELECT 'moderators.phone', COUNT(*) FROM (SELECT phone FROM moderators GROUP BY phone HAVING COUNT(*) > 1) d
UNION ALL SELECT 'managers.email', COUNT(*) FROM (SELECT email FROM managers GROUP BY email HAVING COUNT(*) > 1) d
UNION ALL SELECT 'managers.phone', COUNT(*) FROM (SELECT phone FROM managers GROUP BY phone HAVING COUNT(*) > 1) d;

-- V3 revokes every refresh token without an account (everyone signs in again once): how many.
SELECT COUNT(*) AS refresh_tokens_to_revoke FROM refresh_tokens WHERE revoked = b'0';

-- V4 moves these members' dates of birth to exactly 18 years ago (synthetic data only).
SELECT COUNT(*) AS birth_dates_to_move FROM users WHERE birth_date IS NULL OR birth_date > CURDATE() - INTERVAL 18 YEAR;

-- V5 fails on addresses that collide after trimming and lower-casing, in one table or across tables (expect: 0 and 0).
SELECT COUNT(*) AS same_table_collisions FROM (
    SELECT LOWER(TRIM(email)) n FROM users GROUP BY n HAVING COUNT(*) > 1
    UNION ALL SELECT LOWER(TRIM(email)) FROM moderators GROUP BY LOWER(TRIM(email)) HAVING COUNT(*) > 1
    UNION ALL SELECT LOWER(TRIM(email)) FROM managers GROUP BY LOWER(TRIM(email)) HAVING COUNT(*) > 1) c;
SELECT COUNT(*) AS cross_table_collisions FROM (
    SELECT n FROM (
        SELECT LOWER(TRIM(email)) AS n FROM users
        UNION ALL SELECT LOWER(TRIM(email)) FROM moderators
        UNION ALL SELECT LOWER(TRIM(email)) FROM managers) a
    GROUP BY n HAVING COUNT(*) > 1) c;
SELECT COUNT(*) AS emails_to_normalise FROM (
    SELECT email FROM users WHERE email <> LOWER(TRIM(email))
    UNION ALL SELECT email FROM moderators WHERE email <> LOWER(TRIM(email))
    UNION ALL SELECT email FROM managers WHERE email <> LOWER(TRIM(email))) e;

-- V7 rewrites recognised absolute staff photo URLs to /uploads/...; the rest stay (logged by id).
SELECT COUNT(*) AS staff_urls_absolute FROM (
    SELECT image_url FROM moderators WHERE image_url LIKE 'http%://%/uploads/%'
    UNION ALL SELECT image_url FROM managers WHERE image_url LIKE 'http%://%/uploads/%') u;

-- V9 derives the two conversation unread flags from the messages (no message is changed).
SELECT (SELECT COUNT(*) FROM conversations) AS conversations, (SELECT COUNT(*) FROM messages) AS messages,
       (SELECT COUNT(*) FROM messages WHERE is_image = b'1') AS typed_image_messages;

-- V10: every existing complaint becomes OPEN.
SELECT COUNT(*) AS complaints FROM complaints;

-- V11 backfills token.account_id from token.user_id and then makes it NOT NULL: it fails on a row without a user
-- (expect 0). The entity knows only PASSWORD_RESET: other types (A11: EMAIL_VERIFICATION) would not load (expect 0).
SELECT COUNT(*) AS reset_tokens_without_user FROM token WHERE user_id IS NULL;
SELECT COUNT(*) AS tokens_of_other_types FROM token WHERE type IS NULL OR type <> 'PASSWORD_RESET';

-- V12 copies every stored FCM token into push_devices (a token held by two members keeps the first).
SELECT COUNT(*) AS fcm_tokens_to_copy, COUNT(DISTINCT fcm_token) AS distinct_tokens
FROM notification_settings WHERE fcm_token IS NOT NULL AND fcm_token <> '';

-- Tables later migrations create must not exist yet (expect: no rows).
SELECT table_name FROM information_schema.tables
WHERE table_schema = DATABASE() AND table_name IN ('account_emails', 'file_deletions', 'push_devices', 'push_device_challenges');

-- Columns later migrations add must not exist yet (expect: no rows).
SELECT table_name, column_name FROM information_schema.columns
WHERE table_schema = DATABASE() AND (
      (table_name IN ('users', 'moderators', 'managers') AND column_name = 'token_version')
   OR (table_name = 'refresh_tokens' AND column_name IN ('account_type', 'account_id'))
   OR (table_name = 'users' AND column_name = 'deleted_at')
   OR (table_name = 'messages' AND column_name = 'image_url')
   OR (table_name = 'complaints' AND column_name IN ('status', 'resolved_at', 'resolved_by_type', 'resolved_by_id', 'resolution_note'))
   OR (table_name = 'token' AND column_name IN ('account_type', 'account_id')));

COMMIT;
