-- V4 (Phase 6a): every member has a date of birth at least 18 years ago; text columns as long as the DTOs allow.


-- 1. Date of birth (root issue S4).
--
-- !!! SYNTHETIC DATA ONLY !!!
-- On 2026-11-23 the owner confirmed that SoulM has no production environment and that the only existing
-- database (local development) holds synthetic data. On that basis the owner chose to move every member who
-- has no date of birth, or one less than 18 years ago, to exactly 18 years before today.
-- On real data this would rewrite people's ages: never copy this step into a migration for a database that
-- holds real accounts. On a fresh database it touches no row.
UPDATE users
SET birth_date = DATE_SUB(CURDATE(), INTERVAL 18 YEAR)
WHERE birth_date IS NULL
   OR birth_date > DATE_SUB(CURDATE(), INTERVAL 18 YEAR);

-- From now on the application requires it (UserCreateDTO @Adult, UserServiceImpl) and never changes it.
ALTER TABLE users
    MODIFY COLUMN birth_date DATE NOT NULL;


-- 2. A9: columns shorter than their DTO limits made longer input fail on insert. Widening only: no data is
-- lost. The owner widened the dev database by hand to these same sizes, so there this is a no-op.
ALTER TABLE complaints
    MODIFY COLUMN reason VARCHAR(1000);

ALTER TABLE users
    MODIFY COLUMN hobbies VARCHAR(1000),
    MODIFY COLUMN location VARCHAR(500),
    MODIFY COLUMN weekend_plans VARCHAR(500),
    MODIFY COLUMN age_preference VARCHAR(500),
    MODIFY COLUMN distance_preference VARCHAR(500);
