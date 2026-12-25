// The page of a trip: it asks the server for the trip with the key in its address (server/server.js) and holds map, chart and texts
// together.
import { Chart } from './chart.js';
import { TripMap } from './map.js';
import { parseNotes, parseReadings, parseWeather, readingOfNote, routeExtremes, settledFrom } from './recording.js';
import { MIN_SPAN, colorScale, feelsLike, figures, weatherLine } from './rules.js';
import { texts, translatePage } from './texts.js';

const byId = id => document.getElementById(id);
let shown = null;                  // the trip on view
let map = null;                    // created with the first recording: before that there is no need to connect to OpenTopoMap
const TOUCH = matchMedia('(pointer: coarse)').matches;   // a phone or a tablet, without a mouse
// Lifting the finger does not clear what was touched, unlike a mouse moving away: it can be read at leisure, and in the other tab too.
const pointed = selection => { if (selection || !TOUCH) { select(selection); } };
const chart = new Chart(byId('chart'), pointed, zoomedIn => { byId('see-all').hidden = !zoomedIn; });

// Start date and time, in the recording's time zone: "19 Sept 2026, 09:12".
function date(r) {
  const time = r.readings[0].time;
  const day = new Date(time.slice(0, 10)).toLocaleDateString(texts.locale, { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'UTC' });
  return `${day}, ${time.slice(11, 16)}`;
}

// ---- Link ----

// The trip published by the app under the key in the address. While it loads, and if it does not arrive, the page says so in place
// of the map. The path and the names titolo, letture, note, meteo stay in Italian: they are in the trips already published and in the
// app versions already installed.
async function openLink(key) {
  const status = (title, detail) => {
    byId('status').textContent = title;
    byId('status-detail').textContent = detail;
    byId('go-home').hidden = detail === '';
  };
  status(texts.loading, '');
  let trip;
  try {
    const response = await fetch(`/api/trips/${key}`);
    if (response.status === 404) {
      status(texts.notValid, texts.notValidDetail);
      return;
    }
    if (!response.ok) {
      throw new Error(`response ${response.status}`);
    }
    trip = await response.json();
  } catch {
    status(texts.notLoaded, texts.notLoadedDetail);
    return;
  }
  const { readings, points } = parseReadings(trip.letture ?? '');
  if (readings.length === 0) {
    status(texts.empty, texts.emptyDetail);
    return;
  }
  show({ readings, points, title: trip.titolo ?? '', notes: parseNotes(trip.note ?? ''), weather: parseWeather(trip.meteo ?? '') });
}

// ---- What is on view ----

function show(r) {
  shown = r;
  byId('waiting').hidden = true;
  byId('view').hidden = false;
  byId('report').hidden = false;
  byId('report').querySelector('a').href = 'mailto:app@marcopreti.it'
    + `?subject=${encodeURIComponent(texts.reportSubject)}&body=${encodeURIComponent(location.href)}`;
  byId('title').textContent = r.title || date(r);
  byId('date').textContent = r.title ? date(r) : '';
  document.title = `${r.title || date(r)} — Termovago`;
  // The weather at the start and at the end, if its file has arrived; the data licence asks for the link next to it.
  const { weather } = r;
  byId('weather').hidden = weather.length === 0;
  byId('weather-lines').replaceChildren(...weather.map(m => {
    const line = document.createElement('p');
    line.textContent = weatherLine(m);
    return line;
  }));

  r.settledMs = settledFrom(r.readings);
  const settled = r.readings.filter(p => p.ms >= r.settledMs);
  const scale = colorScale(settled);
  const numbers = byId('legend').querySelectorAll('span');
  [scale.min, (scale.min + scale.max) / 2, scale.max].forEach((g, i) => { numbers[i].textContent = `${figures(g, 1)} °C`; });

  const hasMap = r.points.length > 0;
  byId('map').hidden = !hasMap;
  byId('legend').style.visibility = hasMap ? '' : 'hidden';
  byId('no-position').hidden = hasMap;
  byId('no-position').textContent = texts.noPosition(figures(r.readings.length, 0));
  if (hasMap) {
    map ??= new TripMap(byId('map'), pointed);
    map.show(r.points, r.notes, scale, r.settledMs, routeExtremes(r.points, r.settledMs, MIN_SPAN));
  }
  byId('map-reading').style.visibility = hasMap ? '' : 'hidden';
  chart.show(r.readings, r.notes, r.settledMs);
  byId('summary').textContent = byId('chart-summary').textContent = summary();
  byId('tabs').hidden = false;
  select(null);
}

// Whatever is under the mouse or the finger, on the map or on the chart, is highlighted in both and described below them; with nothing
// selected, the same place says how to do it.
function select(selection) {
  map?.highlight(selection);
  chart.highlight(selection);
  const reading = selection && describe(selection);
  const howToRead = texts.howToRead(shown.points.length > 0);
  byId('chart-summary').hidden = !!selection;
  byId('chart-reading').textContent = reading ?? (TOUCH ? texts.tapChart : howToRead);
  byId('map-reading').textContent = reading ?? (TOUCH ? texts.tapRoute : howToRead);
}

// How many readings there are and what purple and grey stand for.
function summary() {
  const all = shown.readings.length;
  const onMap = shown.points.length;
  const phrases = [onMap === all || onMap === 0 ? texts.readings(figures(all, 0))
    : texts.partialReadings(figures(onMap, 0), figures(all, 0))];
  if (shown.notes.length > 0) {
    phrases.push(texts.inPurple);
  }
  const settling = shown.settledMs - shown.readings[0].ms;
  if (settling > 0) {
    phrases.push(texts.inGrey(figures(settling / 60_000, 1)));
  }
  return phrases.join(' ');
}

function describe({ point, note }) {
  const p = note ? readingOfNote(shown.readings, note) : point;
  const lines = note ? [texts.note(note.text)] : [];
  if (!p) {
    lines.push(texts.noteAlone(note.time.slice(11, 19)));
    return lines.join('\n');
  }
  lines.push(texts.reading(p.time.slice(11, 19), figures(p.degrees, 1), p.humidity),
    texts.feelsLikeWithoutWind(figures(feelsLike(p.degrees, p.humidity), 1)));
  if (!note && !p.onMap) {
    lines.push(texts.notOnMap);
  }
  return lines.join('\n');
}

// ---- Controls ----

// A group of buttons of which only one is pressed: "name" is their data- attribute, onChoice receives its value.
function choice(name, onChoice) {
  const buttons = document.querySelectorAll(`button[data-${name}]`);
  for (const button of buttons) {
    button.addEventListener('click', () => {
      buttons.forEach(b => b.setAttribute('aria-pressed', b === button));
      onChoice(button.dataset[name]);
    });
  }
}

byId('see-all').addEventListener('click', () => chart.showAll());
choice('quantity', quantity => chart.choose(quantity));
choice('tab', tab => { document.body.dataset.tab = tab; });   // style.css shows the one chosen, on phones only

translatePage();

// The address of a link is just the key, for example /k7Fq9xT2mBpR4sVw. Without a key there is nothing to see here.
if (/^\/[A-Za-z0-9]{16}$/.test(location.pathname)) {
  openLink(location.pathname.slice(1));
} else {
  location.replace('/');
}
