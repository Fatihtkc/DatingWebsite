-- V1: baseline schema, exactly as Hibernate 6.6 (MySQLDialect, MySQL 8.0, Spring Boot naming strategies)
-- generates it from the JPA entities as of 2026-11-22. Generated, not hand-written, so constraint and
-- foreign-key names match those Hibernate created in existing databases (spring.jpa.hibernate.ddl-auto=update).
--
-- * Existing databases do NOT run this script: Flyway baselines them at version 1
--   (spring.flyway.baseline-on-migrate=true). See docs/database/flyway.md.
-- * New, empty databases (developers, tests, new environments) are created from it.
--
-- Never edit this file after it has been applied anywhere: add a new V<n>__description.sql instead.
-- Known issues mirrored on purpose (fixed by later migrations, not here): several varchar(255) columns are
-- shorter than their DTO limits (messages.content, complaints.reason, users.hobbies, ...), and
-- user_likes carries the same unique constraint twice.

    create table complaint_images (
        complaint_id bigint,
        id bigint not null auto_increment,
        image_url varchar(255),
        primary key (id)
    ) engine=InnoDB;

    create table complaints (
        complainant_id bigint,
        complained_id bigint,
        complaint_date datetime(6),
        id bigint not null auto_increment,
        reason varchar(255),
        primary key (id)
    ) engine=InnoDB;

    create table conversations (
        user1has_unread bit,
        user2has_unread bit,
        created_at datetime(6) not null,
        id bigint not null auto_increment,
        last_message_at datetime(6),
        user1_id bigint not null,
        user2_id bigint not null,
        primary key (id)
    ) engine=InnoDB;

    create table email_verifications (
        expires_at datetime(6) not null,
        id bigint not null auto_increment,
        verified_at datetime(6) not null,
        email varchar(254) not null,
        primary key (id)
    ) engine=InnoDB;

    create table login_attempts (
        successful bit not null,
        attempted_at datetime(6) not null,
        id bigint not null auto_increment,
        identifier varchar(255) not null,
        identifier_type varchar(255) not null,
        primary key (id)
    ) engine=InnoDB;

    create table managers (
        birth_date date,
        start_date date,
        id bigint not null auto_increment,
        email varchar(255) not null,
        first_name varchar(255),
        image_url varchar(255),
        last_name varchar(255),
        password varchar(255),
        phone varchar(255) not null,
        role enum ('MANAGER','MODERATOR','USER'),
        primary key (id)
    ) engine=InnoDB;

    create table matches (
        id bigint not null auto_increment,
        matched_at datetime(6),
        user1_id bigint not null,
        user2_id bigint not null,
        primary key (id)
    ) engine=InnoDB;

    create table messages (
        is_image bit not null,
        is_read bit not null,
        conversation_id bigint not null,
        id bigint not null auto_increment,
        sender_id bigint not null,
        sent_at datetime(6) not null,
        content varchar(255) not null,
        primary key (id)
    ) engine=InnoDB;

    create table moderators (
        birth_date date,
        start_date date,
        id bigint not null auto_increment,
        email varchar(255) not null,
        first_name varchar(255),
        image_url varchar(255),
        last_name varchar(255),
        password varchar(255),
        phone varchar(255) not null,
        role enum ('MANAGER','MODERATOR','USER'),
        primary key (id)
    ) engine=InnoDB;

    create table notification_settings (
        like_notifications_enabled bit not null,
        match_notifications_enabled bit not null,
        message_notifications_enabled bit not null,
        user_id bigint not null,
        fcm_token varchar(255),
        constraint uk_notification_settings_user primary key (user_id)
    ) engine=InnoDB;

    create table notifications (
        is_read bit not null,
        created_at datetime(6) not null,
        id bigint not null auto_increment,
        recipient_id bigint not null,
        related_entity_id bigint,
        body varchar(255),
        title varchar(255),
        type enum ('NEW_LIKE','NEW_MATCH','NEW_MESSAGE') not null,
        primary key (id)
    ) engine=InnoDB;

    create table otp_codes (
        attempts integer not null,
        expiry datetime(6) not null,
        id bigint not null auto_increment,
        code varchar(64) not null,
        email varchar(255) not null,
        purpose enum ('EMAIL_VERIFICATION','PASSWORD_RESET','PHONE_VERIFICATION') not null,
        primary key (id)
    ) engine=InnoDB;

    create table refresh_tokens (
        revoked bit not null,
        created_at datetime(6) not null,
        expiry_date datetime(6) not null,
        id bigint not null auto_increment,
        token_hash varchar(64) not null,
        family_id varchar(255) not null,
        subject varchar(255) not null,
        primary key (id)
    ) engine=InnoDB;

    create table token (
        expiry_date datetime(6),
        user_id bigint not null,
        hash_token varchar(255) not null,
        type enum ('PASSWORD_RESET'),
        primary key (hash_token)
    ) engine=InnoDB;

    create table user_blocks (
        blocked_at datetime(6),
        blocked_id bigint not null,
        blocker_id bigint not null,
        id bigint not null auto_increment,
        primary key (id)
    ) engine=InnoDB;

    create table user_images (
        id bigint not null auto_increment,
        user_id bigint not null,
        image_url varchar(255) not null,
        moderation_status enum ('APPROVED','PENDING','REJECTED') not null,
        primary key (id)
    ) engine=InnoDB;

    create table user_likes (
        id bigint not null auto_increment,
        liked_at datetime(6),
        liked_id bigint,
        liker_id bigint,
        primary key (id)
    ) engine=InnoDB;

    create table users (
        approved bit not null,
        banned bit not null,
        birth_date date,
        confirmed bit not null,
        height float(53),
        personality_score integer not null,
        id bigint not null auto_increment,
        username varchar(50) not null,
        first_name varchar(100),
        last_name varchar(100),
        age_preference varchar(255),
        distance_preference varchar(255),
        email varchar(255) not null,
        favorite_music varchar(255),
        hobbies varchar(255),
        location varchar(255),
        password varchar(255) not null,
        weekend_plans varchar(255),
        alcohol enum ('NEVER','NO_PREFERENCE','REGULARLY','SOMETIMES'),
        body_type enum ('ATHLETIC','AVERAGE','HEAVY','NO_PREFERENCE','SLIM'),
        diet enum ('FLEXITARIAN','NO_PREFERENCE','OMNIVORE','OTHER','PESCATARIAN','VEGAN','VEGETARIAN'),
        gender enum ('FEMALE','MALE','OTHER'),
        location_point POINT SRID 4326 not null,
        relationship_type enum ('CASUAL_DATING','FRIENDSHIP','NO_PREFERENCE','SERIOUS_RELATIONSHIP'),
        role enum ('MANAGER','MODERATOR','USER'),
        shorter_bio longtext,
        smoke enum ('NON_SMOKER','NO_PREFERENCE','OCCASIONAL','REGULAR','TRYING_TO_QUIT'),
        primary key (id)
    ) engine=InnoDB;

    create index idx_complaint_image_complaint_id_id 
       on complaint_images (complaint_id, id);

    create index idx_complaint_date_id 
       on complaints (complaint_date, id);

    create index idx_complaint_complainant 
       on complaints (complainant_id);

    create index idx_complaint_complained 
       on complaints (complained_id);

    alter table conversations 
       add constraint uk_conversation_users unique (user1_id, user2_id);

    alter table email_verifications 
       add constraint uk_email_verification_email unique (email);

    create index idx_login_attempt_identifier_success_time 
       on login_attempts (identifier, successful, attempted_at);

    alter table managers 
       add constraint UK9t1pttj95csyjl4it8lxgl7jj unique (email);

    alter table managers 
       add constraint UKswrj50u5pdxlks1jh54175n38 unique (phone);

    create index idx_match_user1 
       on matches (user1_id);

    create index idx_match_user2 
       on matches (user2_id);

    alter table matches 
       add constraint UKlaifwukyn7lldm3525uats6wi unique (user1_id, user2_id);

    create index idx_message_conversation_sent_at 
       on messages (conversation_id, sent_at);

    alter table moderators 
       add constraint UK97fmhw4ymusmxlnofbsf12q9x unique (email);

    alter table moderators 
       add constraint UKq4aemt0j4v89r2omfdc99rklj unique (phone);

    create index idx_notification_recipient_created_at 
       on notifications (recipient_id, created_at);

    create index idx_notification_recipient_read 
       on notifications (recipient_id, is_read);

    alter table otp_codes 
       add constraint uk_otp_email_purpose unique (email, purpose);

    create index idx_refresh_token_subject 
       on refresh_tokens (subject);

    create index idx_refresh_token_family 
       on refresh_tokens (family_id);

    create index idx_refresh_token_expiry 
       on refresh_tokens (expiry_date);

    alter table refresh_tokens 
       add constraint uk_refresh_token_hash unique (token_hash);

    create index idx_blocked_id 
       on user_blocks (blocked_id);

    alter table user_blocks 
       add constraint uk_user_block unique (blocker_id, blocked_id);

    create index idx_user_image_user_id_id 
       on user_images (user_id, id);

    create index idx_user_like_liker 
       on user_likes (liker_id);

    create index idx_user_like_liked 
       on user_likes (liked_id);

    alter table user_likes 
       add constraint uk_user_like unique (liker_id, liked_id);

    alter table user_likes 
       add constraint idx_user_like_liker_liked unique (liker_id, liked_id);

    alter table users 
       add constraint UKr43af9ap4edm43mmtq01oddj6 unique (username);

    alter table users 
       add constraint UK6dotkott2kjsp8vw4d0m25fb7 unique (email);

    alter table complaint_images 
       add constraint FKr54r4kd3nsre6gf9hhhqgiwde 
       foreign key (complaint_id) 
       references complaints (id);

    alter table complaints 
       add constraint FKdslo86yhaf654rli2g96sol2e 
       foreign key (complainant_id) 
       references users (id);

    alter table complaints 
       add constraint FKdb8c9bai4ixco2yy0xlqqru57 
       foreign key (complained_id) 
       references users (id);

    alter table conversations 
       add constraint FK8wv0rmd8jb3cqcbyng15ubrmk 
       foreign key (user1_id) 
       references users (id);

    alter table conversations 
       add constraint FKe7w0k1xem21pp85wxh5moodnk 
       foreign key (user2_id) 
       references users (id);

    alter table matches 
       add constraint FKow9p2p6lb04rmjphffgyc48y 
       foreign key (user1_id) 
       references users (id);

    alter table matches 
       add constraint FKgxaf471cy6rk84ux6avpw5vb0 
       foreign key (user2_id) 
       references users (id);

    alter table messages 
       add constraint FKt492th6wsovh1nush5yl5jj8e 
       foreign key (conversation_id) 
       references conversations (id);

    alter table messages 
       add constraint FK4ui4nnwntodh6wjvck53dbk9m 
       foreign key (sender_id) 
       references users (id);

    alter table notification_settings 
       add constraint FKmh6alfw96lc851ea0snhijfk 
       foreign key (user_id) 
       references users (id);

    alter table notifications 
       add constraint FKqqnsjxlwleyjbxlmm213jaj3f 
       foreign key (recipient_id) 
       references users (id);

    alter table token 
       add constraint FKj8rfw4x0wjjyibfqq566j4qng 
       foreign key (user_id) 
       references users (id);

    alter table user_blocks 
       add constraint FK7k3mfgb03bnmwh81vqb1u5h80 
       foreign key (blocked_id) 
       references users (id);

    alter table user_blocks 
       add constraint FKgvu85oyjrfafwttb7iphgmm0v 
       foreign key (blocker_id) 
       references users (id);

    alter table user_images 
       add constraint FKl1lf9kxrd8ybmovqsxcuxhw42 
       foreign key (user_id) 
       references users (id);

    alter table user_likes 
       add constraint FKrx3awltkyuhawtbd2aswqaxxw 
       foreign key (liked_id) 
       references users (id);

    alter table user_likes 
       add constraint FKo85dbqtsgh4acxgu08k4b8wbj 
       foreign key (liker_id) 
       references users (id);
