-- Per-user Google accounts.
ALTER TABLE users ADD COLUMN email VARCHAR(255) NULL;
ALTER TABLE users ADD COLUMN google_sub VARCHAR(64) NULL;
CREATE UNIQUE INDEX uq_users_google_sub ON users(google_sub);
CREATE UNIQUE INDEX uq_users_email ON users(email);
