// Fires two POST /disputes for the same transaction at once, several hundred times (Lab 3 break/fix).
// Drop the index first to see duplicates:  psql -c "DROP INDEX one_open_dispute"
import http from 'k6/http';
export const options = { vus: 10, iterations: 300 };
export default function () {
  // 2M seeded transactions; each iteration picks a fresh one so the pair collides with itself only.
  const id = 1 + ((__VU * 100000 + __ITER * 7) % 2000000);
  const url = `http://host.docker.internal:8080/disputes?transactionId=${id}`;
  http.batch([['POST', url], ['POST', url]]);
}
