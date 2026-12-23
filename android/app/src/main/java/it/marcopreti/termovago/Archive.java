// All the recordings in a single zip file, and back: this way they are not lost when the app has to be uninstalled or the phone
// is changed. It contains the same files the app keeps on the phone, without conversions, and an index with the checksum of each
// one: on import everything is checked before touching the recordings already present, so a file that is damaged or cut short
// leaves nothing behind. Format in docs/data-format.md. Pure Java, covered by ArchiveTest; the Android side is in Transfer.
package it.marcopreti.termovago;

import java.io.BufferedOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

final class Archive {

    // Names inside the zip, kept in Italian because they are already in exported files.
    static final String INDEX = "indice.properties";
    static final String FOLDER = "registrazioni/";
    private static final String FORMAT = "formato";
    private static final String VERSION = "1";
    private static final String SETTING = "impostazione.";

    // The chosen file is not a Termovago export, or it is not intact.
    static final class InvalidArchive extends IOException {
        InvalidArchive(String reason) {
            super(reason);
        }
    }

    // How many recordings came in, and how many were already on the phone: identical, or with the same name but different.
    static final class Result {
        int imported;
        int identical;
        int different;
    }

    private Archive() {
    }

    // Writes to the output, which it closes, all the recordings in the folder with titles, notes and weather, and the given
    // settings. Returns how many recordings it wrote. None may be in progress: only a piece of it would end up in the file.
    static int export(File folder, Map<String, String> settings, OutputStream output) throws IOException {
        List<File> all = recordings(folder);
        Properties index = new Properties();
        index.setProperty(FORMAT, VERSION);
        settings.forEach((name, value) -> index.setProperty(SETTING + name, value));
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(output))) {
            for (File csv : all) {
                for (File f : parts(csv)) {
                    if (f.exists()) {
                        byte[] data = Files.readAllBytes(f.toPath());
                        write(zip, FOLDER + f.getName(), data);
                        index.setProperty(FOLDER + f.getName(), checksum(data));
                    }
                }
            }
            StringWriter text = new StringWriter();
            index.store(text, null);
            write(zip, INDEX, text.toString().getBytes(StandardCharsets.UTF_8));
        }
        return all.size();
    }

    // Extracts the archive into an empty staging folder and checks every file in it. Returns the settings it contains.
    // InvalidArchive if even a single piece is missing or changed; the other IOExceptions come from the phone, for example when
    // it is out of space.
    static Map<String, String> extract(File archive, File staging) throws IOException {
        try (ZipFile zip = new ZipFile(archive)) {
            ZipEntry indexEntry = zip.getEntry(INDEX);
            if (indexEntry == null) {
                throw new InvalidArchive("the index is missing");
            }
            Properties index = new Properties();
            index.load(new StringReader(new String(read(zip, indexEntry), StandardCharsets.UTF_8)));
            if (!VERSION.equals(index.getProperty(FORMAT))) {
                throw new InvalidArchive("unknown format: " + index.getProperty(FORMAT));
            }
            Map<String, String> settings = new HashMap<>();
            int expected = 0;
            for (String key : index.stringPropertyNames()) {
                if (key.startsWith(SETTING)) {
                    settings.put(key.substring(SETTING.length()), index.getProperty(key));
                } else if (key.startsWith(FOLDER)) {
                    expected++;
                }
            }
            for (ZipEntry item : Collections.list(zip.entries())) {
                if (item.getName().equals(INDEX)) {
                    continue;
                }
                byte[] data = read(zip, item);
                // The index contains only names written by the app: a file that is not listed there is not extracted.
                if (!item.getName().startsWith(FOLDER)
                        || !checksum(data).equals(index.getProperty(item.getName()))) {
                    throw new InvalidArchive("does not match the index: " + item.getName());
                }
                String name = item.getName().substring(FOLDER.length());
                if (!name.equals(new File(name).getName()) || !(name.endsWith(".csv") || name.endsWith(".txt"))) {
                    throw new InvalidArchive("unexpected name: " + item.getName());
                }
                Files.write(new File(staging, name).toPath(), data);
                expected--;
            }
            if (expected != 0) {
                throw new InvalidArchive("some files are missing");
            }
            return settings;
        } catch (ZipException | EOFException | IllegalArgumentException e) {
            throw new InvalidArchive(e.toString());
        }
    }

    // Moves the recordings extracted into the staging folder, which must be on the same disk, to the recordings folder. Those
    // already present are not touched. The CSV is moved last and in one piece: if it stops halfway, the recordings that can be
    // seen are complete, and repeating the import brings in the others.
    static Result import_all(File staging, File folder) throws IOException {
        Result result = new Result();
        for (File csv : recordings(staging)) {
            File here = new File(folder, csv.getName());
            if (here.exists()) {
                if (identical(csv, here)) {
                    result.identical++;
                } else {
                    result.different++;
                }
                continue;
            }
            File[] parts = parts(csv);
            File[] destinations = parts(here);
            for (int i = parts.length - 1; i >= 0; i--) {
                // A title or notes without their CSV are leftovers, and would end up attached to this recording.
                Files.deleteIfExists(destinations[i].toPath());
                if (parts[i].exists()) {
                    Files.move(parts[i].toPath(), destinations[i].toPath(), StandardCopyOption.ATOMIC_MOVE);
                }
            }
            result.imported++;
        }
        return result;
    }

    // True if the two folders contain the same recordings, byte for byte, titles and notes included.
    static boolean sameRecordings(File one, File other) throws IOException {
        List<File> firstRecordings = recordings(one);
        if (firstRecordings.size() != recordings(other).size()) {
            return false;
        }
        for (File csv : firstRecordings) {
            if (!identical(csv, new File(other, csv.getName()))) {
                return false;
            }
        }
        return true;
    }

    // The CSVs in a folder, in date order. A folder that cannot be read is an error, not "no recordings".
    static List<File> recordings(File folder) throws IOException {
        File[] csv = folder.listFiles((d, name) -> name.endsWith(".csv"));
        if (csv == null) {
            throw new IOException("folder cannot be read: " + folder);
        }
        Arrays.sort(csv, Comparator.comparing(File::getName));
        return Arrays.asList(csv);
    }

    // The files of a recording, the CSV first; title, notes and weather may not exist. An export made before the weather was
    // introduced is still valid: that file is simply missing.
    private static File[] parts(File csv) {
        return new File[] {csv, Recording.titleFile(csv), Note.file(csv), Weather.file(csv)};
    }

    private static boolean identical(File csv, File another) throws IOException {
        File[] a = parts(csv);
        File[] b = parts(another);
        for (int i = 0; i < a.length; i++) {
            if (a[i].exists() != b[i].exists() || a[i].exists()
                    && !Arrays.equals(Files.readAllBytes(a[i].toPath()), Files.readAllBytes(b[i].toPath()))) {
                return false;
            }
        }
        return true;
    }

    private static void write(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    // ZipFile does not itself compare the checksum written in each entry: the documentation does not promise it, and here it is
    // needed.
    private static byte[] read(ZipFile zip, ZipEntry item) throws IOException {
        try (InputStream input = zip.getInputStream(item)) {
            byte[] data = input.readAllBytes();
            if (!checksum(data).equals(Long.toHexString(item.getCrc()))) {
                throw new InvalidArchive("damaged: " + item.getName());
            }
            return data;
        }
    }

    private static String checksum(byte[] data) {
        CRC32 crc = new CRC32();
        crc.update(data);
        return Long.toHexString(crc.getValue());
    }
}
