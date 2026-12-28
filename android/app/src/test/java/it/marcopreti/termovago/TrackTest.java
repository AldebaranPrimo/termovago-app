// Tests of reading a recording back: which readings go on the map, where the line breaks, corrupt lines.
package it.marcopreti.termovago;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

public class TrackTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    // Line with the time "13:mm:ss", the temperature and the position columns already joined.
    private static String line(String minutesSeconds, String degrees, String position) {
        return "2026-12-15T13:" + minutesSeconds + ".000+01:00,AA:BB:CC:DD:EE:FF," + degrees + ",42,100,-50," + position;
    }

    private Track read(String... lines) throws Exception {
        List<String> all = new ArrayList<>(List.of(lines));
        all.add(0, Recording.HEADER);
        File file = folder.newFile();
        Files.write(file.toPath(), all);
        return Track.read(file);
    }

    @Test
    public void onlyReliablePositionsGoOnTheMap() throws Exception {
        Track t = read(
                line("00:00", "18.9", ",,,,,"),                          // GPS without a fix yet
                line("00:02", "19.0", "46.6,12.3,30.0,80.0,0.0,0.5"),    // accuracy of 80 metres
                line("00:04", "19.1", "46.6,12.3,30.0,6.0,0.0,0.5"),     // good
                line("00:06", "-1.5", "46.6,12.3,30.0,6.0,0.0,25.0"));   // position 25 seconds old
        assertEquals("the chart uses them all", 4, t.readings.size());
        assertEquals(-15, t.readings.get(3).tenths);
        assertEquals(1, t.points.size());
        assertEquals(191, t.points.get(0).tenths);
        assertEquals(46.6, t.points.get(0).lat, 0);
        assertEquals(12.3, t.points.get(0).lon, 0);
    }

    @Test
    public void theLineBreaksAfterAPause() throws Exception {
        String good = "46.6,12.3,30.0,6.0,0.0,0.5";
        Track t = read(line("00:00", "18.9", good), line("00:02", "18.9", good), line("05:00", "18.9", good));
        assertFalse(t.points.get(0).connected);
        assertTrue(t.points.get(1).connected);
        assertFalse(t.points.get(2).connected);
    }

    @Test
    public void extremesOnlyAmongPointsOnTheMapAndTheFirstOnATie() throws Exception {
        String good = "46.6,12.3,30.0,6.0,0.0,0.5";
        Track t = read(line("00:00", "-9.0", ",,,,,"), line("00:02", "7.0", good), line("00:04", "3.6", good),
                line("00:06", "3.6", good), line("00:08", "8.1", good), line("00:10", "8.1", good));
        assertEquals(List.of(t.points.get(1), t.points.get(3)), t.extremes());
    }

    @Test
    public void noExtremesIfTheTemperatureBarelyChanges() throws Exception {
        String good = "46.6,12.3,30.0,6.0,0.0,0.5";
        assertTrue(read().extremes().isEmpty());
        assertTrue(read(line("00:00", "18.0", good), line("00:02", "19.9", good)).extremes().isEmpty());
        assertEquals(2, read(line("00:00", "18.0", good), line("00:02", "20.0", good)).extremes().size());
    }

    // One reading every 20 seconds for "minutes" minutes, starting at "from" degrees: every 20 seconds the temperature changes by
    // "step", until it reaches "to" and stays there.
    private Track trip(int minutes, double from, double to, double step) throws Exception {
        String good = "46.6,12.3,30.0,6.0,0.0,0.5";
        List<String> lines = new ArrayList<>();
        double g = from;
        for (int s = 0; s < minutes * 60; s += 20) {
            lines.add(line(String.format(java.util.Locale.ROOT, "%02d:%02d", s / 60, s % 60),
                    String.format(java.util.Locale.ROOT, "%.1f", g), good));
            g = step < 0 ? Math.max(to, g + step) : Math.min(to, g + step);
        }
        return read(lines.toArray(new String[0]));
    }

    private static double minutes(Track t) {
        return (t.settledMs() - t.readings.get(0).ms) / 60_000.0;
    }

    @Test
    public void excludesSettlingWhenLeavingHome() throws Exception {
        // From 14.5 to 7.6 degrees in 4 minutes, then steady: like the trip of 15 December 2026.
        Track t = trip(15, 14.5, 7.6, -0.6);
        assertEquals("at 7.9 degrees, when over the next 5 minutes it only drops to 7.6", 220 / 60.0, minutes(t), 0.001);
        assertTrue(t.settled().stream().allMatch(p -> p.tenths <= 80));
        assertEquals("the warmest is not the front door", List.of(), t.extremes());
    }

    @Test
    public void alsoWhenItIsWarmerOutside() throws Exception {
        // Home with the air conditioning at 25 degrees, 33 outside.
        assertTrue(minutes(trip(15, 25, 33, 0.6)) > 2);
    }

    @Test
    public void aSmallDifferenceExcludesNothing() throws Exception {
        assertEquals(0, minutes(trip(15, 20, 19.6, -0.2)), 0);
        assertEquals(0, minutes(trip(15, 18, 18, 0)), 0);
    }

    @Test
    public void excludesNothingIfTheRecordingIsShort() throws Exception {
        Track t = trip(2, 14.5, 7.6, -0.6);
        assertEquals(0, minutes(t), 0);
        assertEquals(t.readings.size(), t.settled().size());
        assertEquals(Long.MIN_VALUE, read().settledMs());
    }

    @Test
    public void aDropLongerThanHalfAnHourIsNotSettling() throws Exception {
        // A real descent into the valley: half a degree every 20 seconds for 33 minutes, then steady for ten.
        assertEquals(0, minutes(trip(43, 20, -29.5, -0.5)), 0);
    }

    @Test
    public void aStepOfTheThermometerIsNotTheEnd() throws Exception {
        // The thermometer moves in steps: half a degree every 4 minutes, as in the first minutes of the trip of 22 December 2026.
        List<String> lines = new ArrayList<>();
        for (int s = 0; s < 30 * 60; s += 20) {
            double degrees = Math.max(13.5, 15.5 - 0.5 * (s / 240));
            lines.add(line(String.format(java.util.Locale.ROOT, "%02d:%02d", s / 60, s % 60),
                    String.format(java.util.Locale.ROOT, "%.1f", degrees), ",,,,,"));
        }
        assertEquals("only when it stops at 13.5", 16, minutes(read(lines.toArray(new String[0]))), 0.001);
    }

    @Test
    public void corruptLinesSkipped() throws Exception {
        Track t = read(line("00:00", "18.9", ",,,,,"), "2026-12-15T13:00:02.000+01:00,AA:BB", line("00:04", "x", ",,,,,"));
        assertEquals(1, t.readings.size());
    }

    @Test
    public void readsBackWhatRecordingWrites() throws Exception {
        OffsetDateTime time = OffsetDateTime.parse("2026-12-15T13:05:09.250+01:00");
        Reading l = Reading.fromManufacturer(new byte[] {1, 2, 3, 4, 5, 6, 0, 0, 5, 3, 80, 0});
        Recording r = new Recording(folder.getRoot(), time);
        r.append(time, l, null, -60, new Recording.Position(46.1234567, 12.3, null, null, null, 0.4));
        r.close();
        Track.TrackPoint p = Track.read(r.file).points.get(0);
        assertEquals(-35, p.tenths);
        assertEquals(80, p.humidity);
        assertEquals(46.1234567, p.lat, 0);
        assertEquals(time, p.time);
        assertEquals(time.toInstant().toEpochMilli(), p.ms);
    }
}
