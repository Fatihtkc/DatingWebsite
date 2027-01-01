-- V9 (chat, root issue F8): read state and photo messages. Additive only; no row is deleted or loses data.
--
-- 1. messages.image_url: the stored upload (/uploads/<uuid>.jpg|png) of a photo message, written only by the
--    server's photo upload. UNIQUE, so the media access check finds the message by its file in one index lookup.
--    Older messages keep NULL: an isImage message whose content a client typed is never served as a photo.
ALTER TABLE messages ADD COLUMN image_url VARCHAR(255) NULL;
ALTER TABLE messages ADD CONSTRAINT uk_messages_image_url UNIQUE (image_url);

-- 2. Unread counts and "mark as read" filter on (conversation, is_read, sender).
CREATE INDEX idx_messages_conversation_unread ON messages (conversation_id, is_read, sender_id);

-- 3. conversations.user1has_unread / user2has_unread were never written (always NULL or false). They are
--    maintained from now on; derive them once from the messages so they agree with the unread counts.
UPDATE conversations c
SET c.user1has_unread = EXISTS (SELECT 1 FROM messages m WHERE m.conversation_id = c.id AND m.sender_id = c.user2_id AND m.is_read = FALSE),
    c.user2has_unread = EXISTS (SELECT 1 FROM messages m WHERE m.conversation_id = c.id AND m.sender_id = c.user1_id AND m.is_read = FALSE);
