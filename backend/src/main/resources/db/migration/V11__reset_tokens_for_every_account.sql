-- V11 (root issue F12): password-reset tokens for staff accounts too. A token now names its account the way
-- refresh tokens do (V3): the account table and the id in it, since ids repeat across users, moderators and
-- managers. Member tokens keep user_id (with its ON DELETE CASCADE from V2), staff tokens leave it NULL.
-- No row is deleted or loses data: every existing token belongs to a member, so it gets USER and its user_id.
ALTER TABLE token
    ADD COLUMN account_type ENUM('MANAGER','MODERATOR','USER') NULL,
    ADD COLUMN account_id BIGINT NULL;

UPDATE token SET account_type = 'USER', account_id = user_id WHERE account_type IS NULL;

ALTER TABLE token
    MODIFY COLUMN account_type ENUM('MANAGER','MODERATOR','USER') NOT NULL,
    MODIFY COLUMN account_id BIGINT NOT NULL,
    MODIFY COLUMN user_id BIGINT NULL;

CREATE INDEX idx_token_account ON token (account_type, account_id);
