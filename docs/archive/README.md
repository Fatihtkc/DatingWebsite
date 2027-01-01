# Archive

Historical material kept for reference. **Do not treat anything here as current.** The up-to-date setup and structure are described in the root `README.md`.

| File | What it is | Why it is outdated |
|---|---|---|
| [`backend-analysis-2026-10.md`](backend-analysis-2026-10.md) | The first backend analysis, written for the frontend from pasted source snippets. It used to live at `frontend/docs/BACKEND_ANALYSIS.md`. | Many of its findings have since been fixed in the backend (R1, R2, B1, B3, S1, S3, S5 and others). |

## The old SQL dump is not in the repository

An old MySQL dump used to sit at the repository root as `soulm_database.sql`. It was removed from the tree in commit `93d058a` (2026-12-24) and is **not kept here**: the repository commits no database dumps, because a dump carries account rows (e-mail addresses, password hashes) and is not reviewed like code. A local copy named `docs/archive/soulm_database-legacy.sql` may exist in some working trees; it is untracked on purpose and must not be added.

You do not need it. The schema comes from the Flyway migrations in `backend/src/main/resources/db/migration` (`V1` to `V15`, plus the Java migration `V7` in `backend/src/main/java/db/migration`); Hibernate only validates it. The dump predates `conversations`, `location_point`, the auth tables and every later change, so never import it into a new database. For local data use the synthetic seed (`frontend/e2e/stack/stack.ps1 up -Seed`).

If a copy is ever needed for historical comparison, ask the repository owner for one and keep it outside the repository. The file is also still reachable in git history before `93d058a` (the owner confirmed it holds synthetic test data only); read it from there only with the owner's approval and never commit it back.
