// The temperature for the watch face: one decimal with the watch's conventions, a dash when there is none. A recording not heard
// from for 3 minutes is stale.
package it.marcopreti.termovago.wear;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Locale;

public class PhoneStateTest {

    @Test
    public void shortTemperature() {
        assertEquals("3.7°", PhoneState.shortTemperature(3.7, Locale.UK));
        assertEquals("3,7°", PhoneState.shortTemperature(3.66, Locale.ITALY));
        assertEquals("-12.0°", PhoneState.shortTemperature(-12, Locale.UK));
        assertEquals("--", PhoneState.shortTemperature(Double.NaN, Locale.UK));
    }

    @Test
    public void staleAfterThreeMinutesOfSilence() {
        long sent = 1_000_000_000_000L;
        PhoneState phone = new PhoneState(true, "3.7 °C", "", 3.7, sent);
        assertTrue(phone.recording(sent));
        assertTrue(phone.recording(sent + 3 * 60_000 - 1));
        assertFalse(phone.recording(sent + 3 * 60_000));
        assertFalse(phone.recording(sent + 24 * 3_600_000L));
        assertFalse(new PhoneState(false, "", "", Double.NaN, sent).recording(sent));
    }
}
