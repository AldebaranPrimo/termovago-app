// Tests of reading the files: the same cases as TrackTest and NoteTest in the app, plus the file names.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { nearest, parseNotes, parseReadings, parseWeather, readingOfNote, routeExtremes, settledFrom } from '../src/recording.js';
import { sky, weatherLine } from '../src/rules.js';

// The column names are those of the files already saved: they stay in Italian.
const HEADER = 'ora,termometro,temperatura_c,umidita_pct,batteria_pct,segnale_dbm,lat,lon,quota_m,precisione_m,velocita_ms,eta_posizione_s';
const GOOD = '46.6,12.3,30.0,6.0,0.0,0.5';
const line = (minutesSeconds, degrees, position) =>
  `2026-12-15T13:${minutesSeconds}.000+01:00,AA:BB:CC:DD:EE:FF,${degrees},42,100,-50,${position}`;
const parse = (...lines) => parseReadings([HEADER, ...lines].join('\n') + '\n');

test('only reliable positions go on the map, the chart uses them all', () => {
  const t = parse(
    line('00:00', '18.9', ',,,,,'),                         // GPS not locked on yet
    line('00:02', '19.0', '46.6,12.3,30.0,80.0,0.0,0.5'),   // accuracy of 80 metres
    line('00:04', '19.1', GOOD),
    line('00:06', '-1.5', '46.6,12.3,30.0,6.0,0.0,25.0'),   // position 25 seconds old
    line('00:08', '19.2', '46.6,12.3,30.0,50.0,0.0,10.0'),  // at the limits, still good
    line('00:10', '19.3', '46.6,12.3,30.0,,,0.5'));         // accuracy unknown
  assert.deepEqual(t.readings.map(p => p.degrees), [18.9, 19, 19.1, -1.5, 19.2, 19.3]);
  assert.deepEqual(t.points.map(p => p.degrees), [19.1, 19.2, 19.3]);
  assert.equal(t.points[0].lat, 46.6);
  assert.equal(t.points[0].lon, 12.3);
  assert.equal(t.readings[0].ms, Date.UTC(2026, 11, 15, 12, 0, 0));
});

test('the line breaks after a pause of more than a minute', () => {
  const t = parse(line('00:00', '18.9', GOOD), line('01:00', '18.9', GOOD), line('05:00', '18.9', GOOD));
  assert.deepEqual(t.points.map(p => p.joined), [false, true, false]);
});

test('damaged lines are skipped', () => {
  const t = parse(line('00:00', '18.9', ',,,,,'), '2026-12-15T13:00:02.000+01:00,AA:BB', line('00:04', 'x', ',,,,,'),
    line('00:06', '', ',,,,,'), line('00:99', '18.9', ',,,,,'), line('00:08', '18.9', '46.6,,,,,'));
  assert.equal(t.readings.length, 1);
  assert.equal(parseReadings('another\nfile').readings.length, 0);
});

test('notes, even without a position or with a damaged line', () => {
  const notes = parseNotes('2026-12-15T18:40:09.250+01:00\t46.6\t12.35\tPiù freddo\nhalf a line\nyesterday\t1\t2\tunreadable date\n'
    + '2026-12-15T18:41:09.250+01:00\t\t\tfrozen hands\r\n');
  assert.deepEqual(notes.map(n => [n.lat, n.lon, n.text]), [[46.6, 12.35, 'Più freddo'], [null, null, 'frozen hands']]);
});

test('the reading closest to a note, within a minute', () => {
  const { readings } = parse(line('00:00', '6.3', GOOD), line('00:10', '6.0', GOOD));
  const at = seconds => readingOfNote(readings, { ms: readings[0].ms + seconds * 1000 })?.degrees;
  assert.deepEqual([at(-60), at(4), at(6), at(70), at(71)], [6.3, 6.3, 6, 6, undefined]);
  assert.equal(readingOfNote([], { ms: 0 }), null);
  assert.equal(nearest(readings, 0), 0);
});

// The same cases as TrackTest: a reading every 20 seconds, changing by "step" until it gets to "to".
function trip(minutes, from, to, step) {
  const lines = [];
  let g = from;
  for (let s = 0; s < minutes * 60; s += 20) {
    const ms = `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`;
    lines.push(line(ms, g.toFixed(1), GOOD));
    g = step < 0 ? Math.max(to, g + step) : Math.min(to, g + step);
  }
  return parse(...lines);
}
const minutes = t => (settledFrom(t.readings) - t.readings[0].ms) / 60_000;

test('leaves out the settling on leaving home, in both directions', () => {
  const t = trip(15, 14.5, 7.6, -0.6);
  assert.ok(Math.abs(minutes(t) - 220 / 60) < 0.001, `${minutes(t)} minutes`);
  assert.deepEqual(routeExtremes(t.points, settledFrom(t.readings), 2), [], 'the warmest is not the front door');
  assert.ok(minutes(trip(15, 25, 33, 0.6)) > 2);
});

test('nothing to leave out: small difference, short recording, long fall', () => {
  assert.equal(minutes(trip(15, 20, 19.6, -0.2)), 0);
  assert.equal(minutes(trip(15, 18, 18, 0)), 0);
  assert.equal(minutes(trip(2, 14.5, 7.6, -0.6)), 0);
  assert.equal(minutes(trip(43, 20, -29.5, -0.5)), 0);
  assert.equal(settledFrom([]), -Infinity);
});

test('a step of the thermometer is not the end of the settling', () => {
  // Half a degree every 4 minutes, down to 13.5.
  const lines = [];
  for (let s = 0; s < 30 * 60; s += 20) {
    const ms = `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`;
    lines.push(line(ms, Math.max(13.5, 15.5 - 0.5 * Math.floor(s / 240)).toFixed(1), GOOD));
  }
  assert.equal(minutes(parse(...lines)), 16);
});

test('the coldest and the warmest, the first one if equal', () => {
  const t = parse(line('00:00', '-9.0', ',,,,,'), line('00:02', '7.0', GOOD), line('00:04', '3.6', GOOD),
    line('00:06', '3.6', GOOD), line('00:08', '8.1', GOOD), line('00:10', '8.1', GOOD));
  assert.deepEqual(routeExtremes(t.points, -Infinity, 2), [t.points[1], t.points[3]]);
  const close = parse(line('00:00', '18.0', GOOD), line('00:02', '19.9', GOOD));
  assert.deepEqual(routeExtremes(close.points, -Infinity, 2), []);
});

// The same file and the same lines as WeatherTest in the app.
const WEATHER = 'momento\tora\tlat\tlon\tora_dato\tquota_m\ttemperatura_c\tpercepita_c\tumidita_pct\tnuvole_pct\tcodice_wmo\tpioggia_mm\tvento_kmh\traffiche_kmh\tsole_wm2\tsole_diretto_wm2\tgiorno\n'
  + 'inizio\t2026-12-15T18:07:41.250+01:00\t45.44\t12.33\t1797354000\t14.0\t5.7\t3.8\t90\t13\t1\t0.00\t3.4\t5.4\t0.0\t0.0\t0\n'
  + 'fine\t2026-12-15T19:38:02.000+01:00\t45.44\t12.33\t\t\t\t\t\t\t\t\t\t\t\t\t\n'
  + 'fine\tyesterday\t1\n';

test('the weather at the start and at the end, downloaded or not', () => {
  const weather = parseWeather(WEATHER);
  assert.equal(weather.length, 2);
  assert.equal(weatherLine(weather[0]), 'Inizio 18:07 · 5,7 °C, percepita 3,8 °C · quasi sereno (nuvole 13%) · sole 0 W/m² · vento 3 km/h, raffiche 5 km/h');
  assert.equal(weatherLine(weather[1]), 'Fine 19:38 · meteo non ancora scaricato');
  weather[0].values.pioggia_mm = '1.25';
  assert.match(weatherLine(weather[0]), /· pioggia 1,3 mm ·/);
  assert.equal(sky(0), 'sereno');
  assert.equal(sky(99), 'temporale con grandine');
  assert.equal(sky(42), 'codice meteo 42');
});
