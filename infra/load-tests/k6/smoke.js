// k6 smoke test: login, submit demo transactions through the gateway. Used by CI after every deployment.
//   k6 run -e BASE_URL=http://localhost:8080 -e ADMIN_USER=admin -e ADMIN_PASSWORD=... infra/load-tests/k6/smoke.js
import http from 'k6/http';
import { check, sleep } from 'k6';
import { SharedArray } from 'k6/data';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const rows = new SharedArray('demo', () =>
  open('../../../ml/artifacts/demo_transactions.csv').split('\n').slice(1).filter((l) => l.trim()).slice(0, 300).map((l) => {
    const c = l.split(',');
    return { amount: parseFloat(c[0]), features: c.slice(1, 29).map(parseFloat), fraud: c[29].trim() === '1' };
  }));

export const options = {
  vus: 3,
  duration: '30s',
  thresholds: {
    http_req_failed: ['rate<0.05'],
    http_req_duration: ['p(95)<2000'],
    checks: ['rate>0.95'],
  },
};

export function setup() {
  const res = http.post(`${BASE}/api/auth/login`, JSON.stringify({ username: __ENV.ADMIN_USER || 'admin', password: __ENV.ADMIN_PASSWORD }),
    { headers: { 'Content-Type': 'application/json' } });
  check(res, { 'login 200': (r) => r.status === 200 });
  return { token: res.json('accessToken') };
}

export default function (data) {
  const row = rows[Math.floor(Math.random() * rows.length)];
  const res = http.post(`${BASE}/api/transactions`, JSON.stringify({
    customerId: '00000000-0000-4000-8000-000000000001', amount: row.amount, features: row.features, merchant: 'k6-smoke',
  }), { headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${data.token}` } });
  check(res, {
    'transaction accepted': (r) => r.status === 201,
    'decision present': (r) => ['APPROVE', 'HUMAN_REVIEW', 'DECLINE'].includes(r.json('decision')),
  });
  sleep(0.3);
}
