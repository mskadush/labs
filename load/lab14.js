// Lab 14 orchestrator load (experiments 1-5): steady arrival rate against /ping, errors counted.
// Env: TARGET (base url), RATE (default 100/s), DURATION (default 3m).
// k6 stats to read: http_req_failed (errors while a replica dies, exp 2) and, in Grafana,
// the requests-per-replica panel (how long until new replicas take traffic, exp 3).
import http from 'k6/http';
import { check } from 'k6';

const target = __ENV.TARGET || 'http://localhost:8080';
export const options = {
  scenarios: {
    steady: {
      executor: 'constant-arrival-rate',
      rate: Number(__ENV.RATE || 100), timeUnit: '1s',
      duration: __ENV.DURATION || '3m',
      preAllocatedVUs: 100, maxVUs: 400,
    },
  },
};

export default function () {
  const res = http.get(`${target}/ping`, { timeout: '3s' });
  check(res, { 'status 200': (r) => r.status === 200 });
}
