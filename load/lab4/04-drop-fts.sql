-- Back to the "before" state for the write-cost comparison (dropping the column drops its index too).
ALTER TABLE disputes DROP COLUMN IF EXISTS search;
