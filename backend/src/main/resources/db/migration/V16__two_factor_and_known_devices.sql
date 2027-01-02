-- V16 (2027-01-02): two-step verification and the end of the e-mail-wide login lockout. Additive, except that staff
-- refresh tokens are revoked: staff must log in once more, because two-step verification is now mandatory for them.
-- Accounts are named by table and id, as in refresh_tokens; there is no foreign key across three tables, so the
-- application removes these rows with the account.

-- secret: the authenticator key, encrypted by the application. enabled_at NULL: set up but not confirmed yet.
-- last_step: the time step of the last accepted code, so no code works twice.
CREATE TABLE two_factor (
    account_type ENUM('MANAGER','MODERATOR','USER') NOT NULL,
    account_id BIGINT NOT NULL,
    secret VARCHAR(255) NOT NULL,
    last_step BIGINT NOT NULL DEFAULT 0,
    enabled_at DATETIME(6) NULL,
    PRIMARY KEY (account_type, account_id)
);

-- One row per unused one-time recovery code (SHA-256 of 50 random bits); deleted when used.
CREATE TABLE two_factor_recovery_codes (
    account_type ENUM('MANAGER','MODERATOR','USER') NOT NULL,
    account_id BIGINT NOT NULL,
    code_hash CHAR(64) NOT NULL,
    PRIMARY KEY (account_type, account_id, code_hash)
);

-- A login that gave the right password and still owes a second step. Lives ten minutes.
CREATE TABLE login_challenges (
    token_hash CHAR(64) NOT NULL PRIMARY KEY,
    account_type ENUM('MANAGER','MODERATOR','USER') NOT NULL,
    account_id BIGINT NOT NULL,
    token_version INT NOT NULL,
    step ENUM('EMAIL_CODE','TOTP','TOTP_SETUP') NOT NULL,
    code_hash CHAR(64) NULL,
    attempts INT NOT NULL DEFAULT 0,
    expires_at DATETIME(6) NOT NULL,
    INDEX idx_login_challenges_account (account_type, account_id),
    INDEX idx_login_challenges_expiry (expires_at)
);

-- Browsers that completed a login (a random cookie value, stored as SHA-256). Somebody guessing passwords elsewhere
-- cannot get in the way of a login from one of these.
CREATE TABLE known_devices (
    token_hash CHAR(64) NOT NULL,
    account_type ENUM('MANAGER','MODERATOR','USER') NOT NULL,
    account_id BIGINT NOT NULL,
    expires_at DATETIME(6) NOT NULL,
    PRIMARY KEY (token_hash, account_type, account_id),
    INDEX idx_known_devices_account (account_type, account_id),
    INDEX idx_known_devices_expiry (expires_at)
);

UPDATE refresh_tokens SET revoked = b'1' WHERE account_type IN ('MODERATOR', 'MANAGER');
