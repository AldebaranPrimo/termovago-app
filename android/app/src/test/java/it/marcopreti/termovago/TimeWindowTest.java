// Tests of the visible part of the chart: zooming, moving, and what happens while the recording grows.
package it.marcopreti.termovago;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class TimeWindowTest {

    private static final long HOUR = 3_600_000;

    private static TimeWindow twoHours() {
        TimeWindow f = new TimeWindow();
        f.extend(0, 2 * HOUR);
        return f;
    }

    private static void check(TimeWindow f, double from, double to) {
        assertEquals(from, f.from(), 1);
        assertEquals(to, f.to(), 1);
    }

    @Test
    public void zoomsAroundTheFingers() {
        TimeWindow f = twoHours();
        f.zoom(2, 0.5 * HOUR);   // a quarter of the way across the screen: it must stay there
        check(f, 0.25 * HOUR, 1.25 * HOUR);
    }

    @Test
    public void neverLeavesTheRecording() {
        TimeWindow f = twoHours();
        f.zoom(4, HOUR);
        f.move(10 * HOUR);
        check(f, 1.5 * HOUR, 2 * HOUR);
        f.move(-10 * HOUR);
        check(f, 0, 0.5 * HOUR);
        f.zoom(0.01, 0);
        check(f, 0, 2 * HOUR);
    }

    @Test
    public void zoomedStaysPutWhileTheRecordingGrows() {
        TimeWindow f = twoHours();
        f.extend(0, 3 * HOUR);
        check(f, 0, 3 * HOUR);
        f.zoom(3, 0);
        f.extend(0, 4 * HOUR);
        check(f, 0, HOUR);
        f.zoom(0.01, 0);   // back to seeing everything, it starts following again
        f.extend(0, 5 * HOUR);
        check(f, 0, 5 * HOUR);
    }

    @Test
    public void justStartedShowsOneMinute() {
        TimeWindow f = new TimeWindow();
        f.extend(1000, 3000);
        check(f, 1000, 61_000);
        f.zoom(8, 2000);
        check(f, 1000, 61_000);
    }

    @Test
    public void ticks() {
        assertEquals(1800_000, TimeWindow.timeStep(2 * HOUR, 5));
        assertEquals(60_000, TimeWindow.timeStep(5 * 60_000, 5));
        assertEquals(0.5, TimeWindow.degreeStep(2, 4), 0);
        assertEquals(5, TimeWindow.degreeStep(18, 4), 0);
    }
}
