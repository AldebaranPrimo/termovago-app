// Limits of the links and shape of their key. They are kept out of server.js because Cloudflare allows the main file to export
// nothing but the server. No network access: covered by tests/server.test.js.

export const LIFETIME_S = 30 * 24 * 60 * 60;
// An 8-hour trip weighs about 1.5 MB, a sixth of that once compressed. The limit keeps mistakes and misuse out.
export const MAX_BYTES = 2 * 1024 * 1024;

// Alphabet, length and path must not change: they are in the links already sent and in the app versions already installed.
const LETTERS = 'ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789';   // without the characters easily confused: 0 O 1 I l
const LENGTH = 16;                                                           // about 93 bits: it cannot be guessed
export const KEY = new RegExp(`^/(api/trips/)?([${LETTERS}]{${LENGTH}})$`);

// A random key. Bytes beyond the last multiple of LETTERS.length are discarded, otherwise the first letters would come up more often.
export function newKey() {
  let key = '';
  const limit = 256 - 256 % LETTERS.length;
  while (key.length < LENGTH) {
    for (const b of crypto.getRandomValues(new Uint8Array(LENGTH))) {
      if (b < limit && key.length < LENGTH) {
        key += LETTERS[b % LETTERS.length];
      }
    }
  }
  return key;
}
