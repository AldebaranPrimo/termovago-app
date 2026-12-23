// How many links can be created in a day: a few for each internet connection, and a total for everybody. Without accounts it is the
// only brake on misuse, and it slows down the filling of the store, which on Cloudflare's free plan is 1 GB. It is a Durable Object: a single instance counts for
// the whole world, so the limits are exact. Covered by tests/server.test.js.
// Addresses are not kept: only a digest mixed with a random value that changes every day, and everything is erased at midnight UTC.

export const PER_CONNECTION = 10;
export const PER_DAY = 300;

// What identifies a connection: the whole IPv4 address, or the first half of an IPv6 one, because a home gets billions of those.
export function connection(address) {
  if (!address.includes(':')) {
    return address;
  }
  const [head, tail] = address.split('::');
  const groups = head.split(':').filter(g => g !== '');
  if (tail !== undefined) {
    const last = tail.split(':').filter(g => g !== '');
    while (groups.length + last.length < 8) {
      groups.push('0');
    }
    groups.push(...last);
  }
  return groups.slice(0, 4).map(g => parseInt(g, 16).toString(16)).join(':');
}

export class Quota {
  constructor(context) {
    this.context = context;
  }

  // Counts one more link for the connection named in the request's body. Answers 204 if it is allowed, 429 if a limit is reached.
  async fetch(request) {
    const who = await request.text();
    // One at a time: two requests arriving together must not read the same count.
    const allowed = await this.context.blockConcurrencyWhile(() => this.count(who));
    return new Response(null, { status: allowed ? 204 : 429 });
  }

  async count(who) {
    const { storage } = this.context;
    const now = Date.now();
    const day = Math.floor(now / 86_400_000);
    let today = await storage.get('today');
    if (today?.day !== day) {
      today = { day, salt: crypto.randomUUID(), total: 0, connections: {} };
      await storage.setAlarm((day + 1) * 86_400_000);
    }
    const bytes = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(today.salt + who));
    const digest = btoa(String.fromCharCode(...new Uint8Array(bytes).slice(0, 12)));
    const mine = today.connections[digest] ?? 0;
    if (today.total >= PER_DAY || mine >= PER_CONNECTION) {
      return false;
    }
    today.total++;
    today.connections[digest] = mine + 1;
    await storage.put('today', today);
    return true;
  }

  // Midnight UTC: the day's counts are no longer needed.
  async alarm() {
    await this.context.storage.deleteAll();
  }
}
