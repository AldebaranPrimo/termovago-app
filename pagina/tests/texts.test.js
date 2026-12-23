// The page's translations: every language has the same phrases as English, of the same type and with the same values to insert.
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
import { weatherLine } from '../src/rules.js';
import { TEXTS, chooseLanguage } from '../src/texts.js';

function compare(base, other, where) {
  assert.deepEqual(Object.keys(other).sort(), Object.keys(base).sort(), where);
  for (const [name, phrase] of Object.entries(base)) {
    const here = `${where}.${name}`;
    assert.equal(typeof other[name], typeof phrase, here);
    if (typeof phrase === 'function') {
      assert.equal(other[name].length, phrase.length, here);
      // Every value passed must appear in the phrase; howToRead only receives a yes or no.
      if (name !== 'howToRead') {
        const values = ['§A', '§B', '§C'].slice(0, phrase.length);
        for (const v of values) {
          assert.ok(other[name](...values).includes(v), `${here} without ${v}`);
        }
      }
    } else if (Array.isArray(phrase)) {
      assert.equal(other[name].length, phrase.length, here);
    } else if (typeof phrase === 'object') {
      compare(phrase, other[name], here);
    } else {
      assert.ok(other[name].trim(), here);
    }
  }
}

test('every language is complete', () => {
  for (const [language, phrases] of Object.entries(TEXTS)) {
    compare(TEXTS.en, phrases, language);
  }
});

test('the language follows the browser, and failing that it is English', () => {
  assert.equal(chooseLanguage(['it-IT', 'en']), 'it');
  assert.equal(chooseLanguage(['de-DE', 'it']), 'it');
  assert.equal(chooseLanguage(['en-US', 'it']), 'en');
  assert.equal(chooseLanguage(['de']), 'en');
  assert.equal(chooseLanguage([]), 'en');
});

test('the weather in English, as WeatherTest in the app', () => {
  const values = { temperatura_c: '5.7', percepita_c: '3.8', nuvole_pct: '13', codice_wmo: '1', pioggia_mm: '0.00', vento_kmh: '3.4',
    raffiche_kmh: '5.4', sole_wm2: '0.0' };
  assert.equal(weatherLine({ moment: 'inizio', time: '2026-12-15T18:07:41.250+01:00', downloaded: true, values }, TEXTS.en),
    'Start 18:07 · 5.7 °C, feels like 3.8 °C · mainly clear (clouds 13%) · sun 0 W/m² · wind 3 km/h, gusts 5 km/h');
});

test('the two home pages have the same pieces, in the same order', () => {
  // Italics do not count: they mark the Italian words within the English text.
  const pieces = file => readFileSync(new URL(`../${file}`, import.meta.url), 'utf8').match(/<[a-z][a-z0-9]*/g).filter(t => t !== '<i');
  assert.deepEqual(pieces('it.html'), pieces('en.html'));
});
