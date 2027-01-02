-- A banned member may ask once per ban to have it looked at again. They cannot sign in, so the answer is e-mailed.
CREATE TABLE ban_appeals (
    id            BIGINT        NOT NULL AUTO_INCREMENT,
    user_id       BIGINT        NOT NULL,
    message       VARCHAR(1000) NOT NULL,
    status        ENUM('ACCEPTED','OPEN','REJECTED') NOT NULL,
    created_at    DATETIME(6)   NOT NULL,
    reviewer_type ENUM('MANAGER','MODERATOR','USER') NULL,
    reviewer_id   BIGINT        NULL,
    decided_at    DATETIME(6)   NULL,
    PRIMARY KEY (id),
    KEY idx_ban_appeals_user (user_id, id),
    KEY idx_ban_appeals_status (status, id),
    CONSTRAINT fk_ban_appeals_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB;
