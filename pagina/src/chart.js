// The chart over time of temperature, feels like or humidity: same drawing as ChartView in the app, with the first minutes in grey
// until the thermometer has settled. The wheel zooms in on the time under the mouse, dragging moves along; the values adapt to the
// visible part. TimeWindow decides what is in view.
import { MAX_GAP_MS, nearest } from './recording.js';
import { COLORS, GREY, QUANTITIES, STOPS, TimeWindow, colorScale, figures, timeStep, valueRange, valueStep } from './rules.js';

const PURPLE = '#9c3fe0';
const TEXT_PX = 13;
const NEAR_PX = 5;   // how far the mouse can be from the line of a note

// The chart, on a canvas of the page. It redraws itself when the canvas changes size or the system changes theme.
export class Chart {
  // onSelect receives the reading or the note under the mouse, { point } or { note }, or null; onZoom whether it is zoomed in.
  constructor(canvas, onSelect, onZoom) {
    this.canvas = canvas;
    this.onSelect = onSelect;
    this.onZoom = onZoom;
    this.readings = [];
    this.notes = [];
    this.settledMs = -Infinity;
    this.quantity = QUANTITIES.temperature;
    this.selection = null;
    new ResizeObserver(() => this.draw()).observe(canvas);
    matchMedia('(prefers-color-scheme: dark)').addEventListener('change', () => this.draw());
    this.listen();
  }

  // The readings before settledMs are drawn in grey and do not count for the colours.
  show(readings, notes, settledMs) {
    this.readings = readings;
    this.notes = notes;
    this.settledMs = settledMs;
    this.timeWindow = new TimeWindow(readings[0].ms, readings.at(-1).ms);
    this.changed();
  }

  // Changes what is shown, without touching the part of time zoomed in on.
  choose(quantity) {
    this.quantity = QUANTITIES[quantity];
    this.requestDraw();
  }

  highlight(selection) {
    this.selection = selection;
    this.requestDraw();
  }

  showAll() {
    this.timeWindow.showAll();
    this.changed();
  }

  changed() {
    this.onZoom(this.timeWindow.zoomedIn);
    this.requestDraw();
  }

  listen() {
    let held = null;   // where the mouse was while dragging
    this.canvas.addEventListener('pointerdown', e => {
      held = e.offsetX;
      this.canvas.setPointerCapture(e.pointerId);
      if (this.area) {
        this.onSelect(this.under(e.offsetX));   // a finger that taps does not move
      }
    });
    this.canvas.addEventListener('pointermove', e => {
      if (!this.area) {
        return;
      }
      if (held !== null) {
        this.timeWindow.move((held - e.offsetX) * this.timeWindow.duration / this.area.width);
        held = e.offsetX;
        this.changed();
      }
      this.onSelect(this.under(e.offsetX));
    });
    for (const event of ['pointerup', 'pointercancel']) {
      this.canvas.addEventListener(event, () => { held = null; });
    }
    this.canvas.addEventListener('pointerleave', () => this.onSelect(null));
    this.canvas.addEventListener('wheel', e => {
      e.preventDefault();
      if (this.area) {
        const step = e.deltaY * (e.deltaMode === WheelEvent.DOM_DELTA_LINE ? 33 : 1);
        this.timeWindow.zoom(Math.exp(-step * 0.0015), this.instant(e.offsetX));
        this.changed();
        this.onSelect(this.under(e.offsetX));
      }
    }, { passive: false });
  }

  instant(x) {
    const inside = Math.max(0, Math.min(1, (x - this.area.left) / this.area.width));
    return this.timeWindow.from + inside * this.timeWindow.duration;
  }

  x(ms) {
    return this.area.left + (ms - this.timeWindow.from) / this.timeWindow.duration * this.area.width;
  }

  under(x) {
    const distance = n => Math.abs(this.x(n.ms) - x);
    const note = this.notes.filter(n => this.visible(n.ms) && distance(n) <= NEAR_PX).sort((a, b) => distance(a) - distance(b))[0];
    return note ? { note } : { point: this.readings[nearest(this.readings, this.instant(x))] };
  }

  visible(ms) {
    return ms >= this.timeWindow.from && ms <= this.timeWindow.to;
  }

  // Several changes at the same moment give a single drawing.
  requestDraw() {
    this.pending ??= requestAnimationFrame(() => this.draw());
  }

  draw() {
    cancelAnimationFrame(this.pending);
    this.pending = null;
    const { clientWidth: width, clientHeight: height } = this.canvas;
    if (this.readings.length === 0 || width === 0 || height === 0) {
      return;
    }
    this.canvas.width = Math.round(width * devicePixelRatio);
    this.canvas.height = Math.round(height * devicePixelRatio);
    const c = this.canvas.getContext('2d');
    c.scale(devicePixelRatio, devicePixelRatio);
    const theme = getComputedStyle(this.canvas);
    const color = name => theme.getPropertyValue(name).trim();
    c.font = `${TEXT_PX}px ${theme.fontFamily}`;

    // From the reading just before to the one just after the visible part, so that the line reaches the edges.
    const first = Math.max(0, nearest(this.readings, this.timeWindow.from) - 1);
    const last = Math.min(this.readings.length - 1, nearest(this.readings, this.timeWindow.to) + 1);
    const seen = this.readings.slice(first, last + 1);
    const { value, minSpan, unit } = this.quantity;
    const { min, max } = valueRange(seen.map(value), minSpan);
    const margin = (max - min) * 0.05;
    const low = min - margin;
    const high = max + margin;

    // The left margin is fixed, otherwise when zooming in the chart would shift every time the labels change.
    const left = 18 + c.measureText('−88,8 °C').width;
    const area = { left, width: width - 16 - left, top: 12, bottom: height - 12 - TEXT_PX * 1.6 };
    area.height = area.bottom - area.top;
    if (area.width <= 0 || area.height <= 0) {
      return;
    }
    this.area = area;
    const y = v => area.bottom - (v - low) / (high - low) * area.height;
    const line = (x1, y1, x2, y2) => {
      c.beginPath();
      c.moveTo(x1, y1);
      c.lineTo(x2, y2);
      c.stroke();
    };

    c.strokeStyle = color('--grid');
    c.fillStyle = color('--text-secondary');
    c.lineWidth = 1;
    c.textAlign = 'right';
    const step = valueStep(high - low, Math.max(2, Math.floor(area.height / 36)));
    for (let i = Math.ceil(low / step); i * step <= high; i++) {
      line(left, y(i * step), left + area.width, y(i * step));
      c.fillText(figures(i * step, step < 1 ? 1 : 0) + unit, left - 6, y(i * step) + TEXT_PX * 0.35);
    }
    this.drawTimes(c, line, width);

    for (const n of this.notes) {
      if (this.visible(n.ms)) {
        c.strokeStyle = PURPLE;
        c.lineWidth = n === this.selection?.note ? 5 : 2;
        line(this.x(n.ms), area.top, this.x(n.ms), area.bottom);
      }
    }

    c.save();
    c.beginPath();
    c.rect(left - 2, 0, area.width + 10, area.bottom + 2);
    c.clip();
    this.drawLine(c, seen, y);
    const text = color('--text');
    const end = this.readings.at(-1);
    const circle = (p, radius) => {
      c.beginPath();
      c.arc(this.x(p.ms), y(value(p)), radius, 0, 2 * Math.PI);
      c.fill();
    };
    c.fillStyle = text;
    if (end.ms <= this.timeWindow.to) {
      circle(end, 5);
    }
    const selected = this.selection?.point;
    if (selected && this.visible(selected.ms)) {
      c.strokeStyle = text;
      c.lineWidth = 1;
      line(this.x(selected.ms), area.top, this.x(selected.ms), area.bottom);
      circle(selected, 8);
      c.fillStyle = color('--surface');
      circle(selected, 4);
    }
    c.restore();
  }

  // The clock time in the place of the recording, at round intervals. The time zone is that of the last reading.
  drawTimes(c, line, width) {
    const { left, width: areaWidth, top, bottom } = this.area;
    const last = this.readings.at(-1);
    const offset = Date.parse(last.time.slice(0, 19) + 'Z') - Math.floor(last.ms / 1000) * 1000;
    const step = timeStep(this.timeWindow.duration, Math.max(2, Math.floor(areaWidth / 80)));
    c.textAlign = 'center';
    for (let t = Math.ceil((this.timeWindow.from + offset) / step) * step - offset; t <= this.timeWindow.to; t += step) {
      const x = this.x(t);
      line(x, top, x, bottom);
      const time = new Date(t + offset).toISOString().slice(11, step < 60_000 ? 19 : 16);
      const half = c.measureText(time).width / 2;
      // The first and the last label move away from the edge, otherwise they would be cut off.
      c.fillText(time, Math.max(left, Math.min(x, width - half)), bottom + TEXT_PX * 1.5);
    }
  }

  // The colour follows the scale of the whole recording, as on the map: it does not change when zooming in. Humidity has a single
  // colour: from blue to red would suggest degrees.
  drawLine(c, seen, y) {
    const { value, isDegrees } = this.quantity;
    c.strokeStyle = COLORS[0];
    if (isDegrees) {
      const scale = colorScale(this.readings.filter(p => p.ms >= this.settledMs), value);
      const gradient = c.createLinearGradient(0, y(scale.min), 0, y(scale.max));
      COLORS.forEach((color, i) => gradient.addColorStop(STOPS[i], color));
      c.strokeStyle = gradient;
    }
    c.lineWidth = 3;
    c.lineCap = 'round';
    c.lineJoin = 'round';
    c.beginPath();
    let previous = -Infinity;
    for (const p of seen) {
      const x = this.x(p.ms);
      if (p.ms - previous > MAX_GAP_MS) {
        c.moveTo(x - 0.01, y(value(p)));   // a stroke of zero length would not be drawn: this way an isolated reading shows too
      }
      c.lineTo(x, y(value(p)));
      previous = p.ms;
    }
    c.stroke();

    // The stretch before settling gone over in grey, up to the first good point so as to leave no gaps.
    c.strokeStyle = GREY;
    c.beginPath();
    previous = -Infinity;
    for (const p of seen) {
      const x = this.x(p.ms);
      const joined = p.ms - previous <= MAX_GAP_MS;
      if (p.ms >= this.settledMs) {
        if (joined) {
          c.lineTo(x, y(value(p)));
        }
        break;
      }
      if (!joined) {
        c.moveTo(x - 0.01, y(value(p)));
      }
      c.lineTo(x, y(value(p)));
      previous = p.ms;
    }
    c.stroke();
  }
}
