// How many metres of ground the small map shows, depending on the speed measured by GPS: 150 on foot, 250 by bicycle, 500 by car
// (values chosen by trying them). It widens quickly and narrows slowly: otherwise, by car, the map would change
// scale at every traffic light.
// Pure Java, covered by MapWidthTest.
package it.marcopreti.termovago;

final class MapWidth {

    static final int WALKING = 150;
    static final int CYCLING = 250;
    static final int DRIVING = 500;

    // Speeds, in metres per second, above which one is no longer on foot (8 km/h) or on a bicycle (35 km/h).
    private static final double WALKING_LIMIT = 8 / 3.6;
    private static final double CYCLING_LIMIT = 35 / 3.6;

    // How long the speed must stay different before the scale changes.
    private static final long TO_WIDEN_MS = 5_000;
    private static final long TO_NARROW_MS = 60_000;

    private int metres = WALKING;
    private int candidate = WALKING;
    private long candidateSince;

    int metres() {
        return metres;
    }

    // To be called at every GPS position that also carries the speed.
    void update(long nowMs, double speed) {
        int suitable = speed > CYCLING_LIMIT ? DRIVING : speed > WALKING_LIMIT ? CYCLING : WALKING;
        if (suitable == metres) {
            candidate = metres;
            return;
        }
        if (candidate == metres || (candidate > metres) != (suitable > metres)) {
            candidateSince = nowMs;   // starts now to go faster, or slower, than the current scale
        }
        candidate = suitable;
        if (nowMs - candidateSince >= (suitable > metres ? TO_WIDEN_MS : TO_NARROW_MS)) {
            metres = suitable;
        }
    }
}
