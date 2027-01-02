-- Profile verification: a selfie in a pose the server picks, compared with the profile photos by a moderator.

ALTER TABLE users
    ADD COLUMN verified_at DATETIME(6) NULL;

-- One row for each attempt. The selfie is there only while it waits: its URL is cleared and its file deleted with the
-- decision.
CREATE TABLE profile_verifications (
    id               BIGINT       NOT NULL AUTO_INCREMENT,
    user_id          BIGINT       NOT NULL,
    status           ENUM('APPROVED','PENDING','REJECTED','STARTED') NOT NULL,
    pose             ENUM('HAND_ON_CHIN','HAND_ON_HEAD','PEACE_SIGN','THREE_FINGERS','THUMBS_UP','TOUCH_EAR') NOT NULL,
    started_at       DATETIME(6)  NOT NULL,
    selfie_url       VARCHAR(255) NULL,
    submitted_at     DATETIME(6)  NULL,
    rejection_reason ENUM('DIFFERENT_PERSON','FACE_NOT_VISIBLE','NOT_A_LIVE_PHOTO','WRONG_POSE') NULL,
    reviewer_type    ENUM('MANAGER','MODERATOR','USER') NULL,
    reviewer_id      BIGINT       NULL,
    decided_at       DATETIME(6)  NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uk_profile_verifications_selfie (selfie_url),
    KEY idx_profile_verifications_user (user_id, id),
    KEY idx_profile_verifications_queue (status, submitted_at, id),
    CONSTRAINT fk_profile_verifications_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB;

ALTER TABLE notifications
    MODIFY COLUMN type ENUM('NEW_LIKE','NEW_MATCH','NEW_MESSAGE','PHOTO_REJECTED','VERIFICATION_APPROVED','VERIFICATION_REJECTED') NOT NULL;
