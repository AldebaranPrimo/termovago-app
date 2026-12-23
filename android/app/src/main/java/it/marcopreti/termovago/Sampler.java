// Decides which signals from the thermometer become a row: one every 2 seconds, plus one at every change of temperature or
// humidity. It is needed because at every change the thermometer repeats the same value about ten times a second. The interval
// does not depend on speed: the sensor measures every 4 seconds, so denser rows would only repeat the same temperature.
// Pure Java, covered by SamplerTest.
package it.marcopreti.termovago;

final class Sampler {

    // Signals arrive every 2 seconds, give or take a few hundredths: with exactly 2000 every other one would be lost.
    private static final long STEP_MS = 1800;

    private Reading last;
    private long when;

    // True if the reading is to be written; in that case it is remembered as the last one written.
    boolean shouldWrite(long nowMs, Reading reading) {
        if (last != null && nowMs - when < STEP_MS
                && reading.tenths == last.tenths && reading.humidity == last.humidity) {
            return false;
        }
        last = reading;
        when = nowMs;
        return true;
    }
}
