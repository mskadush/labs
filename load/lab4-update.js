import http from 'k6/http';
// Lab 2's status-update load, rebuilt for Lab 4: random disputes get a new status.
// Run it before and after load/lab4/02-fts.sql and compare the update p95 and the HOT ratio.
const statuses = ['OPEN', 'WITH_MERCHANT', 'RESOLVED', 'CLOSED'];
export const options = {
  scenarios: { update: { executor: 'constant-arrival-rate', rate: Number(__ENV.RATE || 100), timeUnit: '1s',
    duration: __ENV.DURATION || '60s', preAllocatedVUs: 50, maxVUs: 200 } },
};
export default function () {
  const id = 1 + Math.floor(Math.random() * 1000000);
  const to = statuses[Math.floor(Math.random() * statuses.length)];
  http.post(`http://host.docker.internal:8080/lab4/disputes/${id}/status?to=${to}`);
}
