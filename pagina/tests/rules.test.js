// Tests of colours, feels like and visible part of the chart: the same cases as ColorScaleTest, FeelsLikeTest and TimeWindowTest in
// the app.
import assert from 'node:assert/strict';
import { test } from 'node:test';
import { TimeWindow, colorScale, feelsLike, figures, timeStep, valueStep } from '../src/rules.js';

const HOUR = 3_600_000;
const close = (actual, expected, error = 0.0001) => assert.ok(Math.abs(actual - expected) <= error, `${actual} instead of ${expected}`);
const check = (w, from, to) => {
  close(w.from, from, 1);
  close(w.to, to, 1);
};

test('the scale follows minimum and maximum, never less than two degrees', () => {
  const s = colorScale([12, -3, 5].map(degrees => ({ degrees })));
  assert.deepEqual([s.min, s.max], [-3, 12]);
  const still = colorScale([{ degrees: 18.9 }, { degrees: 18.9 }]);
  close(still.min, 17.9);
  close(still.max, 19.9);
});

test('feels-like temperature', () => {
  close(feelsLike(0, 100), 0.33 * 6.105 - 4);
  close(feelsLike(0, 50), 0.33 * 6.105 / 2 - 4);
  close(feelsLike(30, 70), 30 + 0.33 * 42.4 * 0.7 - 4, 0.1);
});

test('it zooms in around the mouse, without leaving the recording', () => {
  const w = new TimeWindow(0, 2 * HOUR);
  assert.equal(w.zoomedIn, false);
  w.zoom(2, 0.5 * HOUR);
  check(w, 0.25 * HOUR, 1.25 * HOUR);
  assert.equal(w.zoomedIn, true);
  w.move(10 * HOUR);
  check(w, HOUR, 2 * HOUR);
  w.move(-10 * HOUR);
  check(w, 0, HOUR);
  w.zoom(0.01, 0);
  check(w, 0, 2 * HOUR);
  assert.equal(w.zoomedIn, false);
  w.zoom(1000, HOUR);
  close(w.duration, 60_000, 1);
});

test('a very short recording shows one minute', () => {
  const w = new TimeWindow(1000, 3000);
  check(w, 1000, 61_000);
  w.zoom(8, 2000);
  check(w, 1000, 61_000);
});

test('ticks, and numbers the Italian way', () => {
  assert.equal(timeStep(2 * HOUR, 5), 1800_000);
  assert.equal(timeStep(5 * 60_000, 5), 60_000);
  assert.equal(valueStep(2, 4), 0.5);
  assert.equal(valueStep(18, 4), 5);
  assert.equal(figures(1531, 0), '1.531');
  assert.equal(figures(-3.25, 1), '-3,3');
});
