import http from 'k6/http';
export const options = { scenarios: { ramp: { executor: 'ramping-arrival-rate', startRate: 20,
  timeUnit: '1s', preAllocatedVUs: 300, stages: [{ target: 300, duration: '3m' }] } } };
export default function () {
  const m = Math.floor(Math.random() * 5000);
  const to = new Date(); const from = new Date(to - 30 * 864e5);
  http.get(`http://host.docker.internal:8080/merchants/${m}/disputes?status=OPEN&from=${from.toISOString()}&to=${to.toISOString()}`);
}
