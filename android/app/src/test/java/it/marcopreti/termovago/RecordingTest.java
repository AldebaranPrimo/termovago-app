// Tests of the CSV file: columns, decimals with a point even on an Italian phone, empty columns without GPS; title and deletion.
package it.marcopreti.termovago;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.file.Files;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;

public class RecordingTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private static final OffsetDateTime TIME = OffsetDateTime.parse("2026-12-15T13:05:09.250+01:00");
    private static final Reading READING = Reading.fromManufacturer(new byte[] {(byte) 0xAA, (byte) 0xBB, (byte) 0xCC, (byte) 0xDD, (byte) 0xEE,
            (byte) 0xFF, 0x36, 0x03, 0x02, (byte) 0x96, 0x37, 0x00});

    @Test
    public void fileWithAndWithoutPosition() throws Exception {
        Locale before = Locale.getDefault();
        Locale.setDefault(Locale.ITALY);
        try (Recording r = new Recording(folder.getRoot(), TIME)) {
            r.append(TIME, READING, null, -61, null);
            r.append(TIME, READING, 100, -61,
                    new Recording.Position(46.6, 12.35, 32.04, 3.5f, null, 0.4));
            assertEquals("2026-12-15_13-05-09.csv", r.file.getName());
            List<String> lines = Files.readAllLines(r.file.toPath());
            assertEquals(Recording.HEADER, lines.get(0));
            assertEquals("2026-12-15T13:05:09.250+01:00,AA:BB:CC:DD:EE:FF,22.2,55,,-61,,,,,,", lines.get(1));
            assertEquals("2026-12-15T13:05:09.250+01:00,AA:BB:CC:DD:EE:FF,22.2,55,100,-61,"
                    + "46.6000000,12.3500000,32.0,3.5,,0.4", lines.get(2));
            int columns = Recording.HEADER.split(",", -1).length;
            for (String line : lines) {
                assertEquals(columns, line.split(",", -1).length);
            }
        } finally {
            Locale.setDefault(before);
        }
    }

    @Test
    public void titleIsSetChangedAndRemoved() throws Exception {
        File csv = folder.newFile("2026-12-15_13-05-09.csv");
        assertNull(Recording.title(csv));
        Recording.setTitle(csv, "  Giro dei colli, così freddo  ");
        assertEquals("Giro dei colli, così freddo", Recording.title(csv));
        Recording.setTitle(csv, "Altro");
        assertEquals("Altro", Recording.title(csv));
        Recording.setTitle(csv, " ");
        assertNull(Recording.title(csv));
        assertEquals(1, folder.getRoot().list().length);
    }

    @Test
    public void deletesOnlyItsOwnRecording() throws Exception {
        File csv = folder.newFile("2026-12-15_13-05-09.csv");
        File other = folder.newFile("2026-12-15_14-00-00.csv");
        Recording.setTitle(csv, "Prova");
        Recording.setTitle(other, "Da tenere");
        new Note(TIME, null, null, "Più freddo").save(csv);
        Recording.delete(csv);
        assertEquals(2, folder.getRoot().list().length);
        assertEquals("Da tenere", Recording.title(other));
    }

    @Test
    public void nameOfASharedRecording() throws Exception {
        File csv = folder.newFile("2026-12-15_13-05-09.csv");
        assertEquals("2026-12-15_13-05-09.csv", Recording.sharedName(csv));
        Recording.setTitle(csv, "Colli: andata/ritorno?");
        assertEquals("2026-12-15_13-05-09 Colli  andata ritorno.csv", Recording.sharedName(csv));
        Recording.setTitle(csv, "???");
        assertEquals("2026-12-15_13-05-09.csv", Recording.sharedName(csv));
    }
}
