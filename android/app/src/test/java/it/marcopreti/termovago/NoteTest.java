// Tests of the notes: they are saved one after the other, they read back the same even on an Italian phone, and a corrupt line
// does not lose the others.
package it.marcopreti.termovago;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;

public class NoteTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private static final OffsetDateTime TIME = OffsetDateTime.parse("2026-12-15T18:40:09.250+01:00");

    @Test
    public void isSavedAndReadBack() throws Exception {
        Locale before = Locale.getDefault();
        Locale.setDefault(Locale.ITALY);
        try {
            File csv = folder.newFile("2026-12-15_17-56-19.csv");
            assertTrue(Note.read(csv).isEmpty());
            new Note(TIME, 46.6, 12.35, "Più freddo").save(csv);
            new Note(TIME.plusMinutes(1), null, null, "  mani\tgelate,\nqui  ").save(csv);
            assertTrue(new File(folder.getRoot(), "2026-12-15_17-56-19_note.txt").exists());
            List<Note> notes = Note.read(csv);
            assertEquals(2, notes.size());
            assertEquals(TIME, notes.get(0).time);
            assertEquals(46.6, notes.get(0).lat, 0);
            assertEquals(12.35, notes.get(0).lon, 0);
            assertEquals("Più freddo", notes.get(0).text);
            assertNull(notes.get(1).lat);
            assertEquals("mani gelate, qui", notes.get(1).text);
        } finally {
            Locale.setDefault(before);
        }
    }

    @Test
    public void aCorruptLineIsSkipped() throws Exception {
        File csv = folder.newFile("2026-12-15_17-56-19.csv");
        new Note(TIME, 46.6, 12.35, "Prima").save(csv);
        Files.writeString(Note.file(csv).toPath(), "a metà\nieri\t1\t2\tdata illeggibile\n", StandardOpenOption.APPEND);
        new Note(TIME, 46.6, 12.35, "Ultima").save(csv);
        List<Note> notes = Note.read(csv);
        assertEquals(2, notes.size());
        assertEquals("Ultima", notes.get(1).text);
    }

    @Test
    public void theNearestReading() {
        Track t = new Track();
        t.append(TIME, 63, 86, null);
        t.append(TIME.plusSeconds(10), 60, 86, null);
        long ms = TIME.toInstant().toEpochMilli();
        assertEquals(63, t.nearest(ms + 4_000).tenths);
        assertEquals(60, t.nearest(ms + 6_000).tenths);
        assertEquals(60, t.nearest(ms + 60_000).tenths);
        assertNull(t.nearest(ms + 80_000));
        assertNull(new Track().nearest(ms));
    }
}
