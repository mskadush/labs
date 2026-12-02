// Lab 1 read, one-open insert, Lab 2 read and status write; same routes against every engine.
import http from 'k6/http';
const base = 'http://host.docker.internal:8080';
const rate = Number(__ENV.RATE || 200);
export const options = { scenarios: { s: { executor: 'constant-arrival-rate', rate, timeUnit: '1s',
  duration: __ENV.DURATION || '3m', preAllocatedVUs: 200 } } };
export default function () {
  const roll = Math.random();
  if (roll < 0.8) {
    const m = Math.floor(Math.random() * 5000);
    const to = new Date(); const from = new Date(to - 365 * 864e5);
    http.get(`${base}/merchants/${m}/disputes?status=OPEN&from=${from.toISOString()}&to=${to.toISOString()}`, { tags: { name: 'list' } });
  } else if (roll < 0.9) {
    const tx = 1e9 + Math.floor(Math.random() * 1e9);   // above the seeded ids, so no clash
    http.post(`${base}/disputes?transactionId=${tx}&consumerId=${tx % 200000}&merchantId=${tx % 5000}`, null, { tags: { name: 'open' } });
  } else {
    const id = 1 + Math.floor(Math.random() * (Number(__ENV.ROWS) || 100000));
    http.get(`${base}/disputes/${id}`, { tags: { name: 'get' } });
    http.post(`${base}/disputes/${id}/status?status=RESOLVED`, null, { tags: { name: 'status' } });
  }
}
