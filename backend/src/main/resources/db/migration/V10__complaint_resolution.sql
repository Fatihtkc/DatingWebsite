-- V10 (complaints, root issue F11): a complaint can be resolved instead of only deleted. Additive only: every
-- existing complaint becomes OPEN, nothing is removed or rewritten.
--
-- status          OPEN until a moderator resolves it, then RESOLVED (never back: a new report is a new row)
-- resolved_at     when it was resolved
-- resolved_by_*   which staff account resolved it (account table and id: ids repeat across the tables)
-- resolution_note optional note for the other staff (never shown to members)
--
-- ENUM like V3's refresh_tokens.account_type: Hibernate maps @Enumerated(STRING) to MySQL's ENUM type.
ALTER TABLE complaints
    ADD COLUMN status ENUM('OPEN','RESOLVED') NOT NULL DEFAULT 'OPEN',
    ADD COLUMN resolved_at DATETIME(6) NULL,
    ADD COLUMN resolved_by_type ENUM('MANAGER','MODERATOR','USER') NULL,
    ADD COLUMN resolved_by_id BIGINT NULL,
    ADD COLUMN resolution_note VARCHAR(1000) NULL;

-- The staff list filters by status and orders by date.
CREATE INDEX idx_complaints_status_date ON complaints (status, complaint_date);
