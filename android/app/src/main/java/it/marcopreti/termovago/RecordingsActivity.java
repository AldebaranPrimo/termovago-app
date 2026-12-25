// List of the recordings made, newest first: the title if there is one, day and time, how many readings, from what temperature to
// what temperature. A tap opens the map, where the recording can be given a title or deleted: on coming back here the list is
// rebuilt. The one in progress appears too, with what it has written so far. The icon at the top opens the panel to export or
// import them all; at the bottom, the privacy policy. Opening this screen also completes any weather left without values.
package it.marcopreti.termovago;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.Log;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiFunction;

public class RecordingsActivity extends Activity {

    private static final int EXPORT = 1;
    private static final int IMPORT = 2;
    private static final DateTimeFormatter FILE_NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm", Locale.ROOT);


    // The files are read in full: with many recordings, on the main thread the screen would freeze.
    private final ExecutorService reader = Executors.newSingleThreadExecutor();
    private LinearLayout root;
    // Summaries already computed, by file name and size: on coming back here, what has not changed is not read again.
    private final Map<String, String> summaries = new HashMap<>();

    @Override
    protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        root = Ui.scrollingColumn(this);
    }

    @Override
    protected void onStart() {
        super.onStart();
        fill();
        // Weather left without values, for example because there was no connection in the mountains, is requested now.
        File folder = getExternalFilesDir(RecordingService.FOLDER);
        Weather.QUEUE.execute(() -> Weather.completeAll(folder, Weather::download, java.time.Instant.now()));
    }

    private void fill() {
        root.removeAllViews();
        TextView title = Ui.text(this, 24, R.color.text, true);
        title.setText(R.string.recordings);
        File[] file = getExternalFilesDir(RecordingService.FOLDER).listFiles((d, n) -> n.endsWith(".csv"));
        boolean none = file == null || file.length == 0;
        LinearLayout header = Ui.header(this, title);
        header.addView(Ui.icon(this, R.drawable.ic_settings, R.string.export_and_import,
                () -> new DataPanel(this, RecordingService.state().active, none,
                        this::chooseWhereToExport, this::chooseWhatToImport).show()));
        root.addView(header);

        if (none) {
            TextView empty = Ui.text(this, 16, R.color.text_secondary, false);
            empty.setText(R.string.no_recordings);
            root.addView(empty, Ui.withMargin(this));
            root.addView(Ui.privacyLink(this), Ui.withMargin(this));
            return;
        }
        TextView hint = Ui.text(this, 16, R.color.text_secondary, false);
        hint.setText(R.string.tap_recording);
        root.addView(hint, Ui.withMargin(this));
        Arrays.sort(file, Comparator.comparing(File::getName).reversed());   // the name starts with date and time
        for (File f : file) {
            append(f);
        }
        root.addView(Ui.privacyLink(this), Ui.withMargin(this));
    }

    // Android asks where to save: the app needs no permissions, and sees only the file it created.
    private void chooseWhereToExport() {
        String name = "termovago-" + FILE_NAME.format(LocalDateTime.now()) + ".zip";
        startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/zip").putExtra(Intent.EXTRA_TITLE, name), EXPORT);
    }

    // Any type of file: some programs do not recognise a zip and would show it as not selectable. If the file is the wrong one,
    // the check says so.
    private void chooseWhatToImport() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*"), IMPORT);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (result != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        if (request == EXPORT) {
            work(R.string.exporting, Transfer::export, data.getData());
        } else if (request == IMPORT) {
            work(R.string.importing, Transfer::import_all, data.getData());
        }
    }

    // Runs the task off the main thread, with the panel saying to wait and then the result. If the screen goes away in the
    // meantime, the task finishes all the same.
    private void work(int waiting, BiFunction<Context, Uri, String> task, Uri document) {
        DataPanel panel = new DataPanel(this, waiting);
        panel.show();
        Context app = getApplicationContext();
        new Thread(() -> {
            String phrase = task.apply(app, document);
            runOnUiThread(() -> {
                if (!isDestroyed()) {
                    panel.finished(phrase);
                    fill();
                }
            });
        }).start();
    }

    // The button appears at once with the date; the summary is added as soon as the file has been read.
    private void append(File f) {
        Button b = Ui.button(this, false);
        b.setMaxLines(4);   // the phone shows two of them, and a long title already takes up two by itself
        String title = Recording.title(f);
        String date = title(this, f.getName());
        String key = f.getName() + " " + f.length();
        String alreadyRead = summaries.get(key);
        b.setText(text(title, alreadyRead == null ? date : date + "\n" + alreadyRead));
        b.setOnClickListener(v -> startActivity(new Intent(this, MapActivity.class)
                .putExtra(TrackActivity.FILE, f.getName())));
        root.addView(b, Ui.withMargin(this));
        if (alreadyRead != null) {
            return;
        }
        reader.execute(() -> {
            String summary;
            try {
                summary = summary(Track.read(f));
            } catch (IOException e) {
                Log.w("Termovago", "reading " + f.getName(), e);
                summary = getString(R.string.unreadable);
            }
            String freshSummary = summary;
            runOnUiThread(() -> {
                summaries.put(key, freshSummary);
                b.setText(text(title, date + "\n" + freshSummary));
            });
        });
    }

    // The title, if there is one, standing out above the rest.
    private static CharSequence text(String title, String rest) {
        if (title == null) {
            return rest;
        }
        SpannableString s = new SpannableString(title + "\n" + rest);
        s.setSpan(new StyleSpan(Typeface.BOLD), 0, title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        s.setSpan(new RelativeSizeSpan(1.2f), 0, title.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    private String summary(Track t) {
        if (t.readings.isEmpty()) {
            return getString(R.string.no_readings);
        }
        int min = Integer.MAX_VALUE;
        int max = Integer.MIN_VALUE;
        for (Track.TrackPoint p : t.readings) {
            min = Math.min(min, p.tenths);
            max = Math.max(max, p.tenths);
        }
        return getResources().getQuantityString(R.plurals.summary, t.readings.size(), t.readings.size(),
                min / 10.0, max / 10.0);
    }

    // "2026-12-15_13-56-07.csv" -> "Tuesday 15 December 2026, 13:56"; a different name stays as it is.
    static String title(Context c, String name) {
        return title(name, Language.date(c, "EEEE d MMMM yyyy, HH:mm"));
    }

    // As above but "15 Dec 2026, 13:56": in the map and the chart the arrow and the icons leave little room for the title, and
    // with the day of the week the time was cut off.
    static String shortTitle(Context c, String name) {
        return title(name, Language.date(c, "d MMM yyyy, HH:mm"));
    }

    private static String title(String name, DateTimeFormatter format) {
        try {
            return format.format(LocalDateTime.parse(name.replace(".csv", ""), Recording.NAME));
        } catch (DateTimeParseException e) {
            return name;
        }
    }

    @Override
    protected void onDestroy() {
        reader.shutdownNow();
        super.onDestroy();
    }
}
