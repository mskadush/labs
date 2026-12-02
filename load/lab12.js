import http from 'k6/http';
import { check } from 'k6';
const APP = 'http://host.docker.internal:8080';
const LAB = __ENV.LAB || 'd';            // d: 3-hop reach, e: posts, f: recall
const STORE = __ENV.STORE || 'neo4j';    // d: pg or neo4j
const MODE = __ENV.MODE || 'fanout';     // e: fanout or hybrid; f: exact, ivfflat, hnsw
const AUTHOR = __ENV.AUTHOR || '1';      // e: 1 is the most-followed account
const RATE = Number(__ENV.RATE || 2);
export const options = { scenarios: { s: { executor: 'constant-arrival-rate', rate: RATE,
  timeUnit: '1s', duration: __ENV.DURATION || '1m', preAllocatedVUs: 20, maxVUs: 200 } } };
export default function () {
  let res;
  if (LAB === 'd') {
    const user = 1000 + Math.floor(Math.random() * 100000);
    res = http.get(`${APP}/lab12/d/reach/${user}?store=${STORE}&hops=3&timeout=30`, { timeout: '60s' });
  } else if (LAB === 'e') {
    const author = AUTHOR === 'random' ? 1000 + Math.floor(Math.random() * 100000) : AUTHOR;
    res = http.post(`${APP}/lab12/e/post/${author}?mode=${MODE}`, null, { timeout: '300s' });
  } else {
    res = http.get(`${APP}/lab12/f/recall?mode=${MODE}&queries=5`, { timeout: '300s' });
  }
  check(res, { ok: (r) => r.status === 200 });
}
