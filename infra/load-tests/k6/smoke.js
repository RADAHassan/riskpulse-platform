// k6 smoke test, used by CI after every deployment: real deposits through gateway -> transaction -> risk -> ml-service.
//   k6 run -e BASE_URL=http://localhost:8080 infra/load-tests/k6/smoke.js
import { check, sleep } from 'k6';
import { amounts, deposit, onboardClients } from './lib.js';

const VUS = 3;

export const options = {
  vus: VUS,
  duration: '30s',
  thresholds: {
    http_req_failed: ['rate<0.05'],
    http_req_duration: ['p(95)<2000'],
    checks: ['rate>0.95'],
  },
};

export function setup() {
  return { clients: onboardClients(VUS, 'smoke') };
}

export default function (data) {
  const client = data.clients[(__VU - 1) % data.clients.length];
  const res = deposit(client, amounts[Math.floor(Math.random() * amounts.length)]);
  check(res, {
    'transaction accepted (201)': (r) => r.status === 201,
    'final status present': (r) => ['APPROVED', 'UNDER_REVIEW', 'BLOCKED'].includes(r.json('status')),
  });
  sleep(0.5);
}
