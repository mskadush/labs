-- Lab 4 step 4: trigram index for typo-tolerant merchant search (the extension comes from migration V400).
CREATE INDEX IF NOT EXISTS m_name_trgm ON merchants USING gin (name gin_trgm_ops);
ANALYZE merchants;
