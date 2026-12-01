-- The rule. Run the steps by hand, one at a time, and watch each result.
CREATE UNIQUE INDEX one_open_dispute ON disputes (consumer_id, transaction_id) WHERE status <> 'CLOSED';

-- Pick a transaction that already has an open dispute, then try a second one: expect 23505 unique_violation.
-- SELECT id, transaction_id, consumer_id, merchant_id FROM disputes WHERE status = 'OPEN' LIMIT 1;
-- INSERT INTO disputes (transaction_id, consumer_id, merchant_id, status, created_at, updated_at)
--   VALUES (:t, :c, :m, 'OPEN', now(), now());
-- Close it, insert again (succeeds); reopen the closed row (fails while the new one is open):
-- UPDATE disputes SET status = 'CLOSED' WHERE id = :id;
-- UPDATE disputes SET status = 'OPEN' WHERE id = :id;
-- The same through the service:
--   curl -XPOST 'localhost:8080/disputes?transactionId=T&consumerId=C&merchantId=M'   -> 409 on the second call
--   curl -XPOST 'localhost:8080/disputes/ID/status?status=CLOSED'
