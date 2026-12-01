import http from 'k6/http';
// Inserts at merchant 1. -e MODE=none|single|slots|async, -e SPREAD=true spreads over all merchants.
const mode = __ENV.MODE || 'single';
const spread = __ENV.SPREAD === 'true';
export const options = {
  scenarios: { ramp: { executor: 'ramping-arrival-rate', startRate: 100, timeUnit: '1s',
    preAllocatedVUs: 200, maxVUs: 800, stages: [
      { target: 250, duration: '30s' }, { target: 500, duration: '30s' },
      { target: 1000, duration: '30s' }, { target: 2000, duration: '30s' } ] } },
};
export default function () {
  const merchant = spread ? Math.floor(Math.random() * 5000) : 1;
  http.post(`http://host.docker.internal:8080/lab7/disputes?merchant=${merchant}&mode=${mode}`);
}
