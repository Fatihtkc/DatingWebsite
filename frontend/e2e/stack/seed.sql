-- E2E seed for the throwaway soulm_e2e database (stack.ps1 fills in the BCrypt hashes). Synthetic people only.
-- Staff accounts cannot be created through the API (the first manager has nobody to hire them), so they are
-- inserted here, each with its account_emails row like the application writes.

INSERT INTO managers (email, phone, password, role, first_name, last_name, start_date)
VALUES ('e2e-manager@soulm.test', '+905550000901', '{MANAGER_HASH}', 'MANAGER', 'Mira', 'Manager', '2025-01-06');
INSERT INTO account_emails (email, account_type, account_id) SELECT email, 'MANAGER', id FROM managers WHERE email = 'e2e-manager@soulm.test';

INSERT INTO moderators (email, phone, password, role, first_name, last_name, start_date)
VALUES ('e2e-moderator@soulm.test', '+905550000902', '{MODERATOR_HASH}', 'MODERATOR', 'Oscar', 'Moderator', '2025-03-03');
INSERT INTO account_emails (email, account_type, account_id) SELECT email, 'MODERATOR', id FROM moderators WHERE email = 'e2e-moderator@soulm.test';

-- Members around central Istanbul (a few hundred metres apart). Selin still waits for approval.
INSERT INTO users (username, email, password, first_name, last_name, birth_date, gender, height, relationship_type,
                   shorter_bio, hobbies, location, approved, banned, confirmed, personality_score, role, location_point)
VALUES
  ('ayla_e2e',  'e2e-ayla@soulm.test',  '{MEMBER_HASH}', 'Ayla',  'Demir',  '1995-04-12', 'FEMALE', 168, 'SERIOUS_RELATIONSHIP',
   'Coffee, long walks by the Bosphorus and too many books.', 'Reading, photography, swimming', 'Istanbul', b'1', b'0', b'0', 0, 'USER',
   ST_SRID(POINT(28.978, 41.008), 4326)),
  ('deniz_e2e', 'e2e-deniz@soulm.test', '{MEMBER_HASH}', 'Deniz', 'Kaya',   '1993-09-30', 'MALE',   182, 'SERIOUS_RELATIONSHIP',
   'Weekend cyclist and amateur cook. Always up for a new restaurant.', 'Cycling, cooking, jazz', 'Istanbul', b'1', b'0', b'0', 0, 'USER',
   ST_SRID(POINT(28.981, 41.010), 4326)),
  ('kerem_e2e', 'e2e-kerem@soulm.test', '{MEMBER_HASH}', 'Kerem', 'Aksoy',  '1990-01-20', 'MALE',   177, 'CASUAL_DATING',
   'Board games and bad puns.', 'Board games, hiking', 'Istanbul', b'1', b'0', b'0', 0, 'USER',
   ST_SRID(POINT(28.975, 41.006), 4326)),
  ('selin_e2e', 'e2e-selin@soulm.test', '{MEMBER_HASH}', 'Selin', 'Yilmaz', '1997-06-02', 'FEMALE', 165, 'FRIENDSHIP',
   'New in town and looking to meet people.', 'Yoga, painting', 'Istanbul', b'0', b'0', b'0', 0, 'USER',
   ST_SRID(POINT(28.979, 41.009), 4326));
INSERT INTO account_emails (email, account_type, account_id) SELECT email, 'USER', id FROM users WHERE email LIKE 'e2e-%@soulm.test';
