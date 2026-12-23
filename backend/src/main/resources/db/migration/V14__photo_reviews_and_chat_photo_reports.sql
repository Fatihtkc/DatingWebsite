-- V14 (2026-12-21): manual photo moderation and chat photo reports. Additive: no existing row is changed or deleted.
--
-- 1. user_images: who decided last (moderator table and id; ids repeat across the account tables) and when.
--    Existing photos keep NULL (their decision was made before anything was recorded).
ALTER TABLE user_images
    ADD COLUMN reviewed_at      DATETIME(6) NULL,
    ADD COLUMN reviewed_by_type ENUM('MANAGER','MODERATOR','USER') NULL,
    ADD COLUMN reviewed_by_id   BIGINT NULL;

-- 2. photo_reviews: the audit trail, one row per manual decision that changed a photo's status.
--    image_id has no foreign key on purpose: replacing one's photos deletes the user_images rows, and the
--    history stays. user_id cascades like every member-owned table (V2); account deletion (a tombstone, the row
--    is kept) deletes these rows explicitly (AccountDeletionServiceImpl).
CREATE TABLE photo_reviews (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    image_id        BIGINT       NOT NULL,
    user_id         BIGINT       NOT NULL,
    image_url       VARCHAR(255) NOT NULL,
    previous_status ENUM('APPROVED','PENDING','REJECTED') NOT NULL,
    decision        ENUM('APPROVED','PENDING','REJECTED') NOT NULL,
    reviewer_type   ENUM('MANAGER','MODERATOR','USER')    NOT NULL,
    reviewer_id     BIGINT       NOT NULL,
    reviewed_at     DATETIME(6)  NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_photo_reviews_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB;

CREATE INDEX idx_photo_reviews_reviewed_at ON photo_reviews (reviewed_at, id);
CREATE INDEX idx_photo_reviews_image ON photo_reviews (image_id);
CREATE INDEX idx_photo_reviews_user ON photo_reviews (user_id);

-- 3. complaints: what was reported. Every existing complaint is about a member (PROFILE). A CHAT_PHOTO complaint
--    names the reported message (no foreign key: the conversation and its messages can be deleted later, the
--    complaint and its evidence copy stay). One report per reporter and photo.
ALTER TABLE complaints
    ADD COLUMN category   ENUM('CHAT_PHOTO','PROFILE') NOT NULL DEFAULT 'PROFILE',
    ADD COLUMN message_id BIGINT NULL,
    ADD CONSTRAINT uk_complaints_reporter_message UNIQUE (complainant_id, message_id);

CREATE INDEX idx_complaints_category_date ON complaints (category, complaint_date);
