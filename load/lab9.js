import http from 'k6/http';
// Status changes for consumers 1..CONSUMERS only: those are the ones the Lab 9 client keeps connected.
const consumers = Number(__ENV.CONSUMERS || 4000);
export const options = {
  scenarios: { changes: { executor: 'constant-arrival-rate', rate: Number(__ENV.RATE || 200), timeUnit: '1s',
    duration: __ENV.DURATION || '120s', preAllocatedVUs: 50, maxVUs: 200 } },
};
export default function () {
  const id = 1 + Math.floor(Math.random() * consumers);
  http.post(`http://host.docker.internal:8080/lab9/status?consumerId=${id}&disputeId=${id}&status=WITH_MERCHANT`);
}
