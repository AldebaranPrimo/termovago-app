// The map of a recording at full screen: the whole route coloured by temperature, with the legend below and an icon to switch to
// the chart. Tapping a point highlights it and shows time, temperature, humidity and feels-like temperature; tapping a saved
// note, in purple, shows that too. The coldest and the warmest point have a mark with the temperature. The first minutes, until
// the thermometer has settled to the outside air, are in grey. If the recording is in progress the route grows by itself and
// stays entirely in view, until the map is moved or zoomed: from then on the area being viewed does not move. The drawing of the
// route is in Route.
package it.marcopreti.termovago;

import android.graphics.PointF;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.geometry.LatLngBounds;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapView;
import org.maplibre.geojson.Feature;

import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

public class MapActivity extends TrackActivity {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT);
    private static final double MAX_INITIAL_ZOOM = 17;

    private MapView view;
    private MapLibreMap map;
    private Route route;
    private Track track;
    private boolean movedByUser = false;
    private Track.TrackPoint tapped;
    private List<Note> notes = List.of();
    private Note tappedNote;
    private List<Track.TrackPoint> extremes = List.of();   // the coldest and the warmest, if different enough

    private TextView detail;
    private View bar;
    private LinearLayout numbers;

    @Override
    protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        MapLibre.getInstance(this);   // must be called before creating the MapView
        build(savedState);
        view.getMapAsync(m -> {
            map = m;
            map.addOnMapClickListener(this::onTouch);
            map.addOnCameraMoveStartedListener(reason ->
                    movedByUser |= reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE);
            Route.prepare(this, map, p -> {
                route = p;
                draw();
            });
        });
    }

    // Redrawing hours of route costs more than adding a point to the chart: while recording, every 5 seconds is enough.
    @Override
    protected long intervalMs() {
        return 5000;
    }

    // Readings and map arrive in any order: drawing happens when both are there.
    @Override
    protected void show(Track t) {
        track = t;
        notes = notes();
        detail.setMinLines(notes.isEmpty() ? 2 : 3);   // a note takes one more line
        writeLegend();
        draw();
    }

    @Override
    protected void unreadable() {
        detail.setText(R.string.unreadable);
    }

    private void draw() {
        if (route == null || track == null || track.points.isEmpty()) {
            return;
        }
        route.show(track, 0);
        extremes = track.extremes();
        route.showExtremes(this, extremes);
        route.showNotes(notes);
        State s = RecordingService.state();
        if (inProgress() && s.lat != null) {
            route.markPosition(s.lat, s.lon);
        }
        if (!movedByUser) {
            frame(track.points);
        }
    }

    // The whole route on the screen. Someone who stayed still would get a frame of a few metres: that is why the zoom has a
    // limit.
    private void frame(List<Track.TrackPoint> points) {
        LatLngBounds.Builder bounds = new LatLngBounds.Builder();
        boolean identical = true;
        Track.TrackPoint first = points.get(0);
        for (Track.TrackPoint p : points) {
            bounds.include(new LatLng(p.lat, p.lon));
            identical &= p.lat == first.lat && p.lon == first.lon;
        }
        if (identical) {   // a bounding box needs at least two different points
            map.moveCamera(CameraUpdateFactory.newLatLngZoom(new LatLng(first.lat, first.lon), MAX_INITIAL_ZOOM));
            return;
        }
        map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds.build(), Ui.dp(this, 40)));
        if (map.getCameraPosition().zoom > MAX_INITIAL_ZOOM) {
            map.moveCamera(CameraUpdateFactory.zoomTo(MAX_INITIAL_ZOOM));
        }
    }

    // Highlights and shows the reading nearest to the tap, with a margin as wide as a finger; a tap far from the route removes
    // the highlight. Returns whether it found something.
    private boolean onTouch(LatLng where) {
        if (route == null || track == null) {
            return false;   // map or readings are still loading
        }
        PointF p = map.getProjection().toScreenLocation(where);
        int finger = Ui.dp(this, 16);
        RectF around = new RectF(p.x - finger, p.y - finger, p.x + finger, p.y + finger);
        // Notes first: they lie above the route, and there is always a reading underneath too.
        List<Feature> marked = map.queryRenderedFeatures(around, Route.LAYER_NOTES);
        tappedNote = marked.isEmpty() ? null : notes.get(marked.get(0).getNumberProperty(Route.PLACE).intValue());
        if (tappedNote != null) {
            tapped = null;
            route.highlight(tappedNote.lat, tappedNote.lon, 0);   // the colour is not visible: it is covered
            writeLegend();
            return true;
        }
        // Then the coldest and the warmest: whoever taps the mark wants that reading, not one next to it.
        List<Feature> marks = map.queryRenderedFeatures(around, Route.LAYER_EXTREMES);
        if (!marks.isEmpty()) {
            tapped = extremes.get(marks.get(0).getNumberProperty(Route.PLACE).intValue());
            route.highlight(tapped);
            writeLegend();
            return true;
        }
        List<Feature> found = map.queryRenderedFeatures(around, Route.LAYER_POINTS);
        tapped = null;
        double shortest = Double.MAX_VALUE;
        for (Feature f : found) {
            Track.TrackPoint point = track.points.get(f.getNumberProperty(Route.PLACE).intValue());
            PointF q = map.getProjection().toScreenLocation(new LatLng(point.lat, point.lon));
            double distance = Math.hypot(q.x - p.x, q.y - p.y);
            if (distance < shortest) {
                shortest = distance;
                tapped = point;
            }
        }
        route.highlight(tapped);
        writeLegend();
        return tapped != null;
    }

    // Above the colour bar, the tapped reading, or how many there are; below it, minimum, middle and maximum of the scale.
    private void writeLegend() {
        int all = track.readings.size();
        int onTheMap = track.points.size();
        bar.setVisibility(onTheMap == 0 ? View.INVISIBLE : View.VISIBLE);
        numbers.setVisibility(onTheMap == 0 ? View.INVISIBLE : View.VISIBLE);
        if (tappedNote != null) {
            Track.TrackPoint p = track.nearest(tappedNote.ms());
            detail.setText(getString(R.string.note, tappedNote.text,
                    p == null ? getString(R.string.note_alone, TIME.format(tappedNote.time)) : describe(p)));
        } else if (tapped != null) {
            detail.setText(describe(tapped));
        } else if (onTheMap == 0) {
            detail.setText(getString(R.string.no_positions, all));
            return;
        } else {
            String hint = onTheMap == all ? getString(R.string.tap_point, all)
                    : getString(R.string.tap_point_partial, onTheMap, all);
            if (!notes.isEmpty()) {
                hint += "\n" + getString(R.string.in_purple);
            }
            long settling = track.settledMs() - track.readings.get(0).ms;
            if (settling > 0) {
                hint += "\n" + getString(R.string.in_grey, settling / 60_000.0);
            }
            detail.setText(hint);
        }
        ColorScale scale = ColorScale.forReadings(track.settled());
        double[] degrees = {scale.min, (scale.min + scale.max) / 2, scale.max};
        for (int i = 0; i < degrees.length; i++) {
            ((TextView) numbers.getChildAt(i)).setText(Language.number("%.1f °C", degrees[i]));
        }
    }

    private String describe(Track.TrackPoint p) {
        return getString(R.string.reading, TIME.format(p.time), p.tenths / 10.0, p.humidity,
                FeelsLike.degrees(p.tenths / 10.0, p.humidity));
    }

    private void build(Bundle savedState) {
        LinearLayout root = Ui.column(this);
        root.setFitsSystemWindows(true);
        int m = Ui.dp(this, 16);

        LinearLayout header = header(R.drawable.ic_chart, R.string.go_to_chart, ChartActivity.class);
        header.setPadding(m, m / 2, m / 2, m / 2);
        root.addView(header);

        view = new MapView(this);
        view.onCreate(savedState);
        root.addView(view, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));

        LinearLayout legend = Ui.column(this);
        legend.setPadding(m, m / 2, m, m);
        detail = Ui.text(this, 15, R.color.text, false);
        detail.setMinLines(2);   // constant height: otherwise the map shifts when the text changes
        legend.addView(detail);
        bar = new View(this);
        GradientDrawable colors = new GradientDrawable();
        colors.setOrientation(GradientDrawable.Orientation.LEFT_RIGHT);
        colors.setColors(ColorScale.COLORS, ColorScale.STEPS);
        colors.setCornerRadius(Ui.dp(this, 6));
        bar.setBackground(colors);
        LinearLayout.LayoutParams measure = Ui.withMargin(this);
        measure.height = Ui.dp(this, 12);
        legend.addView(bar, measure);
        numbers = new LinearLayout(this);
        for (int side : new int[] {Gravity.START, Gravity.CENTER, Gravity.END}) {
            TextView n = Ui.text(this, 14, R.color.text_secondary, false);
            n.setGravity(side);
            numbers.addView(n, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        }
        legend.addView(numbers);
        root.addView(legend);
        setContentView(root);
    }

    // ---- MapView asks to receive every step of the activity's life cycle ----

    @Override
    protected void onStart() {
        super.onStart();
        view.onStart();
    }

    @Override
    protected void onResume() {
        super.onResume();
        view.onResume();
    }

    @Override
    protected void onPause() {
        view.onPause();
        super.onPause();
    }

    @Override
    protected void onStop() {
        view.onStop();
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle output) {
        super.onSaveInstanceState(output);
        view.onSaveInstanceState(output);
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        view.onLowMemory();
    }

    @Override
    protected void onDestroy() {
        view.onDestroy();
        super.onDestroy();
    }
}
