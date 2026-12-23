// What part of a recording ends up on the internet when a link is created: readings, title, notes and weather, without revealing
// where the person who made it lives. The files on the phone do not change.
//
// The first and last 200 metres (HIDDEN_M) are removed, measured in a straight line from the first and the last point: counting
// the metres travelled would leave anyone who wanders around near home exposed. If the route passes there again halfway, those
// readings stay in the chart but without a position. Also left out are unreliable positions, which could fall in the hidden area,
// the area of the weather, the altitude and the thermometer's Bluetooth address.
//
// The text is the JSON read by pagina/src/trip.js. Pure Java, covered by SharedTripTest.
package it.marcopreti.termovago;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class SharedTrip {

    static final double HIDDEN_M = 200;
    private static final double METRES_PER_DEGREE = 111_320;

    // The route never gets far enough from the starting or finishing point: once those metres are removed, nothing is left.
    static final class TooShort extends IOException {
        TooShort() {
            super("whole route within " + HIDDEN_M + " metres of the start or the finish");
        }
    }

    private final List<Track.TrackPoint> readings = new ArrayList<>();
    private final Track track;
    private Track.TrackPoint start;   // null if no reading has a position: there is nothing to hide
    private Track.TrackPoint end;

    private SharedTrip(Track track) throws TooShort {
        this.track = track;
        if (track.points.isEmpty()) {
            readings.addAll(track.readings);
            return;
        }
        start = track.points.get(0);
        end = track.points.get(track.points.size() - 1);
        Track.TrackPoint first = null;
        Track.TrackPoint last = null;
        for (Track.TrackPoint p : track.points) {
            if (!hidden(p.lat, p.lon)) {
                first = first == null ? p : first;
                last = p;
            }
        }
        if (first == null || first == last) {
            throw new TooShort();
        }
        for (Track.TrackPoint p : track.readings) {
            if (p.ms >= first.ms && p.ms <= last.ms) {
                readings.add(p);
            }
        }
    }

    // The text to publish. TooShort if the whole route is close to the start or the finish. The JSON keys are kept in Italian
    // because the page and the trips already published use them.
    static String text(File csv) throws IOException {
        SharedTrip u = new SharedTrip(Track.read(csv));
        String title = Recording.title(csv);
        return "{\"titolo\":" + json(title == null ? "" : title)
                + ",\"letture\":" + json(u.csv())
                + ",\"note\":" + json(u.notes(csv))
                + ",\"meteo\":" + json(weather(csv)) + "}";
    }

    // True if a place is too close to the start or the finish to be shown.
    private boolean hidden(double lat, double lon) {
        return metres(lat, lon, start.lat, start.lon) <= HIDDEN_M
                || metres(lat, lon, end.lat, end.lon) <= HIDDEN_M;
    }

    // Metres in a straight line between two nearby places, on a plane: at these distances the error is a matter of centimetres.
    static double metres(double lat, double lon, double lat2, double lon2) {
        double north = (lat - lat2) * METRES_PER_DEGREE;
        double east = (lon - lon2) * METRES_PER_DEGREE * Math.cos(Math.toRadians(lat));
        return Math.hypot(north, east);
    }

    // The readings in the CSV format, with only the columns the page draws.
    private String csv() {
        java.util.Set<Track.TrackPoint> withPlace = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        withPlace.addAll(track.points);
        StringBuilder text = new StringBuilder(Recording.HEADER).append('\n');
        for (Track.TrackPoint p : readings) {
            text.append(String.format(Locale.ROOT, "%s,,%.1f,%d,,,", Recording.TIME.format(p.time), p.tenths / 10.0, p.humidity));
            if (withPlace.contains(p) && !hidden(p.lat, p.lon)) {
                text.append(String.format(Locale.ROOT, "%.6f,%.6f,,,,0.0", p.lat, p.lon));
            } else {
                text.append(",,,,,");
            }
            text.append('\n');
        }
        return text.toString();
    }

    // The notes made in the published stretch; those near the start or the finish lose their position.
    private String notes(File csv) throws IOException {
        StringBuilder text = new StringBuilder();
        for (Note n : Note.read(csv)) {
            if (readings.isEmpty() || n.ms() < readings.get(0).ms || n.ms() > readings.get(readings.size() - 1).ms) {
                continue;
            }
            boolean visible = n.lat != null && start != null && !hidden(n.lat, n.lon);
            text.append(new Note(n.time, visible ? n.lat : null, visible ? n.lon : null, n.text).line());
        }
        return text.toString();
    }

    // The weather without the area and the altitude, which would tell more or less where the trip started.
    private static String weather(File csv) throws IOException {
        List<Weather> lines = Weather.read(csv);
        return lines.isEmpty() ? "" : Weather.text(lines, false);
    }

    // A JSON string. Written by hand because org.json exists only on Android, and here the tests run on the PC.
    static String json(String s) {
        StringBuilder j = new StringBuilder(s.length() + 16).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') {
                j.append('\\').append(c);
            } else if (c == '\n') {
                j.append("\\n");
            } else if (c < 0x20) {
                j.append(String.format(Locale.ROOT, "\\u%04x", (int) c));
            } else {
                j.append(c);
            }
        }
        return j.append('"').toString();
    }
}
