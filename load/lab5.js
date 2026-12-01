import http from 'k6/http';
import { sleep } from 'k6';
import { Trend } from 'k6/metrics';
// plain number, so k6 exports it without unit conversion (k6_search_freshness_ms_p95)
const freshness = new Trend('search_freshness_ms');
const STATUSES = ['OPEN', 'WITH_MERCHANT', 'RESOLVED'];
const APP = 'http://host.docker.internal:8080';
const ES = 'http://host.docker.internal:9200/lab.public.disputes/_doc';
const PROBE_SHARE = 0.2;      // probe one update in five so waiting VUs do not starve the update rate
const GIVE_UP_MS = 30000;
export const options = { scenarios: { s: { executor: 'constant-arrival-rate', rate: 100,
  timeUnit: '1s', duration: '3m', preAllocatedVUs: 200, maxVUs: 1500 } } };
export default function () {
  const id = 1 + Math.floor(Math.random() * 1000);
  const s = STATUSES[Math.floor(Math.random() * 3)];
  const res = http.post(`${APP}/disputes/${id}/status`, JSON.stringify({ status: s }),
    { headers: { 'Content-Type': 'application/json' } });
  if (res.status !== 200 || Math.random() > PROBE_SHARE) return;
  const version = res.json('version');
  const t0 = Date.now();
  // realtime=false: read only what a search could see, i.e. after the index refresh (the book's ~1 s)
  while (Date.now() - t0 < GIVE_UP_MS) {
    const doc = http.get(`${ES}/${id}?realtime=false`, { responseCallback: http.expectedStatuses(200, 404) });
    if (doc.status === 200 && doc.json('_source.version') >= version) break;
    sleep(0.1);
  }
  freshness.add(Date.now() - t0);
}
