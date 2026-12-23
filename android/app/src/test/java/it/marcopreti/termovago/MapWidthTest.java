// Tests of the width of the small map: it follows the means of transport, ignores jumps and traffic lights.
package it.marcopreti.termovago;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class MapWidthTest {

    private final MapWidth a = new MapWidth();
    private long now = 0;

    // One position per second at the same speed, for the given seconds.
    private int after(int seconds, double kmh) {
        for (int i = 0; i < seconds; i++) {
            now += 1000;
            a.update(now, kmh / 3.6);
        }
        return a.metres();
    }

    @Test
    public void aWidthForEachWayOfTravelling() {
        assertEquals(150, after(30, 4));
        assertEquals(250, after(30, 18));
        assertEquals(500, after(30, 70));
    }

    @Test
    public void aGpsJumpDoesNotCount() {
        after(30, 4);
        assertEquals(150, after(2, 40));
        assertEquals(150, after(30, 4));
        assertEquals("jumps do not add up", 150, after(4, 40));
    }

    @Test
    public void doesNotNarrowAtTrafficLights() {
        after(30, 50);
        assertEquals(500, after(45, 0));
        assertEquals(500, after(10, 50));
        assertEquals(500, after(45, 0));
        assertEquals("once the car is parked", 150, after(30, 0));
    }

    @Test
    public void speedingUpGoesStraightToDriving() {
        after(3, 20);
        assertEquals(500, after(10, 60));
    }
}
