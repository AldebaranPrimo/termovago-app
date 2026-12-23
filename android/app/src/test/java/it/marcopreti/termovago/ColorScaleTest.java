// Tests of the colour scale: it follows the recording, but does not get narrower than two degrees.
package it.marcopreti.termovago;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class ColorScaleTest {

    private static List<Track.TrackPoint> points(int... tenths) {
        List<Track.TrackPoint> result = new ArrayList<>();
        for (int d : tenths) {
            Track.TrackPoint p = new Track.TrackPoint();
            p.tenths = d;
            result.add(p);
        }
        return result;
    }

    @Test
    public void followsMinimumAndMaximum() {
        ColorScale s = ColorScale.forReadings(points(120, -30, 50));
        assertEquals(-3.0, s.degrees(0), 0.0001);
        assertEquals(12.0, s.degrees(ColorScale.COLORS.length - 1), 0.0001);
    }

    @Test
    public void steadyTemperatureInTheMiddleOfTwoDegrees() {
        ColorScale s = ColorScale.forReadings(points(189, 189));
        assertEquals(17.9, s.min, 0.0001);
        assertEquals(19.9, s.max, 0.0001);
    }
}
