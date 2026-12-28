// The readings of a recording, ready for the chart (all of them) and for the map (only those with a reliable position), and the
// moment from which the thermometer has settled to the outside air. The one in progress is filled in by the service while it
// records; finished ones are read back from their file. Pure Java, covered by TrackTest.
package it.marcopreti.termovago;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

final class Track {

    // A position older than this is not the one where the temperature was measured: it happens when GPS loses the signal or is
    // switched off by the battery saver, and the app keeps repeating the last known one.
    static final double MAX_AGE_S = 10;
    // Beyond this error the point would end up on another road.
    static final double MAX_ACCURACY_M = 50;
    // No line is drawn between two readings further apart in time than this: what happened in between is unknown.
    static final long MAX_PAUSE_MS = 60_000;

    // Settling: on leaving home the thermometer still shows the indoor temperature and takes some minutes to follow the air. It
    // has settled from the first instant at which, over the next 5 minutes, it changes by less than half a degree. The window must
    // be that long because the value sent by the thermometer moves in steps of about half a degree: when the fall slows down, more
    // than 2 minutes pass between one step and the next, and a shorter window takes a step for the end. On three real trips the
    // rule gives 3.6 minutes (from 14.5 to 8.0 °C, walking), 14.9 (from 17.6 to 13.4, walking) and 17.8 (from 23.5 to 6.2, standing
    // still at first: without moving air it takes much longer). It works going up as well as down. Beyond 30 minutes it is
    // not settling but a real change of the air (a long descent into the valley), and nothing is excluded.
    static final long SETTLING_WINDOW_MS = 5 * 60_000;
    static final int SETTLING_THRESHOLD_TENTHS = 5;
    static final long MAX_SETTLING_MS = 30 * 60_000;

    private static final int COLUMNS = Recording.HEADER.split(",").length;

    static final class TrackPoint {
        OffsetDateTime time;
        long ms;            // the same time in milliseconds, for the chart's calculations
        int tenths;
        int humidity;
        double lat;         // meaningless if the reading is not among the points
        double lon;
        boolean connected;   // true if on the map it is joined by a line to the previous point
    }

    final List<TrackPoint> readings = new ArrayList<>();
    final List<TrackPoint> points = new ArrayList<>();

    // Whether a position this many seconds old and accurate to this many metres really says where one is. accuracy may be null.
    static boolean reliable(double ageSeconds, Float accuracy) {
        return ageSeconds <= MAX_AGE_S && (accuracy == null || accuracy <= MAX_ACCURACY_M);
    }

    // Adds a reading; the position is null until GPS gets a fix.
    void append(OffsetDateTime time, int tenths, int humidity, Recording.Position where) {
        TrackPoint p = new TrackPoint();
        p.time = time;
        p.ms = time.toInstant().toEpochMilli();
        p.tenths = tenths;
        p.humidity = humidity;
        readings.add(p);
        if (where == null || !reliable(where.ageSeconds, where.accuracy)) {
            return;
        }
        p.lat = where.lat;
        p.lon = where.lon;
        p.connected = !points.isEmpty() && p.ms - points.get(points.size() - 1).ms <= MAX_PAUSE_MS;
        points.add(p);
    }

    // The reading nearest in time to the given instant, to know what the thermometer showed when a note was written; null if it
    // is more than a minute away, or if there are none.
    TrackPoint nearest(long ms) {
        TrackPoint best = null;
        for (TrackPoint p : readings) {
            if (Math.abs(p.ms - ms) <= MAX_PAUSE_MS
                    && (best == null || Math.abs(p.ms - ms) < Math.abs(best.ms - ms))) {
                best = p;
            }
        }
        return best;
    }

    // The instant from which the thermometer has settled (see SETTLING_WINDOW_MS): the earlier readings stay in the file and are
    // drawn in grey, but do not count for the colours or for the coldest and the warmest. It is the time of the first reading if
    // there is nothing to exclude, also when the recording is still too short to tell; Long.MIN_VALUE if it is empty.
    long settledMs() {
        if (readings.isEmpty()) {
            return Long.MIN_VALUE;
        }
        long start = readings.get(0).ms;
        int after = 0;
        for (TrackPoint p : readings) {
            if (p.ms - start > MAX_SETTLING_MS) {
                break;
            }
            while (after < readings.size() - 1 && readings.get(after).ms < p.ms + SETTLING_WINDOW_MS) {
                after++;
            }
            TrackPoint end = readings.get(after);
            if (end.ms < p.ms + SETTLING_WINDOW_MS) {
                break;   // a whole window of readings is not there yet
            }
            if (Math.abs(end.tenths - p.tenths) < SETTLING_THRESHOLD_TENTHS) {
                return p.ms;
            }
        }
        return start;
    }

    // The readings since the thermometer settled: the colours are computed on these.
    List<TrackPoint> settled() {
        long from = settledMs();
        int first = 0;
        while (first < readings.size() && readings.get(first).ms < from) {
            first++;
        }
        return readings.subList(first, readings.size());
    }

    // The coldest and the warmest point among those on the map with the thermometer settled, in this order: when temperatures are
    // equal, the first one reached, because the thermometer lags behind and the real place is, if anything, further back. None if
    // the two differ by less than the minimum span of the scale: that would be the sensor wavering, not a colder place.
    List<TrackPoint> extremes() {
        long from = settledMs();
        TrackPoint cold = null;
        TrackPoint warm = null;
        for (TrackPoint p : points) {
            if (p.ms < from) {
                continue;
            }
            if (cold == null || p.tenths < cold.tenths) {
                cold = p;
            }
            if (warm == null || p.tenths > warm.tenths) {
                warm = p;
            }
        }
        return cold == null || warm.tenths - cold.tenths < ColorScale.MIN_SPAN * 10
                ? List.of() : List.of(cold, warm);
    }

    // Incomplete or unreadable lines are skipped: the last one may be cut short, if the phone switched off while writing.
    static Track read(File file) throws IOException {
        Track t = new Track();
        for (String line : Files.readAllLines(file.toPath())) {
            if (!line.equals(Recording.HEADER)) {
                t.append(line.split(",", -1));
            }
        }
        return t;
    }

    private void append(String[] c) {
        if (c.length != COLUMNS) {
            return;
        }
        try {
            Recording.Position where = c[6].isEmpty() ? null : new Recording.Position(
                    Double.parseDouble(c[6]), Double.parseDouble(c[7]), null,
                    c[9].isEmpty() ? null : Float.valueOf(c[9]), null, Double.parseDouble(c[11]));
            append(OffsetDateTime.parse(c[0]), (int) Math.round(Double.parseDouble(c[2]) * 10),
                    Integer.parseInt(c[3]), where);
        } catch (RuntimeException e) {
            // Unreadable number or date: the line is skipped, like incomplete ones.
        }
    }
}
