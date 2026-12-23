// The coloured route drawn on top of a MapLibre map, and the dot of the current position. Used by both the full-screen map and
// the small one. From the bottom: the outline, which sets the route off from the basemap; the lines between one reading and the
// next, in grey until the thermometer has settled; the points of the readings, visible even where the line breaks; the coldest
// and the warmest; the highlighted reading; the saved notes, in purple because the temperature scale does not use it; the dot;
// the captions of the coldest and the warmest. Below it all is the Basemap.
package it.marcopreti.termovago;

import android.content.Context;
import android.graphics.Color;

import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.Style;
import org.maplibre.android.style.expressions.Expression;
import org.maplibre.android.style.layers.CircleLayer;
import org.maplibre.android.style.layers.LineLayer;
import org.maplibre.android.style.layers.Property;
import org.maplibre.android.style.layers.PropertyFactory;
import org.maplibre.android.style.layers.SymbolLayer;
import org.maplibre.android.style.sources.GeoJsonSource;
import org.maplibre.geojson.Feature;
import org.maplibre.geojson.FeatureCollection;
import org.maplibre.geojson.LineString;
import org.maplibre.geojson.Point;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class Route {

    static final String LAYER_POINTS = "points";
    static final String LAYER_EXTREMES = "extremes";
    static final String LAYER_NOTES = "notes";
    static final String PLACE = "place";   // index in the list, to get back to the tapped reading or note

    private static final String DEGREES = "degrees";
    private static final String SETTLING = "settling";   // true for the readings before the thermometer settles
    private static final String CAPTION = "caption";
    private static final String SIDE = "side";
    private static final int POSITION_BLUE = 0xFF1A73E8;
    static final int NOTE_PURPLE = 0xFF9C3FE0;

    private final GeoJsonSource points = new GeoJsonSource("points");
    private final GeoJsonSource lines = new GeoJsonSource("lines");
    private final GeoJsonSource extremes = new GeoJsonSource("extremes");
    private final GeoJsonSource highlighted = new GeoJsonSource("highlighted");
    private final GeoJsonSource notes = new GeoJsonSource("notes");
    private final GeoJsonSource here = new GeoJsonSource("here");
    private final LineLayer linesLayer = new LineLayer("lines", "lines");
    private final CircleLayer pointsLayer = new CircleLayer(LAYER_POINTS, "points");
    private final CircleLayer extremesLayer = new CircleLayer(LAYER_EXTREMES, "extremes");
    private final CircleLayer highlightedLayer = new CircleLayer("highlighted", "highlighted");
    private long settledMs = Long.MIN_VALUE;   // of the last route shown, to highlight the earlier points in grey

    // Sets the basemap and hands over the route, still empty, ready to be filled.
    static void prepare(Context c, MapLibreMap map, Consumer<Route> ready) {
        Basemap.prepare(c, map, s -> ready.accept(new Route(c, s.style)));
    }

    private Route(Context c, Style style) {
        style.addSource(points);
        style.addSource(lines);
        style.addSource(extremes);
        style.addSource(highlighted);
        style.addSource(notes);
        style.addSource(here);
        style.addLayer(new LineLayer("outline", "lines").withProperties(
                PropertyFactory.lineColor(c.getColor(R.color.route_outline)),
                PropertyFactory.lineWidth(11f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND)));
        style.addLayer(linesLayer.withProperties(
                PropertyFactory.lineWidth(7f),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND)));
        style.addLayer(pointsLayer.withProperties(PropertyFactory.circleRadius(4.5f)));
        style.addLayer(extremesLayer.withProperties(
                PropertyFactory.circleRadius(8f),
                PropertyFactory.circleStrokeColor(c.getColor(R.color.route_outline)),
                PropertyFactory.circleStrokeWidth(3.5f)));
        // A dark disc under a smaller one with a white outline: it stands out from both the basemap and the route. It is wider
        // than the dot, which lies above it: if they coincide, both are visible.
        style.addLayer(new CircleLayer("highlighted_outline", "highlighted").withProperties(
                PropertyFactory.circleColor(c.getColor(R.color.route_outline)),
                PropertyFactory.circleRadius(15f)));
        style.addLayer(highlightedLayer.withProperties(
                PropertyFactory.circleRadius(9f),
                PropertyFactory.circleStrokeColor(Color.WHITE),
                PropertyFactory.circleStrokeWidth(3.5f)));
        style.addLayer(new CircleLayer(LAYER_NOTES, "notes").withProperties(
                PropertyFactory.circleColor(NOTE_PURPLE),
                PropertyFactory.circleRadius(8f),
                PropertyFactory.circleStrokeColor(Color.WHITE),
                PropertyFactory.circleStrokeWidth(2.5f)));
        style.addLayer(new CircleLayer("here", "here").withProperties(
                PropertyFactory.circleColor(POSITION_BLUE),
                PropertyFactory.circleRadius(6f),
                PropertyFactory.circleStrokeColor(Color.WHITE),
                PropertyFactory.circleStrokeWidth(3f)));
        // Always visible, even above the names on the map: max above its point and min below, so they do not cover each other
        // when they are close. The font is the one in assets/fonts: it is there offline too.
        style.addLayer(new SymbolLayer("extremes_captions", "extremes").withProperties(
                PropertyFactory.textField(Expression.get(CAPTION)),
                PropertyFactory.textFont(new String[] {"NotoSans"}),
                PropertyFactory.textSize(16f),
                PropertyFactory.textColor(c.getColor(R.color.route_outline)),
                PropertyFactory.textHaloColor(Color.WHITE),
                PropertyFactory.textHaloWidth(2.5f),
                PropertyFactory.textAnchor(Expression.get(SIDE)),
                PropertyFactory.textRadialOffset(1.1f),
                PropertyFactory.textAllowOverlap(true),
                PropertyFactory.textIgnorePlacement(true)));
    }

    // Redraws the route of a track, from the point at index "first" onwards: coloured by temperature from when the thermometer
    // has settled, in grey before that.
    void show(Track track, int first) {
        List<Track.TrackPoint> all = track.points;
        settledMs = track.settledMs();
        List<Feature> newPoints = new ArrayList<>();
        List<Feature> newLines = new ArrayList<>();
        Point previous = null;
        for (int i = first; i < all.size(); i++) {
            Track.TrackPoint p = all.get(i);
            Point where = Point.fromLngLat(p.lon, p.lat);
            Feature point = Feature.fromGeometry(where);
            point.addNumberProperty(DEGREES, p.tenths / 10.0);
            point.addNumberProperty(PLACE, i);
            point.addBooleanProperty(SETTLING, p.ms < settledMs);
            newPoints.add(point);
            if (p.connected && previous != null) {
                Feature line = Feature.fromGeometry(LineString.fromLngLats(List.of(previous, where)));
                line.addNumberProperty(DEGREES, p.tenths / 10.0);
                line.addBooleanProperty(SETTLING, p.ms < settledMs);
                newLines.add(line);
            }
            previous = where;
        }
        points.setGeoJson(FeatureCollection.fromFeatures(newPoints));
        lines.setGeoJson(FeatureCollection.fromFeatures(newLines));
        Expression color = color(ColorScale.forReadings(track.settled()));
        linesLayer.setProperties(PropertyFactory.lineColor(color));
        pointsLayer.setProperties(PropertyFactory.circleColor(color));
        extremesLayer.setProperties(PropertyFactory.circleColor(color));
        highlightedLayer.setProperties(PropertyFactory.circleColor(color));
    }

    // Marks the coldest and the warmest point, in the order of Track.extremes(), each with its temperature.
    void showExtremes(Context c, List<Track.TrackPoint> coldAndWarm) {
        List<Feature> marks = new ArrayList<>();
        for (int i = 0; i < coldAndWarm.size(); i++) {
            Track.TrackPoint p = coldAndWarm.get(i);
            Feature mark = Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat));
            mark.addNumberProperty(DEGREES, p.tenths / 10.0);
            mark.addNumberProperty(PLACE, i);
            mark.addStringProperty(CAPTION, c.getString(i == 0 ? R.string.min_label : R.string.max_label, p.tenths / 10.0));
            mark.addStringProperty(SIDE, i == 0 ? Property.TEXT_ANCHOR_TOP : Property.TEXT_ANCHOR_BOTTOM);
            marks.add(mark);
        }
        extremes.setGeoJson(FeatureCollection.fromFeatures(marks));
    }

    // Enlarges a reading, in the colour of its temperature; null removes the highlight. It stays even when the route grows.
    void highlight(Track.TrackPoint p) {
        if (p == null) {
            highlighted.setGeoJson(FeatureCollection.fromFeatures(List.of()));
        } else {
            Feature point = Feature.fromGeometry(Point.fromLngLat(p.lon, p.lat));
            point.addNumberProperty(DEGREES, p.tenths / 10.0);
            point.addBooleanProperty(SETTLING, p.ms < settledMs);
            highlighted.setGeoJson(point);
        }
    }

    // The same at any place. It is for the notes: their purple circle lies above, and the ring is visible around it.
    void highlight(double lat, double lon, double degrees) {
        Feature point = Feature.fromGeometry(Point.fromLngLat(lon, lat));
        point.addNumberProperty(DEGREES, degrees);
        highlighted.setGeoJson(point);
    }

    // Draws the saved notes; those without a position are left out.
    void showNotes(List<Note> all) {
        List<Feature> marks = new ArrayList<>();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).lat != null) {
                Feature mark = Feature.fromGeometry(Point.fromLngLat(all.get(i).lon, all.get(i).lat));
                mark.addNumberProperty(PLACE, i);
                marks.add(mark);
            }
        }
        notes.setGeoJson(FeatureCollection.fromFeatures(marks));
    }

    // Moves the blue dot of the current position.
    void markPosition(double lat, double lon) {
        here.setGeoJson(Point.fromLngLat(lon, lat));
    }

    private static Expression color(ColorScale scale) {
        Expression.Stop[] steps = new Expression.Stop[ColorScale.COLORS.length];
        for (int i = 0; i < steps.length; i++) {
            steps[i] = Expression.stop(scale.degrees(i), Expression.color(ColorScale.COLORS[i]));
        }
        return Expression.switchCase(Expression.toBool(Expression.get(SETTLING)),
                Expression.color(ColorScale.SETTLING_GREY),
                Expression.interpolate(Expression.linear(), Expression.get(DEGREES), steps));
    }
}
