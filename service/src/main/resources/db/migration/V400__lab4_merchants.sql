-- Lab 4: the merchant names the trigram search runs over, and the extension it needs.
-- The tsvector column `search` and its GIN index are NOT here: the experiment creates them by hand
-- (load/lab4/02-fts.sql) so the update load can be measured before and after.
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE TABLE IF NOT EXISTS merchants (id bigint PRIMARY KEY, name text NOT NULL);
