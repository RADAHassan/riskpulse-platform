// k6 load profile: Normal -> High -> Overload -> Recovery, through the real decision pipeline
// (gateway -> transaction -> risk -> ml-serving -> audit/notification).
//
//   PROFILE=phases (default)  4 phases, tagged phase=normal|high|overload|recovery
//   PROFILE=steady            constant load (chaos experiments), tag phase=steady, DURATION=... (default 120s)
//
//   k6 run -e BASE_URL=http://localhost:8088 -e HOST_HEADER=riskpulse.localtest.me -e ADMIN_PASSWORD=... infra/load-tests/k6/load.js
// Optional: -o experimental-prometheus-rw with K6_PROMETHEUS_RW_SERVER_URL=http://<prometheus>:9090/api/v1/write
import http from 'k6/http';
import { check } from 'k6';
import { SharedArray } from 'k6/data';
import { Counter } from 'k6/metrics';

const BASE = __ENV.BASE_URL || 'http://localhost:8088';
const HOST = __ENV.HOST_HEADER || '';
const PROFILE = __ENV.PROFILE || 'phases';
const T = (name, def) => __ENV[name] || def;

const rows = new SharedArray('demo', () =>
  open('../../../ml/artifacts/demo_transactions.csv').split('\n').slice(1).filter((l) => l.trim()).map((l) => {
    const c = l.split(',');
    return { amount: parseFloat(c[0]), features: c.slice(1, 29).map(parseFloat) };
  }));

const decisions = new Counter('decisions');

function phase(name, startTime, vus, duration) {
  return {
    executor: 'constant-vus', vus, duration, startTime, gracefulStop: '10s',
    tags: { phase: name }, exec: 'default',
  };
}

const phases = {
  normal: phase('normal', '0s', Number(T('VUS_NORMAL', 5)), T('DUR_NORMAL', '90s')),
  high: phase('high', T('DUR_NORMAL', '90s'), Number(T('VUS_HIGH', 25)), T('DUR_HIGH', '120s')),
  overload: phase('overload', secs(T('DUR_NORMAL', '90s')) + secs(T('DUR_HIGH', '120s')) + 's', Number(T('VUS_OVERLOAD', 70)), T('DUR_OVERLOAD', '120s')),
  recovery: phase('recovery', secs(T('DUR_NORMAL', '90s')) + secs(T('DUR_HIGH', '120s')) + secs(T('DUR_OVERLOAD', '120s')) + 's', Number(T('VUS_NORMAL', 5)), T('DUR_RECOVERY', '150s')),
};

function secs(d) {
  return parseInt(d, 10);
}

export const options = {
  scenarios: PROFILE === 'steady'
    ? { steady: phase('steady', '0s', Number(T('VUS_STEADY', 12)), T('DURATION', '120s')) }
    : phases,
  thresholds: {
    // statement thresholds: p95 < 2 s and errors < 5 % while the platform is expected to cope
    'http_req_duration{phase:normal}': ['p(95)<2000'],
    'http_req_duration{phase:high}': ['p(95)<2000'],
    'http_req_duration{phase:recovery}': ['p(95)<2000'],
    'http_req_failed{phase:normal}': ['rate<0.05'],
    'http_req_failed{phase:high}': ['rate<0.05'],
    'http_req_failed{phase:recovery}': ['rate<0.05'],
    // overload is a stress phase: reported, never aborting
    'http_req_duration{phase:overload}': ['p(95)<60000'],
  },
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

function headers(token) {
  const h = { 'Content-Type': 'application/json' };
  if (token) h.Authorization = `Bearer ${token}`;
  if (HOST) h.Host = HOST;
  return h;
}

export function setup() {
  const res = http.post(`${BASE}/api/auth/login`, JSON.stringify({ username: __ENV.ADMIN_USER || 'admin', password: __ENV.ADMIN_PASSWORD }),
    { headers: headers() });
  if (res.status !== 200) throw new Error(`login failed: ${res.status} ${res.body}`);
  return { token: res.json('accessToken') };
}

export default function (data) {
  const row = rows[Math.floor(Math.random() * rows.length)];
  const res = http.post(`${BASE}/api/transactions`, JSON.stringify({
    customerId: '00000000-0000-4000-8000-000000000001', amount: row.amount, features: row.features, merchant: 'k6-load',
  }), { headers: headers(data.token) });
  const ok = check(res, { 'accepted (201)': (r) => r.status === 201 });
  if (ok) decisions.add(1, { decision: res.json('decision') });
}
