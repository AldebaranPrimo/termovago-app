// From the files sent by the app to the readings to draw. The rules are those of Track, Note and Recording in the app, and must be
// kept the same; the file format is in docs/data-format.md. No access to the page: covered by tests/recording.test.js.

// A position older or less accurate than this does not tell where the temperature was measured.
const MAX_AGE_S = 10;
const MAX_ACCURACY_M = 50;
// No line is drawn between two readings further apart in time: nobody knows what happened in between.
export const MAX_GAP_MS = 60_000;

const COLUMNS = 12;
const TIME = /^\d{4}-\d\d-\d\dT\d\d:\d\d:\d\d(\.\d+)?(Z|[+-]\d\d:\d\d)$/;

function number(text) {
  if (!/^-?\d+(\.\d+)?$/.test(text)) {
    throw new Error('not a number');
  }
  return Number(text);
}

// The time is also kept as text, because it is shown in the time zone of the place where it was recorded, not in the PC's.
function instant(text) {
  const ms = TIME.test(text) ? Date.parse(text) : NaN;
  if (Number.isNaN(ms)) {
    throw new Error('not a time');
  }
  return ms;
}

function lines(text) {
  return text.split(/\r?\n/);
}

// Reads the CSV. "readings" holds them all, for the chart; "points" only those with a reliable position, for the map.
// Incomplete or unreadable lines are skipped, including the one with the column names.
export function parseReadings(text) {
  const readings = [];
  const points = [];
  for (const line of lines(text)) {
    const c = line.split(',');
    if (c.length !== COLUMNS) {
      continue;
    }
    try {
      const p = { time: c[0], ms: instant(c[0]), degrees: Math.round(number(c[2]) * 10) / 10 + 0, humidity: number(c[3]), onMap: false };
      if (c[6] !== '') {
        p.lat = number(c[6]);
        p.lon = number(c[7]);
        p.onMap = number(c[11]) <= MAX_AGE_S && (c[9] === '' || number(c[9]) <= MAX_ACCURACY_M);
      }
      readings.push(p);
      if (p.onMap) {
        // True if on the map it is joined to the previous point with a line.
        p.joined = points.length > 0 && p.ms - points.at(-1).ms <= MAX_GAP_MS;
        points.push(p);
      }
    } catch {
      // Unreadable number or date: the line is skipped, as in the app.
    }
  }
  return { readings, points };
}

// Reads the notes file. Notes taken without a reliable position have null lat and lon.
export function parseNotes(text) {
  const notes = [];
  for (const line of lines(text)) {
    const [time, lat, lon, ...rest] = line.split('\t');
    if (rest.length === 0) {
      continue;
    }
    try {
      const placed = lat !== '';
      notes.push({ time, ms: instant(time), lat: placed ? number(lat) : null, lon: placed ? number(lon) : null, text: rest.join('\t') });
    } catch {
      // Unreadable line: skipped, as with the readings.
    }
  }
  return notes;
}

// Reads the weather file, as Weather.read in the app: at most two lines, start and end. The values stay as the text Open-Meteo gave, by
// column name; downloaded is false if there was no network and they have not arrived yet.
// The column names (ora_dato and the others) and the values "inizio" and "fine" are those of the files already saved: they stay in
// Italian.
export function parseWeather(text) {
  const [header, ...rest] = lines(text);
  const names = header.split('\t');
  const weather = [];
  for (const line of rest) {
    const c = line.split('\t');
    if (c.length !== names.length || !['inizio', 'fine'].includes(c[0])) {
      continue;
    }
    try {
      const values = Object.fromEntries(names.map((n, i) => [n, c[i] === '' ? null : c[i]]));
      weather.push({ moment: c[0], time: c[1], ms: instant(c[1]), downloaded: values.ora_dato !== null, values });
    } catch {
      // Unreadable line: skipped, as in the app.
    }
  }
  return weather;
}

// Settling, as Track.settledMs in the app: on leaving home the thermometer still shows the temperature indoors. It has settled from the
// first instant at which, over the next 5 minutes, it changes by less than half a degree; beyond 30 minutes it is a real change of
// the air and nothing is left out. With a shorter window, a step of the thermometer (about half a degree) would pass for the end.
const SETTLING_WINDOW_MS = 5 * 60_000;
const SETTLING_THRESHOLD = 0.5;
const SETTLING_MAX_MS = 30 * 60_000;

// The instant from which the thermometer has settled: earlier readings are grey and do not count for the colours nor for the coldest
// and the warmest. It is the time of the first reading if there is nothing to leave out; -Infinity if there are no readings.
export function settledFrom(readings) {
  if (readings.length === 0) {
    return -Infinity;
  }
  const start = readings[0].ms;
  let later = 0;
  for (const p of readings) {
    if (p.ms - start > SETTLING_MAX_MS) {
      break;
    }
    while (later < readings.length - 1 && readings[later].ms < p.ms + SETTLING_WINDOW_MS) {
      later++;
    }
    const end = readings[later];
    if (end.ms < p.ms + SETTLING_WINDOW_MS) {
      break;   // a whole window of readings is not there yet
    }
    // In whole tenths, as in the app: with decimal numbers 0.5 could become 0.4999.
    if (Math.abs(Math.round(end.degrees * 10) - Math.round(p.degrees * 10)) < SETTLING_THRESHOLD * 10) {
      return p.ms;
    }
  }
  return start;
}

// The coldest and the warmest point among those on the map once the thermometer has settled, as Track.extremes in the app: if equal, the
// first one reached; none if the two are less than "span" degrees apart.
export function routeExtremes(points, fromMs, span) {
  let coldest = null;
  let warmest = null;
  for (const p of points) {
    if (p.ms < fromMs) {
      continue;
    }
    if (!coldest || p.degrees < coldest.degrees) {
      coldest = p;
    }
    if (!warmest || p.degrees > warmest.degrees) {
      warmest = p;
    }
  }
  return !coldest || Math.round((warmest.degrees - coldest.degrees) * 10) < span * 10 ? [] : [coldest, warmest];
}

// Index of the reading closest in time to the given instant (binary search: they are in time order).
export function nearest(readings, ms) {
  let from = 0;
  let to = readings.length - 1;
  while (from < to) {
    const middle = (from + to) >> 1;
    if (readings[middle].ms < ms) {
      from = middle + 1;
    } else {
      to = middle;
    }
  }
  return from > 0 && ms - readings[from - 1].ms <= readings[from].ms - ms ? from - 1 : from;
}

// What the thermometer showed when a note was written; null if the closest reading is more than a minute away.
export function readingOfNote(readings, note) {
  const p = readings[nearest(readings, note.ms)];
  return p && Math.abs(p.ms - note.ms) <= MAX_GAP_MS ? p : null;
}
