-- The language of a member's e-mails and push messages (en, tr, de, es, fr). Kept in step with the browser's choice at every
-- login and session renewal; existing members start in English. Nothing else changes.
ALTER TABLE users ADD COLUMN language VARCHAR(2) NOT NULL DEFAULT 'en';
