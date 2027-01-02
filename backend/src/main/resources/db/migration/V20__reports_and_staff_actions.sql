-- Reports for managers. Accounts and photos from before this migration keep NULL: nobody knows when they were created.
ALTER TABLE users
    ADD COLUMN created_at DATETIME(6) NULL;

ALTER TABLE user_images
    ADD COLUMN uploaded_at DATETIME(6) NULL;

-- Who hired, changed or removed a staff account, or reset somebody's two-step verification. Names are copied, because
-- the accounts may be gone later; a member's name is not stored. actor_id is NULL for the server itself (first manager).
CREATE TABLE staff_actions (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    action      ENUM('EMAIL_CHANGED','HIRED','REMOVED','TWO_FACTOR_RESET','UPDATED') NOT NULL,
    target_type ENUM('MANAGER','MODERATOR','USER') NOT NULL,
    target_id   BIGINT      NOT NULL,
    target_name VARCHAR(255) NULL,
    actor_id    BIGINT      NULL,
    actor_name  VARCHAR(255) NULL,
    done_at     DATETIME(6) NOT NULL,
    PRIMARY KEY (id)
) ENGINE = InnoDB;
