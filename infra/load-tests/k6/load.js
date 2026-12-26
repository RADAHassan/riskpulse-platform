// k6 load profile: Normal -> High -> Overload -> Recovery, through the real decision pipeline
// (gateway -> transaction -> customer (I-01/I-02) -> risk -> ml-service -> audit).
//
//   PROFILE=phases (default)  4 phases, tagged phase=normal|high|overload|recovery
//   PROFILE=steady            constant load (chaos experiments), tag phase=steady, DURATION=... (default 120s)
//
//   k6 run -e BASE_URL=http://localhost:8088 -e HOST_HEADER=riskpulse.localtest.me infra/load-tests/k6/load.js
// setup() registers CLIENTS throw-away clients (default 40): raise RATE_LIMIT_LOGIN_PER_MINUTE first (run-experiment.ps1 does).
// Optional: -o experimental-prometheus-rw with K6_PROMETHEUS_RW_SERVER_URL=http://<prometheus>:9090/api/v1/write
import { check } from 'k6';
import { Counter } from 'k6/metrics';
import { amounts, deposit, onboardClients } from './lib.js';

const PROFILE = __ENV.PROFILE || 'phases';
const T = (name, def) => __ENV[name] || def;
// one client per VU of the largest phase: the per-user rate limit of the gateway stays meaningful
const POOL = Number(T('CLIENTS', 40));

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

export function setup() {
  return { clients: onboardClients(POOL, 'load') };
}

export default function (data) {
  const client = data.clients[(__VU - 1) % data.clients.length];
  const res = deposit(client, amounts[Math.floor(Math.random() * amounts.length)]);
  const ok = check(res, { 'accepted (201)': (r) => r.status === 201 });
  if (ok) decisions.add(1, { status: res.json('status') });
}
