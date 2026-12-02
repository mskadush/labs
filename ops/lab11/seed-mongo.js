// 100k disputes with the same mix as the Postgres seed; ids and the `open` flag as the app expects.
let batch = [];
for (let i = 1; i <= 100000; i++) {
  const r = Math.random();
  const status = r < 0.10 ? 'OPEN' : r < 0.15 ? 'WITH_MERCHANT' : r < 0.30 ? 'RESOLVED' : 'CLOSED';
  batch.push({ id: i, transaction_id: i, consumer_id: Math.floor(Math.random() * 200000),
    merchant_id: Math.floor(Math.random() * 5000), status, open: status !== 'CLOSED', version: 0,
    notes: 'note ' + i, created_at: new Date(Date.now() - Math.random() * 365 * 864e5), updated_at: new Date() });
  if (batch.length === 10000) { db.disputes.insertMany(batch); batch = []; }
}
