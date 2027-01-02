-- Recommendations in Discover.
-- users: the free-text age and distance wishes were never read (the search settings live in the browser), and
-- confirmed and personality_score were written by nothing. Removed with the owner's approval.
ALTER TABLE users
    DROP COLUMN age_preference,
    DROP COLUMN distance_preference,
    DROP COLUMN personality_score,
    DROP COLUMN confirmed,
    ADD COLUMN approved_at DATETIME(6) NULL,
    ADD COLUMN last_active_at DATETIME(6) NULL;

-- Who passed on whom. One row for each pair, with the latest time: a pass hides the person for 30 days and keeps
-- counting as a signal afterwards.
CREATE TABLE user_passes (
    passer_id BIGINT      NOT NULL,
    passed_id BIGINT      NOT NULL,
    passed_at DATETIME(6) NOT NULL,
    PRIMARY KEY (passer_id, passed_id),
    KEY idx_user_passes_passed (passed_id),
    CONSTRAINT fk_user_passes_passer FOREIGN KEY (passer_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_user_passes_passed FOREIGN KEY (passed_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE=InnoDB;
