// Shared helpers for the k6 scripts (team API contract, /api/v1/**).
// Transactions can only be created by CLIENT users (gateway rule), so setup() registers a pool of throw-away
// clients, each with a profile and a funded checking account. Every VU then deposits real ULB amounts
// (ml-service replays the held-out row, see mlops/serving/app/feature_bridge.py) on its own account.
import http from 'k6/http';
import { randomBytes } from 'k6/crypto';
import { SharedArray } from 'k6/data';
import { uuidv4 } from './uuid.js';

export const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const HOST = __ENV.HOST_HEADER || '';

export const amounts = new SharedArray('ulb-amounts', () => {
  const lines = open('../../../ml/artifacts/demo_transactions.csv').split('\n').slice(1).filter((l) => l.trim());
  const counts = {};
  const rows = lines.map((l) => {
    const c = l.split(',');
    return { amount: Math.round(parseFloat(c[0]) * 100) / 100, fraud: c[29].trim() === '1' };
  });
  rows.forEach((r) => { counts[r.amount] = (counts[r.amount] || 0) + 1; });
  return rows.filter((r) => counts[r.amount] === 1 && r.amount >= 1); // replayable rows only
});

/** Hex string of a byte buffer (k6/crypto randomBytes). */
function hex(buf) {
  return Array.from(new Uint8Array(buf), (b) => b.toString(16).padStart(2, '0')).join('');
}

export function headers(token, extra = {}) {
  const h = { 'Content-Type': 'application/json', ...extra };
  if (token) h.Authorization = `Bearer ${token}`;
  if (HOST) h.Host = HOST;
  return h;
}

function post(path, body, token, extra) {
  return http.post(`${BASE}${path}`, JSON.stringify(body), { headers: headers(token, extra), tags: { name: path } });
}

/** Registers `n` clients (profile + MAD checking account). Returns [{ token, accountId }]. */
export function onboardClients(n, prefix) {
  const run = `${prefix}-${Date.now()}`;
  const pool = [];
  for (let i = 0; i < n; i += 1) {
    const email = `${run}-${i}@k6.test`;
    const password = `K6-${hex(randomBytes(8))}a1`; // cryptographic randomness for credentials
    if (post('/api/v1/auth/register', { email, password }).status !== 201) throw new Error(`register failed for ${email}`);
    const login = post('/api/v1/auth/login', { email, password });
    if (login.status !== 200) throw new Error(`login failed: ${login.status} ${login.body}`);
    const token = login.json('accessToken');
    const phone = `+2126${String(10000000 + Math.floor(Math.random() * 89999999))}`;
    const profile = post('/api/v1/customers', { firstName: 'K6', lastName: `Load${i}`, phone, birthDate: '1990-01-01', address: 'k6 load test' }, token);
    if (profile.status !== 201) throw new Error(`profile failed: ${profile.status} ${profile.body}`);
    const account = post('/api/v1/customers/me/accounts', { type: 'CHECKING', currency: 'MAD' }, token);
    if (account.status !== 201) throw new Error(`account failed: ${account.status} ${account.body}`);
    pool.push({ token, accountId: account.json('id') });
  }
  return pool;
}

/** One deposit of a real ULB amount on the VU's own account. */
export function deposit(client, row, tags = {}) {
  return http.post(`${BASE}/api/v1/transactions/deposits`, JSON.stringify({
    accountId: client.accountId, amount: row.amount, currency: 'MAD', method: 'BANK_TRANSFER', description: 'k6',
  }), { headers: headers(client.token, { 'Idempotency-Key': uuidv4() }), tags: { name: 'deposit', ...tags } });
}
