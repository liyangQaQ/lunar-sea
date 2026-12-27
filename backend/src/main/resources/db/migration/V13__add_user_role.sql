-- V13: account roles for gallery administration.
-- Every existing and future account defaults to USER. The single existing
-- personal library account (username "liyang") is promoted to ADMIN here.
-- The role is stored in the database, so changing the username later does not
-- remove the permission; runtime admin checks always read the persisted role.

ALTER TABLE users
    ADD COLUMN role VARCHAR(16) NOT NULL DEFAULT 'USER';

ALTER TABLE users
    ADD CONSTRAINT users_role_check CHECK (role IN ('USER', 'ADMIN'));

UPDATE users
SET role = 'ADMIN'
WHERE lower(username) = 'liyang';

COMMENT ON COLUMN users.role IS 'Account role: USER or ADMIN. ADMIN can manage the local gallery.';
