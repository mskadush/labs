ALTER TABLE disputes ADD COLUMN intake_ref uuid UNIQUE;
-- Lab 1 owns this rule; created here only so lab 6 runs alone.
CREATE UNIQUE INDEX IF NOT EXISTS one_open_dispute ON disputes (consumer_id, transaction_id) WHERE status <> 'CLOSED';
