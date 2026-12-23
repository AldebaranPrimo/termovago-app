// The top of the home page: a whole walk drawn in the colours of the temperature, to follow by dragging the slider or moving over it.
// It shows in one gesture what the app does. The walk is made up, the colours are the app's.
import { colorScale, degreesColor, figures } from './rules.js';
import { texts } from './texts.js';
import walk from './walk.json';

const SVG = 'http://www.w3.org/2000/svg';
const DURATION_MS = 9000;   // how long the walk that starts by itself on opening lasts
const byId = id => document.getElementById(id);
const points = walk.points.map(([x, y, degrees, time]) => ({ x, y, degrees, time }));
const scale = colorScale(points);
const slider = byId('slider');
const marker = byId('marker');
let running = 0;

function element(name, attributes) {
  const e = document.createElementNS(SVG, name);
  for (const [k, v] of Object.entries(attributes)) {
    e.setAttribute(k, v);
  }
  return e;
}

// A short stroke for each pair of points, each in the colour of its temperature.
function draw() {
  byId('walk').setAttribute('viewBox', `-40 -60 1080 ${walk.height + 110}`);
  const line = byId('line');
  for (let i = 1; i < points.length; i++) {
    const [a, b] = [points[i - 1], points[i]];
    line.append(element('line', { x1: a.x, y1: a.y, x2: b.x, y2: b.y, stroke: degreesColor(b.degrees, scale) }));
  }
  for (const index of walk.notes) {
    byId('notes').append(element('circle', { cx: points[index].x, cy: points[index].y, r: 9 }));
  }
}

// Takes the marker to a point of the walk and writes its temperature, its time and, if one was taken nearby, the note.
function goTo(index) {
  const p = points[index];
  marker.setAttribute('cx', p.x);
  marker.setAttribute('cy', p.y);
  marker.setAttribute('fill', degreesColor(p.degrees, scale));
  const degrees = figures(p.degrees, 1);
  const note = texts.walkNotes[walk.notes.findIndex(place => Math.abs(place - index) <= 6)];
  byId('degrees').textContent = `${degrees} °C`;
  byId('degrees').style.color = degreesColor(p.degrees, scale);
  byId('moment').textContent = texts.moment(p.time, note);
  slider.value = index;
  slider.setAttribute('aria-valuetext', texts.spokenDegrees(p.time, degrees, note));
}

// The walk runs by itself once, until it is touched; never if the system asks for less animation.
function run() {
  const start = performance.now();
  const step = now => {
    const part = Math.min(1, (now - start) / DURATION_MS);
    goTo(Math.round(part * (points.length - 1)));
    if (part < 1) {
      running = requestAnimationFrame(step);
    }
  };
  running = requestAnimationFrame(step);
}

draw();
const coldest = points.reduce((m, p, i) => p.degrees < points[m].degrees ? i : m, 0);
slider.max = points.length - 1;
goTo(coldest);
if (!matchMedia('(prefers-reduced-motion: reduce)').matches) {
  run();
}

slider.addEventListener('input', () => {
  cancelAnimationFrame(running);
  goTo(Number(slider.value));
});
byId('walk').addEventListener('pointermove', e => {
  const q = new DOMPoint(e.clientX, e.clientY).matrixTransform(byId('walk').getScreenCTM().inverse());
  let closest = 0;
  points.forEach((p, i) => {
    if (Math.hypot(p.x - q.x, p.y - q.y) < Math.hypot(points[closest].x - q.x, points[closest].y - q.y)) {
      closest = i;
    }
  });
  cancelAnimationFrame(running);
  goTo(closest);
});
