import http from 'k6/http';
import { check } from 'k6';
// MODE=ilike runs the naive scan; the default is full text. Run it once per mode and compare the p95 panel.
const mode = __ENV.MODE || 'fts';
const terms = ['refund', 'flight delayed', 'fraud card', 'cancelled hotel', 'double billed', 'stolen -card'];
export const options = {
  scenarios: { search: { executor: 'constant-arrival-rate', rate: Number(__ENV.RATE || 20), timeUnit: '1s',
    duration: __ENV.DURATION || '60s', preAllocatedVUs: 50, maxVUs: 200 } },
};
export default function () {
  const q = encodeURIComponent(terms[Math.floor(Math.random() * terms.length)]);
  const res = http.get(`http://host.docker.internal:8080/disputes/search?q=${q}&mode=${mode}`);
  check(res, { ok: (r) => r.status === 200 });
}
