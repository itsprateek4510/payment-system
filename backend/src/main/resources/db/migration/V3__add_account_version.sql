-- Account entity uses @Version (optimistic locking) but the V1 baseline had no column for it.
ALTER TABLE accounts ADD COLUMN version BIGINT NOT NULL DEFAULT 0;
