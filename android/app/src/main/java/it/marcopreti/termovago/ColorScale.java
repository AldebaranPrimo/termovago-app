// Which colour each temperature has, on the map and on the chart: from blue to red, the same four colours as the icon. The scale
// adapts to the recording, so that even small differences can be seen; as a consequence the same colour can mean different
// temperatures in two recordings, which is why the map always shows the legend.
// Pure Java, covered by ColorScaleTest.
package it.marcopreti.termovago;

import java.util.List;
import java.util.function.ToDoubleFunction;

final class ColorScale {

    static final int[] COLORS = {0xFF3FA9F5, 0xFF4FD1A5, 0xFFFFC93C, 0xFFFF4B3E};
    // Where each colour falls between the minimum (0) and the maximum (1) of the scale.
    static final float[] STEPS = {0f, 0.38f, 0.65f, 1f};
    // The readings before the thermometer settles (Track.settledMs): grey, outside the scale.
    static final int SETTLING_GREY = 0xFF8C96A0;

    // Minimum span, in degrees: without it, an almost constant recording would show the sensor's oscillation of a tenth as hot
    // and cold.
    static final double MIN_SPAN = 2;

    final double min;
    final double max;

    private ColorScale(double min, double max) {
        this.min = min;
        this.max = max;
    }

    // Scale from the lowest to the highest temperature of the readings, widened around the centre if too narrow.
    static ColorScale forReadings(List<Track.TrackPoint> readings) {
        return forReadings(readings, p -> p.tenths / 10.0);
    }

    // As above for other degrees derived from the readings, such as the feels-like temperature.
    static ColorScale forReadings(List<Track.TrackPoint> readings, ToDoubleFunction<Track.TrackPoint> degrees) {
        double low = Double.MAX_VALUE;
        double high = -Double.MAX_VALUE;
        for (Track.TrackPoint p : readings) {
            double g = degrees.applyAsDouble(p);
            low = Math.min(low, g);
            high = Math.max(high, g);
        }
        double centre = (low + high) / 2;
        double half = Math.max(high - low, MIN_SPAN) / 2;
        return new ColorScale(centre - half, centre + half);
    }

    // Temperature that the colour at position i corresponds to.
    double degrees(int i) {
        return min + (max - min) * STEPS[i];
    }
}
