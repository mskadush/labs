// Lab 14 victim load (experiments 6-8): steady 100 req/s for 5 minutes against the victim service.
// Env: TARGET, RATE, DURATION; EXP (6|7|8) and AGGRESSOR (none|cpu|cache|mem|disk) become labels on every
// k6 series, so the dashboard's "victim p99 by experiment" chart can group by them.
import http from 'k6/http';

const target = __ENV.TARGET || 'http://localhost:8080';
export const options = {
  tags: { exp: __ENV.EXP || 'x', aggressor: __ENV.AGGRESSOR || 'none' },
  scenarios: {
    victim: {
      executor: 'constant-arrival-rate',
      rate: Number(__ENV.RATE || 100), timeUnit: '1s',
      duration: __ENV.DURATION || '5m',
      preAllocatedVUs: 50, maxVUs: 300,
    },
  },
};

export default function () {
  http.get(`${target}/ping`, { timeout: '3s' });
}
