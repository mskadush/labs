import http from 'k6/http';
export const options = {
  scenarios: { ramp: { executor: 'ramping-arrival-rate', startRate: 20, timeUnit: '1s',
    preAllocatedVUs: 50, stages: [{ target: 100, duration: '20s' }] } },
};
export default function () { http.get('http://host.docker.internal:8080/ping'); }
