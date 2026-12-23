// The page's server, on Cloudflare Workers: it keeps the trips the app publishes with "Create link" and gives them to whoever opens
// the link. Each trip is a single JSON text (titolo, letture, note, meteo) in the KV store "TRIPS", under a random key; Cloudflare
// deletes it by itself when it expires. Cloudflare serves the page's files without going through here.
//
//   POST   /api/trips         publishes a trip, compressed with gzip; answers with its key, its expiry and the code to delete it
//   GET    /api/trips/<key>   the trip, for the page (anyone with the link)
//   DELETE /api/trips/<key>   removes it from the internet (only with its code)
//   GET    /                  the home page, in the browser's language (/en and /it give it in that one)
//   GET    /<key>             the page of a trip (trip.html), which then asks for the trip
//
// Anyone can publish, within the daily limits of quota.js: a secret inside the app would be easy to extract, so it would protect
// nothing. Each trip has its own code instead, which only the phone that created it knows; here only its digest is kept, next to
// the trip.
// Trips published by apps up to 0.13.0 are not compressed and have no code: they can be read, and expire by January 2027.

import { chooseLanguage } from '../src/texts.js';
import { KEY, LIFETIME_S, MAX_BYTES, newKey } from './keys.js';
import { Quota, connection } from './quota.js';

export { Quota };

// Links must not end up in search engines, and a deleted trip must not linger in anyone's cache.
const PRIVATE = { 'X-Robots-Tag': 'noindex, nofollow', 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff' };

function answer(body, status = 200) {
  return Response.json(body, { status, headers: PRIVATE });
}

const TRIP_START = '{"titolo":';

async function digest(text) {
  return new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(text)));
}

// Compares two digests in constant time: how long the answer takes does not tell how much of a code is right.
function same(a, b) {
  let different = a.length ^ b.length;
  a.forEach((v, i) => { different |= v ^ b[i]; });
  return different === 0;
}

function code(request) {
  return /^Bearer (.+)$/.exec(request.headers.get('Authorization') ?? '')?.[1] ?? '';
}

// True if the gzip opens like a trip written by the app (SharedTrip.java). Only the beginning is decompressed, because on Workers the
// free computing time is 10 milliseconds. It keeps the site from being used to store and hand out other files.
async function looksLikeTrip(body) {
  const reader = new Blob([body]).stream().pipeThrough(new DecompressionStream('gzip')).getReader();
  try {
    let start = '';
    while (start.length < TRIP_START.length) {
      const { value, done } = await reader.read();
      if (done) {
        return false;
      }
      start += String.fromCharCode(...value.subarray(0, TRIP_START.length));
    }
    return start.startsWith(TRIP_START);
  } catch {
    return false;   // not gzip, or damaged
  } finally {
    reader.cancel().catch(() => {});
  }
}

async function publish(request, env) {
  if (Number(request.headers.get('Content-Length') ?? 0) > MAX_BYTES) {
    return answer({ error: 'trip too large' }, 413);
  }
  const body = new Uint8Array(await request.arrayBuffer());
  if (body.length > MAX_BYTES) {
    return answer({ error: 'trip too large' }, 413);
  }
  if (!await looksLikeTrip(body)) {
    return answer({ error: 'not a trip' }, 400);
  }
  const counter = env.QUOTA.get(env.QUOTA.idFromName('all'));
  const who = connection(request.headers.get('CF-Connecting-IP') ?? '');
  if ((await counter.fetch('https://quota/', { method: 'POST', body: who })).status !== 204) {
    return answer({ error: 'too many links today' }, 429);
  }
  const key = newKey();
  const deleteCode = newKey() + newKey();
  const expiry = Math.floor(Date.now() / 1000) + LIFETIME_S;
  await env.TRIPS.put(key, body, { expiration: expiry, metadata: { gzip: true, code: [...await digest(deleteCode)] } });
  return answer({ key, expiry, deleteCode }, 201);
}

async function remove(request, env, key) {
  const { value, metadata } = await env.TRIPS.getWithMetadata(key, 'stream');
  await value?.cancel();
  if (value === null) {
    return answer({ error: 'link expired or deleted' }, 404);
  }
  if (!metadata?.code || !same(await digest(code(request)), Uint8Array.from(metadata.code))) {
    return answer({ error: 'not authorised' }, 401);
  }
  await env.TRIPS.delete(key);
  return new Response(null, { status: 204, headers: PRIVATE });
}

// One of the published pages, under the address requested, with a few more headers.
async function page(request, env, which, headers) {
  const file = await env.ASSETS.fetch(new Request(new URL(which, request.url), { method: request.method }));
  const copy = new Response(file.body, file);
  for (const [name, value] of Object.entries(headers)) {
    copy.headers.set(name, value);
  }
  return copy;
}

export default {
  async fetch(request, env) {
    const { pathname } = new URL(request.url);
    const method = request.method;
    if (pathname === '/api/trips') {
      if (method !== 'POST') {
        return answer({ error: 'method not allowed' }, 405);
      }
      return publish(request, env);
    }
    if (pathname === '/' && (method === 'GET' || method === 'HEAD')) {
      // "it-IT,it;q=0.9,en;q=0.8": browsers already put them in order of preference.
      const preferred = (request.headers.get('Accept-Language') ?? '').split(',').map(l => l.trim());
      return page(request, env, `/${chooseLanguage(preferred)}`, { Vary: 'Accept-Language', 'Cache-Control': 'private, no-cache' });
    }
    const found = KEY.exec(pathname);
    if (!found) {
      return answer({ error: 'not found' }, 404);
    }
    const [, api, key] = found;
    if (api && method === 'DELETE') {
      return remove(request, env, key);
    }
    if (method !== 'GET' && method !== 'HEAD') {
      return answer({ error: 'method not allowed' }, 405);
    }
    if (api) {
      const { value, metadata } = await env.TRIPS.getWithMetadata(key, 'stream');
      if (value === null) {
        return answer({ error: 'link expired or deleted' }, 404);
      }
      const headers = { ...PRIVATE, 'Content-Type': 'application/json; charset=utf-8' };
      // Already compressed by the phone: it goes out as it is, and the browser opens it.
      return metadata?.gzip ? new Response(value, { headers: { ...headers, 'Content-Encoding': 'gzip' }, encodeBody: 'manual' })
        : new Response(value, { headers });
    }
    // The page is the same for every trip: it reads the key from its own address.
    return page(request, env, '/trip', { 'X-Robots-Tag': PRIVATE['X-Robots-Tag'] });
  },
};
