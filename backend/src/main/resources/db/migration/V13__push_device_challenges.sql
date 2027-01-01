-- V13 (FCM device ownership): a browser proves it holds an FCM registration before that token is bound to an
-- account. The server sends a one-time code to the token by push; only the browser behind the push subscription
-- receives it and sends it back. Knowing a token (for example one leaked from another member's browser) is no
-- longer enough to take that device over. Additive.
--
-- One pending challenge per member and token; the code is stored as its SHA-256 only; it expires after minutes.
CREATE TABLE push_device_challenges (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    user_id     BIGINT      NOT NULL,
    token_hash  VARCHAR(64) NOT NULL,
    code_hash   VARCHAR(64) NOT NULL,
    expires_at  DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_push_device_challenges_user_token UNIQUE (user_id, token_hash),
    CONSTRAINT fk_push_device_challenges_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB;

CREATE INDEX idx_push_device_challenges_expires ON push_device_challenges (expires_at);
