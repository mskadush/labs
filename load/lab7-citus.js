import http from 'k6/http';
// Single-shard route and fan-out route side by side; compare their p95 in Grafana.
const url = 'http://host.docker.internal:8080/lab7';
const duration = __ENV.DURATION || '60s';
export const options = {
  scenarios: {
    single_shard: { executor: 'constant-arrival-rate', rate: Number(__ENV.RATE_SINGLE || 200), timeUnit: '1s',
      duration, preAllocatedVUs: 50, maxVUs: 200, exec: 'singleShard' },
    fan_out: { executor: 'constant-arrival-rate', rate: Number(__ENV.RATE_FANOUT || 50), timeUnit: '1s',
      duration, preAllocatedVUs: 50, maxVUs: 200, exec: 'fanOut' },
  },
};
export function singleShard() { http.get(`${url}/consumers/${Math.floor(Math.random() * 200000)}/disputes`); }
export function fanOut() { http.get(`${url}/merchants/${Math.floor(Math.random() * 5000)}/disputes?status=OPEN`); }
