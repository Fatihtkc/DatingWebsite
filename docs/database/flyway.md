# Database migrations (Flyway)

**Flyway owns the schema.** Hibernate never changes tables: `spring.jpa.hibernate.ddl-auto=validate` only checks at startup that the schema matches the entities, and refuses to start otherwise.

| Item | Value |
|---|---|
| SQL migrations | `backend/src/main/resources/db/migration/V<n>__<description>.sql` |
| Java migrations | `backend/src/main/java/db/migration/V<n>__<Description>.java` (only V7) |
| Baseline | `V1__baseline_schema.sql`: Hibernate's own DDL for the entities as of 2026-11-22 (MySQL 8 dialect, Spring Boot naming), so constraint and foreign-key names match databases Hibernate created earlier |
| History table | `flyway_schema_history` |
| Settings | `spring.flyway.*` in `application.properties`: `baseline-on-migrate=true`, `baseline-version=1`, `clean-disabled=true`, `validate-on-migrate=true` |

## The migrations

All of them are additive or rewrite data only as stated, except V18, which drops four unused columns.

| Version | What it does | Data it changes |
|---|---|---|
| V1 | Baseline schema (18 tables) | none (only runs on an empty database) |
| V2 | `messages.content` to 2000; named user foreign keys with `ON DELETE CASCADE` (likes, matches, conversations, messages, blocks, images, notifications, settings, reset tokens) and `SET NULL` on complaints | none |
| V3 | `token_version` on the three account tables; `refresh_tokens.account_type/account_id`; the UNIQUE keys and spatial index a drifted database lacks | **revokes every refresh token** without an account (everyone logs in once more); fails on duplicate e-mails, usernames or staff phones |
| V4 | `users.birth_date` NOT NULL; wider text columns (A9) | members without a date of birth or under 18 get exactly today − 18 years (synthetic data only, owner's decision) |
| V5 | `account_emails` registry | trims and lower-cases every e-mail and session subject; fails on addresses that collide after that (see "Before V5") |
| V6 | `file_deletions` outbox | none |
| V7 (Java) | relative staff photo URLs | rewrites recognised `http(s)://host/uploads/<uuid>` staff URLs to `/uploads/<uuid>`; counts checked before and after |
| V8 | `users.deleted_at` (account tombstones) | none |
| V9 | `messages.image_url` (photo messages), unread index | derives the two conversation unread flags from the messages (they were never written) |
| V10 | complaint `status` and resolution columns | every existing complaint becomes `OPEN` |
| V11 | `token.account_type/account_id` (staff reset links); `token.user_id` nullable | every existing reset token gets `USER` and its `user_id` |
| V12 | `push_devices` (one row per browser receiving a member's pushes) | copies every non-empty `notification_settings.fcm_token` into it (a shared token keeps the first) |
| V13 | `push_device_challenges` (one-time codes proving a browser holds an FCM token) | none |
| V14 | `user_images.reviewed_*`, `photo_reviews` (manual photo decisions), `complaints.category`/`message_id` + UNIQUE (`complainant_id`, `message_id`) | every existing complaint becomes `PROFILE` (default); existing photos keep `reviewed_*` NULL |
| V15 | `messages.edited_at`, `messages.deleted_at` | none |
| V16 | `two_factor`, `two_factor_recovery_codes`, `login_challenges`, `known_devices` | **revokes the refresh tokens of staff** (they log in again and set up two-step verification) |
| V17 | `user_images.sort_order` and `rejection_reason`, `photo_reviews.reason`, ban and complaint reasons | existing photos keep the order they were shown in |
| V18 | `user_passes`, `users.approved_at`, `users.last_active_at` | **drops** `users.age_preference`, `distance_preference`, `personality_score` and `confirmed` with their contents (nothing read them; owner's decision) |
| V19 | `users.verified_at`, `profile_verifications` (selfies) | none |
| V20 | `users.created_at`, `user_images.uploaded_at`, `staff_actions` | none; older rows keep NULL |
| V21 | `ban_appeals` | none |
| V22 | `users.language` | every existing member gets `en` until the next login |

**Never edit an applied migration.** On 2026-11-26 the dev database refused to start with a checksum mismatch on V2: a block had been appended to the file after the database had applied it. The file was restored byte for byte from the editor's local history (checksum `1773187548` again), without `flyway repair`. V2 must stay exactly as it is; a change to the schema is always a new version.

## How existing and new databases are handled

- **An existing database** (non-empty, no `flyway_schema_history`) is **baselined at version 1** on its first start: Flyway creates `flyway_schema_history` with a `BASELINE` row. V1 is not executed and nothing is changed; every later migration then runs.
- **An empty database** (a new developer, tests, a new environment) runs every migration from V1.
- **`clean` is disabled**, so no Flyway command can drop the tables of any database.

`FlywayBaselineIT` checks every case against a real MySQL: an existing V1-shaped database, a database shaped like the dev one (no UNIQUE keys, old sessions, under-18 members, mixed-case e-mails, absolute staff URLs, old messages, complaints and reset tokens), an empty one, and that clean is refused.

## The developer database

There is **no production environment**: the only existing database is the owner's local `soulm_schema` with synthetic data. It was baselined at V1 on 2026-11-22 and has applied V2 (last checked in November 2026). **V3 and later have not been applied to it**, by the owner's decision: starting the backend against it runs every pending migration at once. Run the read-only checks below first, and take a backup.

### Back up first (outside the repository)

```bash
mysqldump -u <user> -p --single-transaction --routines --triggers --hex-blob \
  --result-file=/path/outside/repo/soulm_backup_<date>.sql soulm_schema
```

`--hex-blob` keeps the `POINT` locations restorable, and `--result-file` writes the bytes as they are. A dump redirected with PowerShell's `>` is re-encoded as UTF-16 and cannot be imported (this happened once: the `users` rows failed on restore). Never put a dump inside the repository: it holds account data.

The full procedure (read-only checks for every pending migration in `preflight-dev.sql`, backup, restore check, a rehearsal on a restored copy, then the real run only with the owner's approval) is `docs/database/dev-db-upgrade.md`.

### Read-only checks before the pending migrations

```sql
-- V3 fails on duplicates in the columns it makes UNIQUE.
SELECT 'users.email' AS col, email, COUNT(*) FROM users GROUP BY email HAVING COUNT(*) > 1
UNION ALL SELECT 'users.username', username, COUNT(*) FROM users GROUP BY username HAVING COUNT(*) > 1
UNION ALL SELECT 'moderators.email', email, COUNT(*) FROM moderators GROUP BY email HAVING COUNT(*) > 1
UNION ALL SELECT 'moderators.phone', phone, COUNT(*) FROM moderators GROUP BY phone HAVING COUNT(*) > 1
UNION ALL SELECT 'managers.email', email, COUNT(*) FROM managers GROUP BY email HAVING COUNT(*) > 1
UNION ALL SELECT 'managers.phone', phone, COUNT(*) FROM managers GROUP BY phone HAVING COUNT(*) > 1;

-- V4 moves these members' dates of birth to exactly 18 years ago (synthetic data only).
SELECT COUNT(*) FROM users WHERE birth_date IS NULL OR birth_date > CURDATE() - INTERVAL 18 YEAR;

-- What has been applied so far.
SELECT installed_rank, version, description, type, success FROM flyway_schema_history ORDER BY installed_rank;
```

### Before V5

`V5__normalized_emails_and_account_registry.sql` lower-cases and trims every account e-mail and then registers each one in `account_emails`, whose primary key is the address. It fails if either query below returns a row. Fix those accounts first (rename or remove the duplicates), then start the application.

```sql
-- 1. Two accounts in ONE table whose addresses differ only by spaces or letter case.
SELECT 'users' AS t, LOWER(TRIM(email)) AS normalized, COUNT(*) FROM users GROUP BY normalized HAVING COUNT(*) > 1
UNION ALL
SELECT 'moderators', LOWER(TRIM(email)), COUNT(*) FROM moderators GROUP BY LOWER(TRIM(email)) HAVING COUNT(*) > 1
UNION ALL
SELECT 'managers', LOWER(TRIM(email)), COUNT(*) FROM managers GROUP BY LOWER(TRIM(email)) HAVING COUNT(*) > 1;

-- 2. One address used in TWO tables (for example a member who signed up with a staff e-mail, root issue S3).
SELECT normalized, GROUP_CONCAT(t) AS tables FROM (
    SELECT LOWER(TRIM(email)) AS normalized, 'users' AS t FROM users
    UNION ALL SELECT LOWER(TRIM(email)), 'moderators' FROM moderators
    UNION ALL SELECT LOWER(TRIM(email)), 'managers' FROM managers
) a GROUP BY normalized HAVING COUNT(*) > 1;
```

**MySQL DDL is not transactional.** If a migration stops halfway, its finished statements stay. For V5: if it stopped at an INSERT into `account_emails`, the table already exists (`DROP TABLE account_emails;`, it only holds what V5 copied), then remove the failed row from `flyway_schema_history`. The UPDATE statements are idempotent, so V5 can run again. Do not use `flyway repair` to hide a checksum mismatch: find out which file changed.

## Writing a new migration

1. Change the entity and add `V<next>__<what_changed>.sql` **in the same change**.
   - `BackendApplicationIT` starts the app on a fresh MySQL with `ddl-auto=validate` and checks the newest version; `FlywayBaselineIT.LATEST` and its executed-migration counts must move with it.
   - Add assertions to `FlywayBaselineIT` when data is transformed, on a database shaped like the dev one.
2. **Never edit an applied migration** (see above).
3. **Destructive changes need the owner's explicit approval**: `DROP`, column removal, type narrowing and data rewrites. Prefer expand, then backfill, then switch, then contract.
4. Write MySQL 8 SQL and name constraints explicitly. A Java enum stored with `@Enumerated(EnumType.STRING)` is a MySQL `ENUM(...)` column (Hibernate's mapping; V3, V10 and V11 use it).
5. Run `./mvnw verify` (needs Docker) before considering a migration done.

## Requirements

- **Integration tests (`*IT`, `./mvnw verify`) need Docker**, for example Docker Desktop on Windows with the WSL 2 backend. Testcontainers starts `mysql:8.0` (`-Dmysql.image=mysql:8.4` tests the version of the deployment; CI runs both) (and `redis:7.4-alpine` for the shared-state tests). Without Docker these tests **fail with "Could not find a valid Docker environment"**; they are never skipped silently.
- Unit and controller tests (`./mvnw test`) need **no** Docker.
- The database account used by the application needs `CREATE, ALTER, INDEX, REFERENCES` on the schema so migrations can run (see `docs/security/secret-rotation.md`).
