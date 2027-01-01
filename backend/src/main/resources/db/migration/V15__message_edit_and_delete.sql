-- V15 (2026-12-22): editing and deleting one's own chat messages. Additive: no row is changed.
-- edited_at: when the sender last changed the text (NULL: never edited).
-- deleted_at: when the sender deleted the message (soft delete). The row stays, so the conversation's order, the
-- read state, the previews and complaints that name the message (complaints.message_id, V14) keep working; the
-- application clears the text and the photo reference at the same time and deletes the photo file through the
-- outbox. A reported chat photo is safe: its evidence is a separate copy (V14).
ALTER TABLE messages
    ADD COLUMN edited_at DATETIME(6) NULL,
    ADD COLUMN deleted_at DATETIME(6) NULL;
