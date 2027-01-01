-- V6 (Phase 7): transactional outbox for file deletions.
--
-- A row is written in the same transaction as the change that makes a file obsolete (a rejected photo, replaced
-- photos, a deleted account, complaint or staff photo). After commit the deletion is tried at once; a failure
-- leaves the row for the retry job (1, 2, 4 ... minutes, at most a day, 10 attempts). Rows that used up their
-- attempts stay for a person to look at. Additive only: no existing table or row changes.
CREATE TABLE file_deletions (
    id BIGINT NOT NULL AUTO_INCREMENT,
    file_url VARCHAR(500) NOT NULL,
    requested_at DATETIME(6) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    next_attempt_at DATETIME(6) NOT NULL,
    last_error VARCHAR(200) NULL,
    CONSTRAINT pk_file_deletions PRIMARY KEY (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE INDEX idx_file_deletions_due ON file_deletions (next_attempt_at);
