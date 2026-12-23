// Colours, quantities and visible part of the chart, and how the weather is written. They are the same rules as ColorScale,
// FeelsLike, Quantity, TimeWindow and Weather in the app, and must be kept the same. No access to the page: covered by
// tests/rules.test.js.

import { texts } from './texts.js';

// From blue to red, and where each colour falls between the minimum (0) and the maximum (1) of the scale.
export const COLORS = ['#3fa9f5', '#4fd1a5', '#ffc93c', '#ff4b3e'];
export const STOPS = [0, 0.38, 0.65, 1];
// The readings before the thermometer settles (settledFrom in recording.js): grey, off the scale.
export const GREY = '#8c96a0';
// Minimum span, in degrees: without it, the sensor's wobble of a tenth would look like a leap.
export const MIN_SPAN = 2;

// Minimum and maximum of a list of values, widened around the centre if narrower than the given span.
export function valueRange(values, span) {
  let low = Infinity;
  let high = -Infinity;
  for (const v of values) {
    low = Math.min(low, v);
    high = Math.max(high, v);
  }
  const centre = (low + high) / 2;
  const half = Math.max(high - low, span) / 2;
  return { min: centre - half, max: centre + half };
}

// The colour scale of a recording, for the degrees measured or for how they feel.
export function colorScale(readings, degrees = p => p.degrees) {
  return valueRange(readings.map(degrees), MIN_SPAN);
}

// The colour of a temperature on a scale, mixing the two in COLORS between which it falls: "rgb(63, 169, 245)".
export function degreesColor(degrees, { min, max }) {
  const part = Math.min(1, Math.max(0, (degrees - min) / (max - min)));
  const i = Math.max(1, STOPS.findIndex(p => part <= p));
  const mix = (part - STOPS[i - 1]) / (STOPS[i] - STOPS[i - 1]);
  const channels = c => [1, 3, 5].map(k => parseInt(c.slice(k, k + 2), 16));
  const [a, b] = [channels(COLORS[i - 1]), channels(COLORS[i])];
  return `rgb(${a.map((v, k) => Math.round(v + (b[k] - v) * mix)).join(', ')})`;
}

// Feels-like temperature: Steadman with the wind at zero.
export function feelsLike(degrees, humidity) {
  const vapour = humidity / 100 * 6.105 * Math.exp(17.27 * degrees / (237.7 + degrees));   // in hPa
  return degrees + 0.33 * vapour - 4;
}

// A number as written in the page's language, with the given number of decimals: 1.531,5 in Italian.
export function figures(v, decimals) {
  return v.toLocaleString(texts.locale, { minimumFractionDigits: decimals, maximumFractionDigits: decimals, useGrouping: 'always' });
}

// The sky from Open-Meteo's WMO weather codes, as Weather.sky in the app: the name of the phrase in texts.js.
const SKY = [
  [[0], 'clear'], [[1], 'mainlyClear'], [[2], 'partlyCloudy'], [[3], 'overcast'], [[45, 48], 'fog'],
  [[51, 53, 55], 'drizzle'], [[56, 57], 'freezingDrizzle'], [[61, 63, 65], 'rain'], [[66, 67], 'freezingRain'],
  [[71, 73, 75, 77], 'snow'], [[80, 81, 82], 'showers'], [[85, 86], 'snowShowers'], [[95], 'thunderstorm'],
  [[96, 99], 'thunderstormWithHail'],
];

export function sky(code, phrases = texts) {
  const name = SKY.find(([codes]) => codes.includes(code))?.[1];
  return name ? phrases.sky[name] : phrases.otherSky(code);
}

// A line of weather, the same as Weather.line in the app: "Start 14:02 · 9.3 °C, feels like 7.2 °C · partly cloudy (clouds 69%) ·
// sun 233 W/m² · wind 9 km/h, gusts 14 km/h". The time is the phone's, read from the text.
// "inizio" and the column names in the values are those of the files already saved: they stay in Italian.
export function weatherLine(m, phrases = texts) {
  const n = (text, decimals) => Number(text).toLocaleString(phrases.locale,
    { minimumFractionDigits: decimals, maximumFractionDigits: decimals, useGrouping: false });
  const v = m.values;
  const time = m.time.slice(11, 16);
  const parts = [m.moment === 'inizio' ? phrases.start(time) : phrases.end(time)];
  if (!m.downloaded) {
    parts.push(phrases.weatherMissing);
    return parts.join(' · ');
  }
  if (v.temperatura_c !== null) {
    parts.push(v.percepita_c === null ? `${n(v.temperatura_c, 1)} °C` : phrases.degreesFeelsLike(n(v.temperatura_c, 1), n(v.percepita_c, 1)));
  }
  if (v.codice_wmo !== null) {
    const words = sky(Math.trunc(Number(v.codice_wmo)), phrases);
    parts.push(v.nuvole_pct === null ? words : phrases.clouds(words, n(v.nuvole_pct, 0)));
  }
  if (v.pioggia_mm !== null && Number(v.pioggia_mm) > 0) {
    parts.push(phrases.rain(n(v.pioggia_mm, 1)));
  }
  if (v.sole_wm2 !== null) {
    parts.push(phrases.sun(n(v.sole_wm2, 0)));
  }
  if (v.vento_kmh !== null) {
    parts.push(v.raffiche_kmh === null ? phrases.wind(n(v.vento_kmh, 0)) : phrases.windGusts(n(v.vento_kmh, 0), n(v.raffiche_kmh, 0)));
  }
  return parts.join(' · ');
}

// What the chart can show. Only degrees have the colours from blue to red.
export const QUANTITIES = {
  temperature: { unit: ' °C', minSpan: MIN_SPAN, isDegrees: true, value: p => p.degrees },
  feelsLike: { unit: ' °C', minSpan: MIN_SPAN, isDegrees: true, value: p => feelsLike(p.degrees, p.humidity) },
  humidity: { unit: '%', minSpan: 20, isDegrees: false, value: p => p.humidity },
};

const MIN_DURATION_MS = 60_000;
const TIME_STEPS_S = [10, 15, 30, 60, 120, 300, 600, 900, 1800, 3600, 7200, 10800, 21600];
const VALUE_STEPS = [0.5, 1, 2, 5, 10, 20];

// The part of time the chart shows, within that of the whole recording, in milliseconds.
export class TimeWindow {
  constructor(start, end) {
    this.start = start;
    this.end = Math.max(end, start + MIN_DURATION_MS);
    this.showAll();
  }

  get duration() {
    return this.to - this.from;
  }

  get zoomedIn() {
    return this.duration < this.end - this.start;
  }

  showAll() {
    this.from = this.start;
    this.to = this.end;
  }

  // Zooms in (factor above 1) or out, keeping the given instant still under the mouse.
  zoom(factor, instant) {
    const updated = Math.min(this.end - this.start, Math.max(MIN_DURATION_MS, this.duration / factor));
    this.from = instant - (instant - this.from) / this.duration * updated;
    this.to = this.from + updated;
    this.move(0);
  }

  // Moves the visible part, without leaving the recording.
  move(ms) {
    const duration = this.duration;
    this.from = Math.max(this.start, Math.min(this.end - duration, this.from + ms));
    this.to = this.from + duration;
  }
}

// "Round" step of the ticks: the closest one that gives at most the given number of them.
export function timeStep(durationMs, max) {
  return (TIME_STEPS_S.find(s => durationMs / (s * 1000) <= max) ?? TIME_STEPS_S.at(-1)) * 1000;
}

// The same for the values on the left of the chart.
export function valueStep(span, max) {
  return VALUE_STEPS.find(g => span / g <= max) ?? VALUE_STEPS.at(-1);
}
