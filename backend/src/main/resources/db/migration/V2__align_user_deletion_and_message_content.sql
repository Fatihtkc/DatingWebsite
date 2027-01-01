
-- A9: Align message content length with SendMessageDTO validation.
ALTER TABLE messages
    MODIFY COLUMN content VARCHAR(2000) NOT NULL;


-- A10: Delete conversations when either participant is deleted.
ALTER TABLE conversations
    DROP FOREIGN KEY FK8wv0rmd8jb3cqcbyng15ubrmk,
    DROP FOREIGN KEY FKe7w0k1xem21pp85wxh5moodnk;

ALTER TABLE conversations
    ADD CONSTRAINT fk_conversations_user1_cascade
        FOREIGN KEY (user1_id) REFERENCES users(id)
        ON DELETE CASCADE,
    ADD CONSTRAINT fk_conversations_user2_cascade
        FOREIGN KEY (user2_id) REFERENCES users(id)
        ON DELETE CASCADE;


-- Delete messages when their sender is deleted.
-- Also delete messages when their conversation is deleted.
ALTER TABLE messages
    DROP FOREIGN KEY FK4ui4nnwntodh6wjvck53dbk9m,
    DROP FOREIGN KEY FKt492th6wsovh1nush5yl5jj8e;

ALTER TABLE messages
    ADD CONSTRAINT fk_messages_sender_cascade
        FOREIGN KEY (sender_id) REFERENCES users(id)
        ON DELETE CASCADE,
    ADD CONSTRAINT fk_messages_conversation_cascade
        FOREIGN KEY (conversation_id) REFERENCES conversations(id)
        ON DELETE CASCADE;


-- Notifications
ALTER TABLE notifications
    DROP FOREIGN KEY FKqqnsjxlwleyjbxlmm213jaj3f;

ALTER TABLE notifications
    ADD CONSTRAINT fk_notifications_recipient_cascade
        FOREIGN KEY (recipient_id) REFERENCES users(id)
        ON DELETE CASCADE;


-- Notification settings
ALTER TABLE notification_settings
    DROP FOREIGN KEY FKmh6alfw96lc851ea0snhijfk;

ALTER TABLE notification_settings
    ADD CONSTRAINT fk_notification_settings_user_cascade
        FOREIGN KEY (user_id) REFERENCES users(id)
        ON DELETE CASCADE;


-- Tokens
ALTER TABLE token
    DROP FOREIGN KEY FKj8rfw4x0wjjyibfqq566j4qng;

ALTER TABLE token
    ADD CONSTRAINT fk_token_user_cascade
        FOREIGN KEY (user_id) REFERENCES users(id)
        ON DELETE CASCADE;


-- User blocks
ALTER TABLE user_blocks
    DROP FOREIGN KEY FK7k3mfgb03bnmwh81vqb1u5h80,
    DROP FOREIGN KEY FKgvu85oyjrfafwttb7iphgmm0v;

ALTER TABLE user_blocks
    ADD CONSTRAINT fk_user_blocks_blocked_cascade
        FOREIGN KEY (blocked_id) REFERENCES users(id)
        ON DELETE CASCADE,
    ADD CONSTRAINT fk_user_blocks_blocker_cascade
        FOREIGN KEY (blocker_id) REFERENCES users(id)
        ON DELETE CASCADE;


-- Preserve complaints and anonymize deleted user references.
ALTER TABLE complaints
    DROP FOREIGN KEY FKdb8c9bai4ixco2yy0xlqqru57,
    DROP FOREIGN KEY FKdslo86yhaf654rli2g96sol2e;

ALTER TABLE complaints
    ADD CONSTRAINT fk_complaints_complained_set_null
        FOREIGN KEY (complained_id) REFERENCES users(id)
        ON DELETE SET NULL ON UPDATE CASCADE,
    ADD CONSTRAINT fk_complaints_complainant_set_null
        FOREIGN KEY (complainant_id) REFERENCES users(id)
        ON DELETE SET NULL ON UPDATE CASCADE;
-- User images: delete profile image records with their owner.
ALTER TABLE user_images
    DROP FOREIGN KEY FKl1lf9kxrd8ybmovqsxcuxhw42;

ALTER TABLE user_images
    ADD CONSTRAINT fk_user_images_user_cascade
        FOREIGN KEY (user_id) REFERENCES users(id)
        ON DELETE CASCADE;


-- Matches: delete matches when either participant is deleted.
ALTER TABLE matches
    DROP FOREIGN KEY FKow9p2p6lb04rmjphffgyc48y,
    DROP FOREIGN KEY FKgxaf471cy6rk84ux6avpw5vb0;

ALTER TABLE matches
    ADD CONSTRAINT fk_matches_user1_cascade
        FOREIGN KEY (user1_id) REFERENCES users(id)
        ON DELETE CASCADE,
    ADD CONSTRAINT fk_matches_user2_cascade
        FOREIGN KEY (user2_id) REFERENCES users(id)
        ON DELETE CASCADE;


-- Likes: delete likes when either participant is deleted.
ALTER TABLE user_likes
    DROP FOREIGN KEY FKrx3awltkyuhawtbd2aswqaxxw,
    DROP FOREIGN KEY FKo85dbqtsgh4acxgu08k4b8wbj;

ALTER TABLE user_likes
    ADD CONSTRAINT fk_user_likes_liked_cascade
        FOREIGN KEY (liked_id) REFERENCES users(id)
        ON DELETE CASCADE,
    ADD CONSTRAINT fk_user_likes_liker_cascade
        FOREIGN KEY (liker_id) REFERENCES users(id)
        ON DELETE CASCADE;