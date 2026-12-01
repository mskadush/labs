import http from 'k6/http';
import { check, sleep } from 'k6';
import { SharedArray } from 'k6/data';

const rows = new SharedArray('txns', () => open('/scripts/lab6-transactions.csv').trim().split('\n').map((l) => l.split(',')));
const BASE = __ENV.BASE || 'http://host.docker.internal:8080';
const headers = (key) => ({ headers: { 'Content-Type': 'application/json', 'Idempotency-Key': key } });

export const options = { vus: 1, iterations: 1 };

function poll(ref) {
  for (let i = 0; i < 30; i++) {
    const body = http.get(`${BASE}/intake/${ref}`).json();
    if (body.status !== 'PENDING') return body;
    sleep(0.5);
  }
  return { status: 'PENDING' };
}

export default function () {
  const [consumerId, transactionId] = rows[Math.floor(Math.random() * rows.length)];
  const body = JSON.stringify({ consumerId: Number(consumerId), transactionId: Number(transactionId) });
  const key = crypto.randomUUID();

  // Double tap: the same key twice at once.
  const [a, b] = http.batch([['POST', `${BASE}/disputes`, body, headers(key)], ['POST', `${BASE}/disputes`, body, headers(key)]]);
  check(null, { 'both 202': () => a.status === 202 && b.status === 202,
                'same ref': () => a.json().ref === b.json().ref });
  check(poll(a.json().ref), { 'first request OPENED': (s) => s.status === 'OPENED' });

  // Genuine duplicate: a new key for the same transaction.
  const c = http.post(`${BASE}/disputes`, body, headers(crypto.randomUUID()));
  check(c, { 'duplicate still 202': (r) => r.status === 202 });
  check(poll(c.json().ref), { 'duplicate REJECTED': (s) => s.status === 'REJECTED' });
}
