// Tests of the feels-like temperature: values worked out by hand from the formula, and the direction in which humidity weighs.
package it.marcopreti.termovago;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FeelsLikeTest {

    @Test
    public void valuesFromTheFormula() {
        // At zero degrees the exponential is 1: the vapour is 6.105 hPa at 100%, and half that at 50%.
        assertEquals(0.33 * 6.105 - 4, FeelsLike.degrees(0, 100), 0.0001);
        assertEquals(0.33 * 6.105 / 2 - 4, FeelsLike.degrees(0, 50), 0.0001);
        // At 30 degrees the saturation pressure is about 42.4 hPa.
        assertEquals(30 + 0.33 * 42.4 * 0.7 - 4, FeelsLike.degrees(30, 70), 0.1);
    }

    @Test
    public void humidityWeighsMoreInTheHeat() {
        double cold = FeelsLike.degrees(3, 90) - FeelsLike.degrees(3, 50);
        double warm = FeelsLike.degrees(30, 90) - FeelsLike.degrees(30, 50);
        assertTrue(cold > 0 && cold < 1.1);
        assertTrue(warm > 5);
    }
}
