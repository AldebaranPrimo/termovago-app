// The stretch of time a chart is showing at this moment, within that of the whole recording: two fingers narrow and widen it, one
// moves it. Until it is zoomed it shows everything and grows with the recording; after that it stays where it is even if more
// readings arrive.
// Pure Java, covered by TimeWindowTest.
package it.marcopreti.termovago;

final class TimeWindow {

    // Maximum zoom, and minimum duration shown when the recording has only just started.
    static final long MIN_DURATION_MS = 60_000;

    private static final long[] TIME_STEPS_S = {10, 15, 30, 60, 120, 300, 600, 900, 1800, 3600, 7200, 10800, 21600};
    private static final double[] DEGREE_STEPS = {0.5, 1, 2, 5, 10, 20};

    private long start;
    private long end;
    private double from;
    private double to;
    private boolean zoomed = false;

    double from() {
        return from;
    }

    double to() {
        return to;
    }

    double duration() {
        return to - from;
    }

    // Limits of what can be seen, in milliseconds. To be called again when the recording grows.
    void extend(long newStart, long newEnd) {
        start = newStart;
        end = Math.max(newEnd, newStart + MIN_DURATION_MS);
        if (!zoomed) {
            from = start;
            to = end;
        }
    }

    // Zooms in (factor above 1) or out, keeping the given instant still under the fingers.
    void zoom(double factor, double instant) {
        double total = end - start;
        double newDuration = Math.min(total, Math.max(MIN_DURATION_MS, duration() / factor));
        double fraction = (instant - from) / duration();
        from = instant - fraction * newDuration;
        to = from + newDuration;
        zoomed = newDuration < total;
        clamp();
    }

    // Moves the visible part, without leaving the recording.
    void move(double ms) {
        from += ms;
        to += ms;
        clamp();
    }

    private void clamp() {
        double overshoot = from < start ? start - from : to > end ? end - to : 0;
        from += overshoot;
        to += overshoot;
    }

    // "Round" step of the time ticks, in milliseconds: the densest that gives at most the number indicated.
    static long timeStep(double durationMs, int max) {
        for (long s : TIME_STEPS_S) {
            if (durationMs / (s * 1000) <= max) {
                return s * 1000;
            }
        }
        return TIME_STEPS_S[TIME_STEPS_S.length - 1] * 1000;
    }

    // The same for the degree ticks.
    static double degreeStep(double width, int max) {
        for (double g : DEGREE_STEPS) {
            if (width / g <= max) {
                return g;
            }
        }
        return DEGREE_STEPS[DEGREE_STEPS.length - 1];
    }
}
