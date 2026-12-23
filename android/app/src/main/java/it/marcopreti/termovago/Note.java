// A note made during the recording about how it feels, for example "Colder": when, where and what. It is used to compare, back
// home, what was felt with what the thermometer measured. The notes of a recording are in a text file next to the CSV, which
// stays raw data; the format is in docs/data-format.md. Pure Java, covered by NoteTest.
package it.marcopreti.termovago;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class Note {

    final OffsetDateTime time;
    final Double lat;       // null if the position was not reliable at that moment: the note is there, but not on the map
    final Double lon;
    final String text;

    Note(OffsetDateTime time, Double lat, Double lon, String text) {
        this.time = time;
        this.lat = lat;
        this.lon = lon;
        this.text = text;
    }

    long ms() {
        return time.toInstant().toEpochMilli();
    }

    // The notes file of a recording; it may not exist. The suffix is kept in Italian because it is already in saved files.
    static File file(File csv) {
        return new File(csv.getParentFile(), csv.getName().replace(".csv", "_note.txt"));
    }

    // The note as it is written in the file, line break included.
    String line() {
        String where = lat == null ? "\t" : String.format(Locale.ROOT, "%.7f\t%.7f", lat, lon);
        // Tabs and line breaks separate columns and lines: in the text they become spaces.
        return Recording.TIME.format(time) + "\t" + where + "\t" + text.replaceAll("\\s+", " ").trim() + "\n";
    }

    // Appends the note to the end of the file, creating it if it is the first one.
    void save(File csv) throws IOException {
        Files.write(file(csv).toPath(), line().getBytes(StandardCharsets.UTF_8),
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    // The notes of a recording, in time order; none if the file does not exist. Unreadable lines are skipped.
    static List<Note> read(File csv) throws IOException {
        List<Note> notes = new ArrayList<>();
        File f = file(csv);
        if (!f.exists()) {
            return notes;
        }
        for (String line : Files.readAllLines(f.toPath())) {
            String[] c = line.split("\t", 4);
            if (c.length < 4) {
                continue;
            }
            try {
                boolean withPlace = !c[1].isEmpty();
                notes.add(new Note(OffsetDateTime.parse(c[0]), withPlace ? Double.valueOf(c[1]) : null,
                        withPlace ? Double.valueOf(c[2]) : null, c[3]));
            } catch (RuntimeException e) {
                // Unreadable number or date: the line is skipped, as in the readings.
            }
        }
        return notes;
    }
}
