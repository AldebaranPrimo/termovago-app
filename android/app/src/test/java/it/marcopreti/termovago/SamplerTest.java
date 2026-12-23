// Tests of the choice of the lines to write, with the timings seen on the real thermometer.
package it.marcopreti.termovago;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SamplerTest {

    private static Reading reading(int decimal, int humidity) {
        return Reading.fromManufacturer(new byte[] {1, 2, 3, 4, 5, 6, 0, 0, (byte) decimal, (byte) 0x92, (byte) humidity, 0});
    }

    @Test
    public void regularSignalsAllWritten() {
        Sampler c = new Sampler();
        long[] times = {0, 2004, 4018, 6007, 7996};   // real deviations around the 2 seconds
        for (long t : times) {
            assertTrue(c.shouldWrite(t, reading(9, 42)));
        }
    }

    @Test
    public void burstsOnlyWriteTheFirstLine() {
        Sampler c = new Sampler();
        assertTrue(c.shouldWrite(0, reading(9, 42)));
        assertTrue("temperature changed", c.shouldWrite(500, reading(8, 42)));
        assertFalse(c.shouldWrite(600, reading(8, 42)));
        assertFalse(c.shouldWrite(1500, reading(8, 42)));
        assertTrue("humidity changed", c.shouldWrite(1600, reading(8, 43)));
        assertFalse("the 2 seconds start again from every line", c.shouldWrite(3000, reading(8, 43)));
        assertTrue(c.shouldWrite(3600, reading(8, 43)));
    }
}
