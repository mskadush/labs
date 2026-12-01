// Lab 2 update-then-read load. Labs 5 and 6 reuse this file as it is.
// -e PORTS=18081 points every request at one instance; -e RATE / DURATION / HOST override the defaults.
import http from 'k6/http';
import { Counter } from 'k6/metrics';
const stale = new Counter('stale_reads');
const ports = (__ENV.PORTS || '18081,18082,18083').split(',');
const host = __ENV.HOST || 'host.docker.internal';
const STATUSES = ['OPEN', 'WITH_MERCHANT', 'RESOLVED'];
const pick = (xs) => xs[Math.floor(Math.random() * xs.length)];
export const options = { scenarios: { s: { executor: 'constant-arrival-rate', rate: Number(__ENV.RATE || 100),
  timeUnit: '1s', duration: __ENV.DURATION || '3m', preAllocatedVUs: 100 } } };
export default function () {
  const id = 1 + Math.floor(Math.random() * 1000);           // small hot set, so caches fill
  const [w, r] = [pick(ports), pick(ports)];
  http.get(`http://${host}:${r}/disputes/${id}`);             // warm the reader's cache
  const s = pick(STATUSES);
  http.post(`http://${host}:${w}/disputes/${id}/status`, JSON.stringify({ status: s }),
    { headers: { 'Content-Type': 'application/json' } });
  const got = http.get(`http://${host}:${r}/disputes/${id}`).json('status');
  if (got !== s) stale.add(1);
}
