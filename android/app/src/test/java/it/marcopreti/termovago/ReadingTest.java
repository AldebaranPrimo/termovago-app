// Tests of the decoding: the example in the official SwitchBot document, zero and degrees below zero, corrupt data.
package it.marcopreti.termovago;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class ReadingTest {

    // Manufacturer data with an example address; the three bytes that matter are tenths, degrees and humidity.
    private static byte[] data(int tenths, int degrees, int humidity) {
        return new byte[] {(byte) 0xAA, (byte) 0xBB, (byte) 0xCC, (byte) 0xDD, (byte) 0xEE, (byte) 0xFF, 0x36, 0x03,
                (byte) tenths, (byte) degrees, (byte) humidity, 0x00};
    }

    @Test
    public void exampleFromTheOfficialDocument() {
        // "…360302963700": 0x02 tenths, 0x96 = above zero and 22 degrees, 0x37 = 55%.
        Reading l = Reading.fromManufacturer(data(0x02, 0x96, 0x37));
        assertEquals(222, l.tenths);
        assertEquals(22.2, l.degrees(), 0.0001);
        assertEquals(55, l.humidity);
        assertEquals("AA:BB:CC:DD:EE:FF", l.address);
    }

    @Test
    public void belowZero() {
        assertEquals(-35, Reading.fromManufacturer(data(0x05, 0x03, 0x50)).tenths);
        assertEquals(-5, Reading.fromManufacturer(data(0x05, 0x00, 0x50)).tenths);
    }

    @Test
    public void alarmAndFahrenheitBitsIgnored() {
        // The high bits of the tenths are alarms, that of the humidity only says that the display shows Fahrenheit.
        Reading l = Reading.fromManufacturer(data(0xF2, 0x96, 0xB7));
        assertEquals(222, l.tenths);
        assertEquals(55, l.humidity);
    }

    @Test
    public void corruptDataDiscarded() {
        assertNull(Reading.fromManufacturer(null));
        assertNull(Reading.fromManufacturer(new byte[10]));
        assertNull(Reading.fromManufacturer(data(0x0C, 0x96, 0x37)));
        assertNull(Reading.fromManufacturer(data(0x02, 0x96, 0x7F)));
    }

    @Test
    public void modelAndBattery() {
        byte[] outdoor = {0x77, 0x00, 0x64};
        assertEquals("Outdoor Meter", Reading.model(outdoor));
        assertEquals(100, Reading.battery(outdoor));
        assertNull("a SwitchBot plug is not a thermometer", Reading.model(new byte[] {'g', 0, 0}));
        assertNull(Reading.model(null));
    }

    @Test
    public void addressForwardAndBack() {
        assertArrayEquals(new byte[] {(byte) 0xAA, (byte) 0xBB, (byte) 0xCC, (byte) 0xDD, (byte) 0xEE, (byte) 0xFF},
                Reading.addressBytes("AA:BB:CC:DD:EE:FF"));
    }
}
