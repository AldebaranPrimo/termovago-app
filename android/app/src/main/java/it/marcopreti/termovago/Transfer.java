// Export and import of all the recordings, on the Android side: reads and writes the file in the place chosen by the user
// (Download, Drive…), moves the settings and returns the phrase to show at the end, with the numbers. The content of the file and
// the checks are in Archive. To be called off the main thread and never while recording.
package it.marcopreti.termovago;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.util.Log;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

final class Transfer {

    private static final String TAG = "Termovago";

    private Transfer() {
    }

    // Writes everything to the document just created, then reads it back and compares it with the recordings: it will be the only
    // copy once the app is uninstalled. If something goes wrong it deletes it, so that no file that merely looks good is left
    // around.
    static synchronized String export(Context c, Uri document) {
        File recordings = c.getExternalFilesDir(RecordingService.FOLDER);
        File staging = new File(c.getExternalFilesDir(null), "appoggio");
        try {
            clear(staging);
            OutputStream output = c.getContentResolver().openOutputStream(document, "wt");
            if (output == null) {
                throw new FileNotFoundException(document.toString());
            }
            int howMany = Archive.export(recordings, settings(c), output);
            Archive.extract(copy(c, document, staging), staging);
            if (!Archive.sameRecordings(recordings, staging)) {
                throw new IOException("the file read back differs from the recordings");
            }
            return c.getResources().getQuantityString(R.plurals.exported, howMany, howMany);
        } catch (IOException | RuntimeException e) {   // the apps that provide documents also throw exceptions of their own
            Log.w(TAG, "export", e);
            try {
                DocumentsContract.deleteDocument(c.getContentResolver(), document);
            } catch (IOException | RuntimeException other) {
                Log.w(TAG, "failed file left behind: " + document, other);
            }
            return c.getString(R.string.not_exported);
        } finally {
            delete(staging);
        }
    }

    // Adds the recordings in the document to those already present, without touching them.
    static synchronized String import_all(Context c, Uri document) {
        File recordings = c.getExternalFilesDir(RecordingService.FOLDER);
        File staging = new File(c.getExternalFilesDir(null), "appoggio");   // same disk: the move is immediate
        try {
            clear(staging);
            Map<String, String> settings = Archive.extract(copy(c, document, staging), staging);
            Archive.Result e = Archive.import_all(staging, recordings);
            putBack(c, settings);
            String phrase = c.getResources().getQuantityString(R.plurals.imported, e.imported, e.imported);
            if (e.identical > 0) {
                phrase += "\n" + c.getResources().getQuantityString(R.plurals.already_present, e.identical, e.identical);
            }
            if (e.different > 0) {
                phrase += "\n" + c.getResources().getQuantityString(R.plurals.different, e.different, e.different);
            }
            return phrase;
        } catch (Archive.InvalidArchive e) {
            Log.w(TAG, "import", e);
            return c.getString(R.string.invalid_file);
        } catch (IOException | RuntimeException e) {
            Log.w(TAG, "import", e);
            return c.getString(R.string.not_imported);
        } finally {
            delete(staging);
        }
    }

    // The only setting of the app is the chosen thermometer.
    private static Map<String, String> settings(Context c) {
        Map<String, String> m = new HashMap<>();
        for (String name : new String[] {RecordingService.ADDRESS, RecordingService.MODEL}) {
            String value = RecordingService.preferences(c).getString(name, null);
            if (value != null) {
                m.put(name, value);
            }
        }
        return m;
    }

    // Restores the thermometer only if none has been chosen here yet.
    private static void putBack(Context c, Map<String, String> settings) {
        SharedPreferences preferences = RecordingService.preferences(c);
        String address = settings.get(RecordingService.ADDRESS);
        if (address != null && !preferences.contains(RecordingService.ADDRESS)) {
            preferences.edit().putString(RecordingService.ADDRESS, address)
                    .putString(RecordingService.MODEL, settings.get(RecordingService.MODEL)).apply();
        }
    }

    // A document may not be a real file (Drive): it is copied so that it can be opened as a zip.
    private static File copy(Context c, Uri document, File staging) throws IOException {
        File zip = new File(staging, "archivio.zip");
        try (InputStream input = c.getContentResolver().openInputStream(document)) {
            if (input == null) {
                throw new FileNotFoundException(document.toString());
            }
            Files.copy(input, zip.toPath());
        }
        return zip;
    }

    // Prepares the empty staging folder, even if a previous run was interrupted.
    private static void clear(File folder) throws IOException {
        delete(folder);
        Files.createDirectory(folder.toPath());
    }

    private static void delete(File folder) {
        File[] input = folder.listFiles();
        if (input != null) {
            for (File f : input) {
                f.delete();
            }
        }
        folder.delete();
    }
}
