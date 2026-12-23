// The map of the areas downloaded for when there is no connection. It comes from OpenFreeMap, which allows downloading one area
// at a time within precise limits: the normal basemap, OpenTopoMap, asks not to do it. All the areas are in a single file in the
// MBTiles format (a table of tiles), which MapLibre reads by itself. Every change writes a new file and removes the old one:
// MapLibre may have it open, and if something goes wrong halfway the previous one is still good.
package it.marcopreti.termovago;

import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.database.SQLException;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;

final class OfflineMap {

    // OpenFreeMap's limits for each download (openfreemap.org/tos, read on 16 December 2026), not to be exceeded: at most 3,000
    // tiles, 50 MB and 4 requests at a time, with a name that identifies the app.
    static final int MAX_TILES = 3000;
    private static final long MAX_BYTES = 50_000_000;
    private static final int PARALLEL_REQUESTS = 4;

    // Describes the tiles: the address changes with every update of the map, so it is requested every time.
    private static final String DESCRIPTION = "https://tiles.openfreemap.org/planet";
    private static final String ATTRIBUTION = "<a href='https://openfreemap.org'>OpenFreeMap</a> "
            + "<a href='https://www.openmaptiles.org/'>© OpenMapTiles</a> "
            + "Data from <a href='https://www.openstreetmap.org/copyright'>OpenStreetMap</a>";
    private static final int TIMEOUT_MS = 20_000;

    // The area weighs more than OpenFreeMap allows in one go.
    static final class TooLarge extends IOException {
    }

    private OfflineMap() {
    }

    // The file with the downloaded areas, or null if there are none.
    static File file(Context c) {
        File[] all = folder(c).listFiles((d, n) -> n.endsWith(".mbtiles"));
        if (all == null || all.length == 0) {
            return null;
        }
        Arrays.sort(all);   // the name is the instant it was created: the last one is the newest
        return all[all.length - 1];
    }

    // The folder keeps its Italian name because it already exists on phones.
    private static File folder(Context c) {
        return new File(c.getFilesDir(), "mappa");
    }

    static List<Tiles.Area> areas(Context c) {
        List<Tiles.Area> areas = new ArrayList<>();
        File f = file(c);
        if (f == null) {
            return areas;
        }
        try (SQLiteDatabase db = open(f);
             Cursor rows = db.rawQuery("SELECT sud, ovest, nord, est FROM zone", null)) {
            while (rows.moveToNext()) {
                areas.add(new Tiles.Area(rows.getDouble(0), rows.getDouble(1), rows.getDouble(2), rows.getDouble(3)));
            }
        }
        return areas;
    }

    static void delete(Context c) {
        File[] all = folder(c).listFiles();
        for (File f : all == null ? new File[0] : all) {
            f.delete();
        }
    }

    // Downloads an area and adds it to the existing ones. Not to be called from the main thread. "done" receives how many tiles
    // have arrived; if "cancelled" becomes true the download stops and everything stays as it was, as with any error.
    static void download(Context c, Tiles.Area area, IntConsumer done, BooleanSupplier cancelled) throws IOException {
        String appName = appName(c);
        String urlTemplate = tileAddress(appName);
        File folder = folder(c);
        Files.createDirectories(folder.toPath());
        File old = file(c);
        File workFile = new File(folder, "in-corso.tmp");
        Files.deleteIfExists(workFile.toPath());
        if (old != null) {
            Files.copy(old.toPath(), workFile.toPath());
        }
        ExecutorService pool = Executors.newFixedThreadPool(PARALLEL_REQUESTS);
        try {
            List<int[]> tiles = Tiles.tilesOf(area);
            List<Future<byte[]>> futures = new ArrayList<>();
            for (int[] r : tiles) {
                String address = urlTemplate.replace("{z}", "" + r[0]).replace("{x}", "" + r[1]).replace("{y}", "" + r[2]);
                futures.add(pool.submit(() -> read(address, appName, true)));
            }
            try (SQLiteDatabase db = open(workFile)) {
                prepare(db);
                db.beginTransaction();
                try {
                    long weight = 0;
                    for (int i = 0; i < futures.size(); i++) {
                        byte[] data = waitFor(futures.set(i, null));
                        if (cancelled.getAsBoolean()) {
                            throw new IOException("cancelled");
                        }
                        if (data != null) {
                            weight += data.length;
                            if (weight > MAX_BYTES) {
                                throw new TooLarge();
                            }
                            write(db, tiles.get(i), data);
                        }
                        done.accept(i + 1);
                    }
                    db.execSQL("INSERT INTO zone VALUES (?, ?, ?, ?)",
                            new Object[] {area.south, area.west, area.north, area.east});
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            } catch (SQLException e) {
                throw new IOException(e);
            }
            Files.move(workFile.toPath(), new File(folder, System.currentTimeMillis() + ".mbtiles").toPath());
            if (old != null) {
                Files.deleteIfExists(old.toPath());
            }
        } finally {
            pool.shutdownNow();
            Files.deleteIfExists(workFile.toPath());
        }
    }

    private static byte[] waitFor(Future<byte[]> future) throws IOException {
        try {
            return future.get();
        } catch (ExecutionException e) {
            throw new IOException(e.getCause());
        } catch (InterruptedException e) {
            throw new IOException(e);
        }
    }

    // SQLite's safety log (the "journal") is deleted at every write: that way the file is complete on its own, and MapLibre can
    // open it read-only.
    private static SQLiteDatabase open(File f) {
        return SQLiteDatabase.openDatabase(f, new SQLiteDatabase.OpenParams.Builder()
                .addOpenFlags(SQLiteDatabase.CREATE_IF_NECESSARY).setJournalMode(SQLiteDatabase.JOURNAL_MODE_DELETE).build());
    }

    // The tables of the MBTiles format, plus the one of the areas, which is ours: its name and columns (south, west, north, east)
    // stay in Italian because they are already in the files saved on phones.
    private static void prepare(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE IF NOT EXISTS metadata (name TEXT PRIMARY KEY, value TEXT)");
        db.execSQL("CREATE TABLE IF NOT EXISTS tiles (zoom_level INTEGER, tile_column INTEGER, tile_row INTEGER, tile_data BLOB,"
                + " PRIMARY KEY (zoom_level, tile_column, tile_row))");
        db.execSQL("CREATE TABLE IF NOT EXISTS zone (sud REAL, ovest REAL, nord REAL, est REAL)");
        for (String[] item : new String[][] {{"name", "Termovago"}, {"format", "pbf"}, {"attribution", ATTRIBUTION},
                {"minzoom", "" + Tiles.MIN_ZOOM}, {"maxzoom", "" + Tiles.MAX_ZOOM}}) {
            db.execSQL("INSERT OR REPLACE INTO metadata VALUES (?, ?)", item);
        }
    }

    private static void write(SQLiteDatabase db, int[] r, byte[] data) {
        ContentValues row = new ContentValues();
        row.put("zoom_level", r[0]);
        row.put("tile_column", r[1]);
        row.put("tile_row", (1 << r[0]) - 1 - r[2]);   // in MBTiles rows are counted from the south
        row.put("tile_data", data);
        db.insertWithOnConflict("tiles", null, row, SQLiteDatabase.CONFLICT_REPLACE);
    }

    private static String tileAddress(String appName) throws IOException {
        byte[] text = read(DESCRIPTION, appName, false);
        if (text == null) {
            throw new IOException("map description missing");
        }
        try {
            return new JSONObject(new String(text, StandardCharsets.UTF_8)).getJSONArray("tiles").getString(0);
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    // One request, repeated once if the network stumbles; null if there is nothing in that tile, for example on the open sea.
    // With "compressed" the data stays as it arrives: MapLibre can open it, and it takes up less than half the space.
    private static byte[] read(String address, String appName, boolean compressed) throws IOException {
        try {
            return ask(address, appName, compressed);
        } catch (IOException e) {
            return ask(address, appName, compressed);
        }
    }

    private static byte[] ask(String address, String appName, boolean compressed) throws IOException {
        HttpURLConnection network = (HttpURLConnection) new URL(address).openConnection();
        network.setConnectTimeout(TIMEOUT_MS);
        network.setReadTimeout(TIMEOUT_MS);
        network.setRequestProperty("User-Agent", appName);
        if (compressed) {
            network.setRequestProperty("Accept-Encoding", "gzip");   // unless requested by hand, Android decompresses by itself
        }
        int status = network.getResponseCode();
        if (status == HttpURLConnection.HTTP_NO_CONTENT || status == HttpURLConnection.HTTP_NOT_FOUND) {
            return null;
        }
        if (status != HttpURLConnection.HTTP_OK) {
            throw new IOException("response " + status + " from " + address);
        }
        try (InputStream data = network.getInputStream()) {
            return data.readAllBytes();
        }
    }

    private static String appName(Context c) {
        try {
            return "Termovago/" + c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName + " (Android)";
        } catch (PackageManager.NameNotFoundException e) {
            return "Termovago (Android)";
        }
    }
}
