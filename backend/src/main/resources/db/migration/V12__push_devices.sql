-- V12 (FCM, §14 work phase 7): one row per browser or device that receives a member's pushes, instead of one
-- token per member (notification_settings.fcm_token, where the most recently registered browser silently replaced
-- every other one). Additive: the old column stays and is still read, nothing is deleted.
--
-- token       the FCM registration token as the browser gave it (FCM sets no length limit; 1024 leaves room)
-- token_hash  SHA-256 of the token, hex: UNIQUE, so one device belongs to one member (a shared browser moves to
--             whoever turned push on last) and lookups do not index the long token itself
CREATE TABLE push_devices (
    id           BIGINT        NOT NULL AUTO_INCREMENT,
    user_id      BIGINT        NOT NULL,
    token        VARCHAR(1024) NOT NULL,
    token_hash   VARCHAR(64)   NOT NULL,
    created_at   DATETIME(6)   NOT NULL,
    last_seen_at DATETIME(6)   NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_push_devices_token_hash UNIQUE (token_hash),
    CONSTRAINT fk_push_devices_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB;

CREATE INDEX idx_push_devices_user ON push_devices (user_id, last_seen_at);

-- Every stored token becomes a device of its member. Should two members hold the same token (one shared
-- browser), the first row is kept; the next registration from that browser moves it to whoever is signed in.
INSERT IGNORE INTO push_devices (user_id, token, token_hash, created_at, last_seen_at)
SELECT user_id, fcm_token, SHA2(fcm_token, 256), NOW(6), NOW(6)
FROM notification_settings
WHERE fcm_token IS NOT NULL AND fcm_token <> '';
