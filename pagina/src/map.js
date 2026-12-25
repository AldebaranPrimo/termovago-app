// The map: OpenTopoMap background and coloured route, with the same layers, sizes and colours as Route in the app: the first minutes
// in grey, until the thermometer has settled, and a mark on the coldest and on the warmest point.
import * as maplibregl from 'maplibre-gl';
import 'maplibre-gl/dist/maplibre-gl.css';
import workerUrl from 'maplibre-gl/dist/maplibre-gl-worker.mjs?worker&url';
import { COLORS, GREY, STOPS, figures } from './rules.js';
import { texts } from './texts.js';

maplibregl.setWorkerUrl(workerUrl);

const DARK = '#16263a';
const PURPLE = '#9c3fe0';
const MAX_INITIAL_ZOOM = 17;
const NEAR_PX = 16;   // how far the mouse can be from the route
const EMPTY = { type: 'FeatureCollection', features: [] };

const STYLE = {
  version: 8,
  sources: {
    topographic: {
      type: 'raster', tileSize: 256, maxzoom: 17,
      tiles: ['a', 'b', 'c'].map(s => `https://${s}.tile.opentopomap.org/{z}/{x}/{y}.png`),
      attribution: '<a href="https://www.openstreetmap.org/copyright">© OpenStreetMap</a>, SRTM | '
        + '<a href="https://opentopomap.org">© OpenTopoMap</a> (CC-BY-SA)',
    },
    ...Object.fromEntries(['lines', 'points', 'extremes', 'highlighted', 'notes'].map(name => [name, { type: 'geojson', data: EMPTY }])),
  },
  layers: [
    { id: 'paper', type: 'background', paint: { 'background-color': '#f2f1ec' } },
    { id: 'topographic', type: 'raster', source: 'topographic' },
    { id: 'border', type: 'line', source: 'lines', layout: { 'line-cap': 'round' }, paint: { 'line-color': DARK, 'line-width': 11 } },
    { id: 'lines', type: 'line', source: 'lines', layout: { 'line-cap': 'round' }, paint: { 'line-width': 7 } },
    { id: 'points', type: 'circle', source: 'points', paint: { 'circle-radius': 4.5 } },
    { id: 'extremes', type: 'circle', source: 'extremes',
      paint: { 'circle-radius': 8, 'circle-stroke-color': DARK, 'circle-stroke-width': 3.5 } },
    { id: 'highlighted_outline', type: 'circle', source: 'highlighted', paint: { 'circle-color': DARK, 'circle-radius': 15 } },
    { id: 'highlighted', type: 'circle', source: 'highlighted',
      paint: { 'circle-radius': 9, 'circle-stroke-color': '#fff', 'circle-stroke-width': 3.5 } },
    { id: 'notes', type: 'circle', source: 'notes',
      paint: { 'circle-color': PURPLE, 'circle-radius': 8, 'circle-stroke-color': '#fff', 'circle-stroke-width': 2.5 } },
  ],
};

const TEXTS = {
  'NavigationControl.ZoomIn': texts.zoomIn,
  'NavigationControl.ZoomOut': texts.zoomOut,
  'AttributionControl.ToggleAttribution': texts.credits,
  'Map.Title': texts.mapDescribed,
};

function pointFeature(lat, lon, properties) {
  return { type: 'Feature', properties, geometry: { type: 'Point', coordinates: [lon, lat] } };
}

// The map of a trip. It is not called Map, which in JavaScript is already something else.
export class TripMap {
  // onSelect receives the reading or the note under the mouse, { point } or { note }, and null when the mouse moves away from it.
  constructor(container, onSelect) {
    this.points = [];
    this.notes = [];
    this.moved = false;   // once the map has been moved by hand, it is no longer framed automatically
    this.settledMs = -Infinity;
    this.labels = [];     // "min" and "max": page elements above the map, which therefore needs no fonts to download
    this.map = new maplibregl.Map({ container, style: STYLE, locale: TEXTS, center: [12, 45.8], zoom: 6,
      dragRotate: false, pitchWithRotate: false, touchPitch: false, maxZoom: 20 });
    this.map.touchZoomRotate.disableRotation();
    this.map.keyboard.disableRotation();
    this.map.addControl(new maplibregl.NavigationControl({ showCompass: false }));
    this.ready = new Promise(done => this.map.once('style.load', done));
    this.map.on('movestart', e => this.moved ||= !!e.originalEvent);
    this.map.on('resize', () => this.moved || this.frame());
    for (const event of ['mousemove', 'click']) {   // click: a finger that taps does not move
      this.map.on(event, e => onSelect(this.under(e.point)));
    }
    this.map.on('mouseout', () => onSelect(null));
  }

  // Draws a recording and frames all of it. The readings before settledMs in grey; extremes is the coldest and the warmest, in this
  // order, or none.
  async show(points, notes, scale, settledMs, extremes) {
    this.points = points;
    this.notes = notes;
    this.moved = false;
    await this.ready;
    if (this.points !== points) {
      return;   // another one has been chosen in the meantime
    }
    this.settledMs = settledMs;
    const properties = p => ({ degrees: p.degrees, settling: p.ms < settledMs });
    const lines = [];
    for (let i = 1; i < points.length; i++) {
      if (points[i].joined) {
        lines.push({ type: 'Feature', properties: properties(points[i]), geometry: { type: 'LineString',
          coordinates: [[points[i - 1].lon, points[i - 1].lat], [points[i].lon, points[i].lat]] } });
      }
    }
    this.fill('lines', lines);
    this.fill('points', points.map((p, i) => pointFeature(p.lat, p.lon, { ...properties(p), index: i })));
    this.fill('extremes', extremes.map(p => pointFeature(p.lat, p.lon, { degrees: p.degrees })));
    this.fill('notes', notes.flatMap((n, i) => n.lat === null ? [] : [pointFeature(n.lat, n.lon, { index: i })]));
    const color = ['case', ['to-boolean', ['get', 'settling']], GREY, ['interpolate', ['linear'], ['get', 'degrees'],
      ...COLORS.flatMap((c, i) => [scale.min + (scale.max - scale.min) * STOPS[i], c])]];
    for (const layer of ['points', 'extremes', 'highlighted']) {
      this.map.setPaintProperty(layer, 'circle-color', color);
    }
    this.map.setPaintProperty('lines', 'line-color', color);
    this.label(extremes);
    this.frame();
  }

  // "min" below the coldest and "max" above the warmest, as in the app: this way they do not overlap if the points are close.
  label(extremes) {
    this.labels.forEach(s => s.remove());
    this.labels = extremes.map((p, i) => {
      const label = document.createElement('div');
      label.className = 'extreme';
      label.textContent = `${i === 0 ? 'min' : 'max'} ${figures(p.degrees, 1)}°`;
      return new maplibregl.Marker({ element: label, anchor: i === 0 ? 'top' : 'bottom', offset: [0, i === 0 ? 14 : -14] })
        .setLngLat([p.lon, p.lat]).addTo(this.map);
    });
  }

  // Enlarges a reading, in the colour of its temperature, or circles a note; null removes the highlight.
  async highlight(selection) {
    await this.ready;
    const place = selection?.note ?? selection?.point;
    const visible = selection?.note ? place.lat !== null : place?.onMap;
    this.fill('highlighted', visible
      ? [pointFeature(place.lat, place.lon, { degrees: place.degrees ?? 0, settling: !selection.note && place.ms < this.settledMs })] : []);
  }

  fill(name, features) {
    this.map.getSource(name).setData({ type: 'FeatureCollection', features });
  }

  // Someone who stayed still would get a frame a few metres wide: the zoom therefore has a limit.
  frame() {
    if (this.points.length === 0) {
      return;
    }
    const bounds = new maplibregl.LngLatBounds();
    for (const p of this.points) {
      bounds.extend([p.lon, p.lat]);
    }
    this.map.fitBounds(bounds, { padding: 40, maxZoom: MAX_INITIAL_ZOOM, animate: false });
  }

  // The note or the reading closest to the mouse. Notes first: they lie above the route.
  under({ x, y }) {
    const around = [[x - NEAR_PX, y - NEAR_PX], [x + NEAR_PX, y + NEAR_PX]];
    for (const [layer, list, name] of [['notes', this.notes, 'note'], ['points', this.points, 'point']]) {
      let best = null;
      let shortest = Infinity;
      for (const f of this.map.getLayer(layer) ? this.map.queryRenderedFeatures(around, { layers: [layer] }) : []) {
        const found = list[f.properties.index];
        if (!found) {
          continue;   // the previous recording is still drawn
        }
        const q = this.map.project([found.lon, found.lat]);
        const distance = Math.hypot(q.x - x, q.y - y);
        if (distance < shortest) {
          shortest = distance;
          best = { [name]: found };
        }
      }
      if (best) {
        return best;
      }
    }
    return null;
  }
}
