import http from 'k6/http';
import { Counter } from 'k6/metrics';
const cache = new Counter('edge_cache');
export const options = { tags: { region: __ENV.REGION }, scenarios: { s: { executor: 'constant-arrival-rate',
  rate: 50, timeUnit: '1s', duration: '10m', preAllocatedVUs: 200 } } };
const POSTS = JSON.parse(open('/scripts/post-ids.json'));     // ready posts from Lab 10 (ops/lab10/export-post-ids.sh)
export default function () {
  const i = Math.floor(Math.pow(Math.random(), 3) * POSTS.length);   // skewed: a few posts are hot
  const r = http.get(`${__ENV.TARGET}/media/${POSTS[i]}/w640.webp`);
  cache.add(1, { status: r.headers['X-Cache'] || 'NONE', edge: r.headers['X-Edge'] || 'none' });
}
