// A recording: a CSV file with one line per reading. It is both the archive and the raw data to export: no averages, and the
// readings without a position are there too, so what to show can be decided later. The title given by the user is in a text file
// next to it, with the same name: the CSV stays raw data, and when the folder is copied the title comes along. Format described
// in docs/data-format.md. Pure Java, covered by RecordingTest.
package it.marcopreti.termovago;

import java.io.Closeable;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class Recording implements Closeable {

    // Column names kept in Italian because they are already in saved and exported files.
    static final String HEADER = "ora,termometro,temperatura_c,umidita_pct,batteria_pct,segnale_dbm,"
            + "lat,lon,quota_m,precisione_m,velocita_ms,eta_posizione_s";

    static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.ROOT);
    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.ROOT);

    // Position paired with a reading. The values that GPS did not give are null and leave the column empty.
    static final class Position {
        final double lat;
        final double lon;
        final Double altitude;
        final Float accuracy;
        final Float speed;
        final double ageSeconds;   // how old the position was when the temperature arrived

        Position(double lat, double lon, Double altitude, Float accuracy, Float speed, double ageSeconds) {
            this.lat = lat;
            this.lon = lon;
            this.altitude = altitude;
            this.accuracy = accuracy;
            this.speed = speed;
            this.ageSeconds = ageSeconds;
        }
    }

    final File file;
    private final Writer output;

    // Creates the file "YYYY-MM-DD_hh-mm-ss.csv" in the given folder and writes the header.
    Recording(File folder, OffsetDateTime start) throws IOException {
        file = new File(folder, NAME.format(start) + ".csv");
        output = new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8);
        output.write(HEADER + "\n");
        output.flush();
    }

    // Adds a line and flushes it to the file at once: if the process dies, what has arrived remains. battery is null until the
    // thermometer has transmitted it; position is null until GPS gets a fix.
    void append(OffsetDateTime time, Reading reading, Integer battery, int signal, Position position)
            throws IOException {
        output.write(line(time, reading, battery, signal, position) + "\n");
        output.flush();
    }

    @Override
    public void close() throws IOException {
        output.close();
    }

    // Locale.ROOT everywhere: with the Italian one, decimals would have a comma, which here separates the columns.
    static String line(OffsetDateTime time, Reading l, Integer battery, int signal, Position p) {
        String start = String.format(Locale.ROOT, "%s,%s,%.1f,%d,%s,%d,",
                TIME.format(time), l.address, l.degrees(), l.humidity, battery == null ? "" : battery, signal);
        if (p == null) {
            return start + ",,,,,";
        }
        return start + String.format(Locale.ROOT, "%.7f,%.7f,%s,%s,%s,%.1f", p.lat, p.lon,
                decimal(p.altitude), decimal(p.accuracy), decimal(p.speed), p.ageSeconds);
    }

    // The title file of a recording; it may not exist.
    static File titleFile(File csv) {
        return new File(csv.getParentFile(), csv.getName().replace(".csv", ".txt"));
    }

    // The title of a recording, or null if it does not have one.
    static String title(File csv) {
        File f = titleFile(csv);
        if (!f.exists()) {
            return null;
        }
        try {
            String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim();
            return text.isEmpty() ? null : text;
        } catch (IOException e) {
            return null;   // without a title the date is shown: the recording is still usable
        }
    }

    // Sets the title; an empty one removes it.
    static void setTitle(File csv, String title) throws IOException {
        String clean = title.trim();
        if (clean.isEmpty()) {
            Files.deleteIfExists(titleFile(csv).toPath());
        } else {
            Files.write(titleFile(csv).toPath(), clean.getBytes(StandardCharsets.UTF_8));
        }
    }

    // The name under which the recording reaches whoever receives it: the file's name, followed by the title if there is one.
    // Without the characters that Windows does not accept in names.
    static String sharedName(File csv) {
        String title = title(csv);
        String clean = title == null ? "" : title.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").trim();
        return clean.isEmpty() ? csv.getName() : csv.getName().replace(".csv", " " + clean + ".csv");
    }

    // Deletes for good the recording, its title, its notes, its weather and its link. The readings first: if that fails,
    // everything stays as it was.
    static void delete(File csv) throws IOException {
        Files.delete(csv.toPath());
        Files.deleteIfExists(titleFile(csv).toPath());
        Files.deleteIfExists(Note.file(csv).toPath());
        Files.deleteIfExists(Weather.file(csv).toPath());
        Files.deleteIfExists(TripLink.file(csv).toPath());
    }

    private static String decimal(Number value) {
        return value == null ? "" : String.format(Locale.ROOT, "%.1f", value.doubleValue());
    }
}
