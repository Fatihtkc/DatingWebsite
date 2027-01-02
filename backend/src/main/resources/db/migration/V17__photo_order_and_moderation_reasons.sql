-- V17 (2027-01-02): own photos one at a time, and a fixed reason for every moderation decision. Additive: no row is
-- deleted; existing decisions keep NULL reasons because none was recorded.

-- 1. user_images: the owner's order (0 is the main photo). Existing photos keep the order they were shown in (by id).
ALTER TABLE user_images
    ADD COLUMN sort_order       INT NOT NULL DEFAULT 0,
    ADD COLUMN rejection_reason ENUM('CONTACT_DETAILS','LOW_QUALITY','MINOR_IN_PHOTO','NO_CLEAR_FACE','NUDITY','OTHER','SOMEONE_ELSE','VIOLENCE') NULL;

UPDATE user_images i
JOIN (SELECT id, ROW_NUMBER() OVER (PARTITION BY user_id ORDER BY id) - 1 AS position FROM user_images) o ON o.id = i.id
SET i.sort_order = o.position;

ALTER TABLE photo_reviews
    ADD COLUMN reason ENUM('CONTACT_DETAILS','LOW_QUALITY','MINOR_IN_PHOTO','NO_CLEAR_FACE','NUDITY','OTHER','SOMEONE_ELSE','VIOLENCE') NULL;

-- 2. users: why the account is banned now (NULL when it is not, or when it was banned before reasons existed).
ALTER TABLE users
    ADD COLUMN ban_reason ENUM('FAKE_PROFILE','HARASSMENT','INAPPROPRIATE_CONTENT','OTHER','SCAM','SPAM','UNDERAGE') NULL;

-- 3. account_decisions: one row per approval, ban and lifted ban that changed an account. Goes with the account, like
--    photo_reviews.
CREATE TABLE account_decisions (
    id            BIGINT      NOT NULL AUTO_INCREMENT,
    user_id       BIGINT      NOT NULL,
    decision      ENUM('APPROVED','BANNED','BAN_LIFTED') NOT NULL,
    reason        ENUM('FAKE_PROFILE','HARASSMENT','INAPPROPRIATE_CONTENT','OTHER','SCAM','SPAM','UNDERAGE') NULL,
    reviewer_type ENUM('MANAGER','MODERATOR','USER') NOT NULL,
    reviewer_id   BIGINT      NOT NULL,
    decided_at    DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_account_decisions_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB;

CREATE INDEX idx_account_decisions_user ON account_decisions (user_id, id);
CREATE INDEX idx_account_decisions_decided_at ON account_decisions (decided_at, id);

-- 4. complaints: the outcome of a resolved complaint. resolution_note stays for complaints resolved earlier.
ALTER TABLE complaints
    ADD COLUMN resolution ENUM('ACTION_TAKEN','DUPLICATE','NOT_ENOUGH_EVIDENCE','NO_VIOLATION') NULL;

-- 5. notifications: a member is told that a photo was rejected, and why.
ALTER TABLE notifications
    MODIFY COLUMN type ENUM('NEW_LIKE','NEW_MATCH','NEW_MESSAGE','PHOTO_REJECTED') NOT NULL;
