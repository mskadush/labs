import http from 'k6/http';
import { check } from 'k6';

// KIND=image|video, RATE posts per minute, API service base URL (host.docker.internal for plain k6).
const KIND = (__ENV.KIND || 'video').toUpperCase();
const API = __ENV.API || 'http://localhost:8080';
const FILE = open(KIND === 'IMAGE' ? '/scripts/samples/sample.jpg' : '/scripts/samples/sample.mp4', 'b');

export const options = {
  scenarios: { upload: { executor: 'constant-arrival-rate', rate: Number(__ENV.RATE || 200), timeUnit: '1m',
    duration: __ENV.DURATION || '1m', preAllocatedVUs: 50, maxVUs: 200 } },
};

export default function () {
  const post = http.post(`${API}/posts`, JSON.stringify({ kind: KIND }), { headers: { 'Content-Type': 'application/json' } });
  if (!check(post, { 'post created': (r) => r.status === 200 })) return;
  // The URL is signed for localhost:9000: from a container with its own network this PUT fails
  // with SignatureDoesNotMatch. Run it from k6-host.
  const put = http.put(post.json('uploadUrl'), FILE);
  check(put, { 'upload accepted': (r) => r.status === 200 });
}
