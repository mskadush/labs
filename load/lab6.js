import http from 'k6/http';
import { SharedArray } from 'k6/data';

// Rows "consumerId,transactionId" from: see README, Lab 6.
const rows = new SharedArray('txns', () => open('/scripts/lab6-transactions.csv').trim().split('\n').map((l) => l.split(',')));
const ENDPOINT = __ENV.ENDPOINT || '/disputes';   // or /disputes/sync
const BASE = __ENV.BASE || 'http://host.docker.internal:8080';

export const options = { scenarios: { spike: { executor: 'ramping-arrival-rate', startRate: 10,
  timeUnit: '1s', preAllocatedVUs: 1000, stages: [
    { target: 1000, duration: '10s' }, { target: 1000, duration: '1m' }, { target: 0, duration: '10s' } ] } } };

export default function () {
  const [consumerId, transactionId] = rows[Math.floor(Math.random() * rows.length)];
  http.post(BASE + ENDPOINT, JSON.stringify({ consumerId: Number(consumerId), transactionId: Number(transactionId) }),
    { headers: { 'Content-Type': 'application/json', 'Idempotency-Key': crypto.randomUUID() } });
}
