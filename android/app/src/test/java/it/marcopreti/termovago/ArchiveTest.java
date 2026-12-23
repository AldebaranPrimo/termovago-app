// Tests of export and import: a round trip that is identical byte for byte, repetition without duplicates, recordings already
// present never touched, and a file that is truncated or has one byte changed rejected, or else read correctly if that byte does
// not matter.
package it.marcopreti.termovago;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ArchiveTest {

    private static final OffsetDateTime TIME = OffsetDateTime.parse("2026-12-15T13:05:09.250+01:00");
    private static final Map<String, String> SETTINGS = Map.of("indirizzo", "AA:BB:CC:DD:EE:FF", "modello", "Outdoor Meter");

    @Rule
    public final TemporaryFolder root = new TemporaryFolder();
    private File phone;
    private File newPhone;

    @Before
    public void prepare() throws Exception {
        phone = root.newFolder("telefono");
        newPhone = root.newFolder("nuovo");
        File complete = recording(phone, "2026-12-15_13-05-09.csv", "prima\r\nsenza a capo finale");
        Recording.setTitle(complete, "Così freddo, perché?");
        new Note(TIME, 46.6, 12.35, "Più freddo").save(complete);
        Weather.append(complete, new Weather(Weather.START, TIME, 46.6, 12.35));
        recording(phone, "2026-12-16_09-07-53.csv", "seconda\n");
    }

    @Test
    public void roundTripIsIdentical() throws Exception {
        File zip = export();
        File staging = root.newFolder();
        assertEquals(SETTINGS, Archive.extract(zip, staging));
        assertTrue(Archive.sameRecordings(phone, staging));
        Archive.Result e = Archive.import_all(staging, newPhone);
        assertEquals(2, e.imported);
        assertEquals(0, e.identical + e.different);
        assertSameFiles(phone, newPhone);
    }

    @Test
    public void repeatingCreatesNoDuplicates() throws Exception {
        File zip = export();
        import_all(zip, newPhone);
        Archive.Result e = import_all(zip, newPhone);
        assertEquals(0, e.imported);
        assertEquals(2, e.identical);
        assertSameFiles(phone, newPhone);
    }

    @Test
    public void thoseAlreadyPresentAreNotTouched() throws Exception {
        File zip = export();
        File different = recording(newPhone, "2026-12-15_13-05-09.csv", "un'altra cosa");
        File itsOwn = recording(newPhone, "2026-12-17_08-00-00.csv", "solo qui");
        Archive.Result e = import_all(zip, newPhone);
        assertEquals(1, e.imported);
        assertEquals(1, e.different);
        assertEquals("un'altra cosa", Files.readString(different.toPath()));
        assertNull("the title in the file does not attach itself to the recording on the phone", Recording.title(different));
        assertEquals("solo qui", Files.readString(itsOwn.toPath()));
    }

    // Only the title changed after the export: the phone's one stays, and the user is told.
    @Test
    public void titleChangedLater() throws Exception {
        File zip = export();
        File csv = new File(phone, "2026-12-15_13-05-09.csv");
        Recording.setTitle(csv, "Nuovo titolo");
        Archive.Result e = import_all(zip, phone);
        assertEquals(1, e.identical);
        assertEquals(1, e.different);
        assertEquals("Nuovo titolo", Recording.title(csv));
    }

    // An interrupted import may have brought the title and not yet the readings: repeating it completes it.
    @Test
    public void completesAfterAnInterruption() throws Exception {
        File zip = export();
        Files.writeString(new File(newPhone, "2026-12-15_13-05-09.txt").toPath(), "avanzo");
        Files.writeString(new File(newPhone, "2026-12-16_09-07-53.txt").toPath(), "avanzo");
        assertEquals(2, import_all(zip, newPhone).imported);
        assertSameFiles(phone, newPhone);
    }

    @Test
    public void truncatedFileRejectedAtEveryPoint() throws Exception {
        byte[] whole = Files.readAllBytes(export().toPath());
        for (int length = 0; length < whole.length; length++) {
            File zip = write(Arrays.copyOf(whole, length));
            File staging = emptyFolder();
            int l = length;
            assertThrows("truncated at " + l, Archive.InvalidArchive.class, () -> Archive.extract(zip, staging));
        }
    }

    // Some bytes of a zip do not matter, for example the date: the file may pass, but then the content is the right one.
    @Test
    public void aChangedByteNeverGoesUnnoticed() throws Exception {
        byte[] whole = Files.readAllBytes(export().toPath());
        int refused = 0;
        for (int i = 0; i < whole.length; i++) {
            byte[] corrupt = whole.clone();
            corrupt[i] ^= 0x15;
            File staging = emptyFolder();
            try {
                assertEquals("byte " + i, SETTINGS, Archive.extract(write(corrupt), staging));
                assertTrue("byte " + i, Archive.sameRecordings(phone, staging));
            } catch (Archive.InvalidArchive e) {
                refused++;
            } catch (IOException | RuntimeException e) {
                fail("byte " + i + ": " + e);
            }
        }
        assertTrue("only " + refused + " rejected out of " + whole.length, refused > whole.length / 2);
    }

    @Test
    public void otherFilesRejected() throws Exception {
        File staging = root.newFolder();
        assertThrows(Archive.InvalidArchive.class,
                () -> Archive.extract(write("una foto qualsiasi".getBytes()), staging));
        File otherZip = root.newFile();
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(otherZip))) {
            zip.putNextEntry(new ZipEntry("registrazioni/2026-12-15_13-05-09.csv"));
            zip.write(1);
        }
        assertThrows(Archive.InvalidArchive.class, () -> Archive.extract(otherZip, staging));
        assertEquals(0, staging.list().length);
    }

    // The real recordings copied from the phone, if they are on the PC: the folder is given with the TERMOVAGO_REGISTRAZIONI
    // variable. They are not in the repository because they show where the owner has been.
    @Test
    public void realRecordings() throws Exception {
        String realOnes = System.getenv("TERMOVAGO_REGISTRAZIONI");
        Assume.assumeTrue(realOnes != null);
        phone = new File(realOnes);
        int howMany = Archive.recordings(phone).size();
        assertTrue(howMany > 0);
        assertEquals(howMany, import_all(export(), newPhone).imported);
        assertSameFiles(phone, newPhone);
    }

    private static File recording(File folder, String name, String text) throws IOException {
        return Files.writeString(new File(folder, name).toPath(), text).toFile();
    }

    private File export() throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertEquals(Archive.recordings(phone).size(), Archive.export(phone, SETTINGS, output));
        return Files.write(root.newFile().toPath(), output.toByteArray()).toFile();
    }

    private Archive.Result import_all(File zip, File where) throws IOException {
        File staging = root.newFolder();
        Archive.extract(zip, staging);
        return Archive.import_all(staging, where);
    }

    private File write(byte[] data) throws IOException {
        return Files.write(new File(root.getRoot(), "prova.zip").toPath(), data).toFile();
    }

    private File emptyFolder() {
        File c = new File(root.getRoot(), "appoggio");
        if (c.exists()) {
            for (File f : c.listFiles()) {
                assertTrue(f.delete());
            }
        } else {
            assertTrue(c.mkdir());
        }
        return c;
    }

    private static void assertSameFiles(File expected, File found) throws IOException {
        String[] names = expected.list((d, n) -> n.endsWith(".csv") || n.endsWith(".txt"));
        Arrays.sort(names);
        String[] others = found.list();
        Arrays.sort(others);
        assertArrayEquals(names, others);
        assertFalse(names.length == 0);
        for (String name : names) {
            assertArrayEquals(name, Files.readAllBytes(new File(expected, name).toPath()),
                    Files.readAllBytes(new File(found, name).toPath()));
        }
    }
}
