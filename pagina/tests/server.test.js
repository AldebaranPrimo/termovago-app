// The server of the links: who can publish and delete, how many times a day, what can be read, when it expires. The store, the
// counter's storage and the page's files are fake.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { gunzipSync, gzipSync } from 'node:zlib';
import { LIFETIME_S, MAX_BYTES, newKey } from '../server/keys.js';
import { PER_CONNECTION, PER_DAY, Quota, connection } from '../server/quota.js';
import server from '../server/server.js';

// The daily counter, with its storage in memory and requests handled one at a time as Cloudflare does.
function counter() {
  const kept = new Map();
  let queue = Promise.resolve();
  const quota = new Quota({
    blockConcurrencyWhile: work => { queue = queue.then(work); return queue; },
    storage: {
      get: async k => structuredClone(kept.get(k)),
      put: async (k, v) => { kept.set(k, structuredClone(v)); },
      setAlarm: async () => {},
      deleteAll: async () => { kept.clear(); },
    },
  });
  return { kept, quota, idFromName: name => name, get: () => ({ fetch: (url, options) => quota.fetch(new Request(url, options)) }) };
}

function environment() {
  const data = new Map();
  return {
    data,
    QUOTA: counter(),
    TRIPS: {
      put: async (k, v, options) => { data.set(k, { bytes: new Uint8Array(v), ...options }); },
      getWithMetadata: async k => ({ value: data.has(k) ? new Blob([data.get(k).bytes]).stream() : null,
        metadata: data.get(k)?.metadata ?? null }),
      delete: async k => { data.delete(k); },
    },
    ASSETS: { fetch: async r => new Response(`page ${new URL(r.url).pathname}`, { headers: { 'Content-Security-Policy': 'test' } }) },
  };
}

const ask = (env, path, method = 'GET', body, code, address = '203.0.113.7') => server.fetch(new Request(`https://example.com${path}`, {
  method, body, headers: { 'CF-Connecting-IP': address, ...(code ? { Authorization: `Bearer ${code}` } : {}) } }), env);
const TRIP = JSON.stringify({ titolo: 'Così freddo', letture: 'line' });

test('a trip is published by anyone, opened from its link and deleted with its code', async () => {
  const env = environment();
  const created = await ask(env, '/api/trips', 'POST', gzipSync(TRIP));
  assert.equal(created.status, 201);
  const { key, expiry, deleteCode } = await created.json();
  assert.ok(Math.abs(expiry - Date.now() / 1000 - LIFETIME_S) < 5);
  assert.equal(env.data.get(key).expiration, expiry);
  assert.ok(!JSON.stringify(env.data.get(key).metadata).includes(deleteCode), 'the code itself is not kept');

  const read = await ask(env, `/api/trips/${key}`);
  assert.equal(read.headers.get('Content-Encoding'), 'gzip');
  assert.equal(gunzipSync(await read.arrayBuffer()).toString(), TRIP);
  assert.equal(read.headers.get('Cache-Control'), 'no-store');
  assert.match(read.headers.get('X-Robots-Tag'), /noindex/);

  const page = await ask(env, `/${key}`);
  assert.equal(await page.text(), 'page /trip');
  assert.match(page.headers.get('X-Robots-Tag'), /noindex/);
  assert.equal(page.headers.get('Content-Security-Policy'), 'test');

  // Neither another trip's code nor the link itself.
  const other = await (await ask(env, '/api/trips', 'POST', gzipSync(TRIP))).json();
  for (const code of [undefined, key, other.deleteCode]) {
    assert.equal((await ask(env, `/api/trips/${key}`, 'DELETE', undefined, code)).status, 401);
  }
  assert.equal((await ask(env, `/api/trips/${key}`, 'DELETE', undefined, deleteCode)).status, 204);
  assert.equal((await ask(env, `/api/trips/${key}`)).status, 404);
  assert.equal((await ask(env, `/api/trips/${key}`, 'DELETE', undefined, deleteCode)).status, 404);
  assert.ok(env.data.has(other.key));
});

test('trips published by apps up to 0.13.0 are still read, but nobody can delete them', async () => {
  const env = environment();
  const key = newKey();
  env.data.set(key, { bytes: new TextEncoder().encode(TRIP) });
  const read = await ask(env, `/api/trips/${key}`);
  assert.equal(read.headers.get('Content-Encoding'), null);
  assert.equal(await read.text(), TRIP);
  for (const code of [undefined, 'null', 'undefined']) {
    assert.equal((await ask(env, `/api/trips/${key}`, 'DELETE', undefined, code)).status, 401);
  }
  assert.equal((await ask(env, '/api/uscite', 'POST', TRIP)).status, 404, 'their service is gone');
});

test('daily limits: for each connection and for everybody', async t => {
  t.mock.timers.enable({ apis: ['Date'], now: Date.UTC(2027, 0, 1, 10) });
  const env = environment();
  const publish = address => ask(env, '/api/trips', 'POST', gzipSync(TRIP), undefined, address).then(r => r.status);
  // All together: the count must not let any extra one through.
  const together = await Promise.all(Array.from({ length: PER_CONNECTION + 5 }, () => publish('203.0.113.7')));
  assert.equal(together.filter(s => s === 201).length, PER_CONNECTION);
  assert.equal(together.filter(s => s === 429).length, 5);
  assert.equal(await publish('203.0.113.8'), 201);
  assert.ok(!JSON.stringify([...env.QUOTA.kept]).includes('203.0.113'), 'addresses are not kept');
  for (let i = PER_CONNECTION + 1; i < PER_DAY; i++) {
    assert.equal(await publish(`198.51.${i >> 8}.${i & 255}`), 201);
  }
  assert.equal(await publish('192.0.2.1'), 429);
  assert.equal(env.data.size, PER_DAY);
  t.mock.timers.setTime(Date.UTC(2027, 0, 2, 0, 1));
  assert.equal(await publish('203.0.113.7'), 201, 'the next day it starts again');
  await env.QUOTA.quota.alarm();
  assert.equal(env.QUOTA.kept.size, 0);
});

test('an IPv6 connection is its first half', () => {
  assert.equal(connection('203.0.113.7'), '203.0.113.7');
  assert.equal(connection('2001:db8:1:2:aaaa::1'), connection('2001:db8:1:2:bbbb:0:0:9'));
  assert.equal(connection('2001:db8::1'), '2001:db8:0:0');
  assert.notEqual(connection('2001:db8:1:2::1'), connection('2001:db8:1:3::1'));
});

test('the home page in the browser\'s language', async () => {
  const home = async languages => (await server.fetch(new Request('https://example.com/',
    { headers: languages ? { 'Accept-Language': languages } : {} }), environment())).text();
  assert.equal(await home('it-IT,it;q=0.9,en-US;q=0.8'), 'page /it');
  assert.equal(await home('de-DE,de;q=0.9'), 'page /en');
  assert.equal(await home(null), 'page /en');
  assert.equal((await ask(environment(), '/')).headers.get('Vary'), 'Accept-Language');
});

test('what is not a trip, oversized trips, wrong addresses and methods', async () => {
  const env = environment();
  const large = new Uint8Array(MAX_BYTES + 1);
  large.set([0x1f, 0x8b]);
  assert.equal((await ask(env, '/api/trips', 'POST', '')).status, 400);
  assert.equal((await ask(env, '/api/trips', 'POST', TRIP)).status, 400);
  for (const other of ['', '{', 'MZ another file', ' ' + TRIP]) {
    assert.equal((await ask(env, '/api/trips', 'POST', gzipSync(other))).status, 400, other);
  }
  assert.equal((await ask(env, '/api/trips', 'POST', gzipSync(TRIP).subarray(0, 8))).status, 400, 'cut short');
  assert.equal((await ask(env, '/api/trips', 'POST', large)).status, 413);
  assert.equal(env.data.size, 0);
  assert.equal(env.QUOTA.kept.size, 0, 'refused trips do not use up the limits');
  assert.equal((await ask(env, '/api/trips')).status, 405);
  assert.equal((await ask(env, `/${newKey()}`, 'POST', '{}')).status, 405);
  for (const path of ['/robots.txt', '/short', '/api/trips/short', `/${newKey()}/other`]) {
    assert.equal((await ask(env, path)).status, 404, path);
  }
});

test('keys are long and always different', () => {
  const keys = new Set(Array.from({ length: 1000 }, newKey));
  assert.equal(keys.size, 1000);
  for (const k of keys) {
    assert.match(k, /^[A-Za-z2-9]{16}$/);
  }
});
