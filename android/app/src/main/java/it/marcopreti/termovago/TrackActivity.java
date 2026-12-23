// Base of the two full-screen activities, map and chart: it takes care of finding the readings of the recording to show. If it is
// the one in progress it takes them from the service and calls show() again when more arrive, without stopping anything; if it is
// finished it reads it back from the file. It receives the file name with FILE. It gives both the same header: arrow, title, an
// icon to switch to the other screen and one for the settings, where the recording can be given a title, turned into a link,
// shared or deleted.
package it.marcopreti.termovago;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.core.content.FileProvider;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

abstract class TrackActivity extends Activity {

    static final String FILE = "file";

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private Track track;
    private int shown = -1;   // readings already passed to show()
    private TextView title;
    private TextView subtitle;

    private final Runnable follow = new Runnable() {
        @Override
        public void run() {
            if (track.readings.size() != shown) {
                shown = track.readings.size();
                show(track);
            }
            mainHandler.postDelayed(this, intervalMs());
        }
    };

    // Receives all the readings: the first time, and then whenever the recording in progress has grown.
    protected abstract void show(Track t);

    protected abstract void unreadable();

    protected long intervalMs() {
        return 1000;
    }

    protected String fileName() {
        return getIntent().getStringExtra(FILE);
    }

    private File file() {
        return new File(getExternalFilesDir(RecordingService.FOLDER), fileName());
    }

    // The header of the two screens. The icon of the other one opens it in place of this one: that way the arrow always leads
    // back to where the user came in from, however many times they switched between the two.
    protected LinearLayout header(int icon, int description, Class<? extends TrackActivity> other) {
        LinearLayout texts = Ui.column(this);
        title = Ui.text(this, 15, R.color.text, true);
        title.setSingleLine();
        title.setEllipsize(TextUtils.TruncateAt.END);
        subtitle = Ui.text(this, 13, R.color.text_secondary, false);
        subtitle.setSingleLine();
        texts.addView(title);
        texts.addView(subtitle);
        writeTitle();
        LinearLayout header = Ui.header(this, texts, this::finish);
        header.addView(Ui.icon(this, icon, description, () -> {
            startActivity(new Intent(this, other).putExtra(FILE, fileName()));
            finish();
        }));
        header.addView(Ui.icon(this, R.drawable.ic_settings, R.string.settings, this::settings));
        return header;
    }

    // The title with the date below; without a title, just the date.
    private void writeTitle() {
        String value = Recording.title(file());
        String date = RecordingsActivity.shortTitle(this, fileName());
        title.setText(value == null ? date : value);
        subtitle.setText(date);
        subtitle.setVisibility(value == null ? View.GONE : View.VISIBLE);
    }

    // Title, weather, link, sharing and deletion. The recording in progress cannot be deleted: the service is writing to it.
    private void settings() {
        new RecordingPanel(this, Recording.title(file()), RecordingsActivity.shortTitle(this, fileName()), inProgress(),
                weather(), TripLink.read(file(), Instant.now()), this::setTitle, this::createLink, this::sendLink,
                this::deleteLink, this::share, this::delete).show();
    }

    // Publishes the trip on the page for the PC and opens Android's share sheet with the link. An old trip without weather gets
    // it added first; if it does not arrive, the trip is published all the same.
    private void createLink() {
        File csv = file();
        Toast.makeText(this, R.string.creating_link, Toast.LENGTH_LONG).show();
        new Thread(() -> {
            try {
                Weather.prepare(csv);
                Weather.complete(csv, Weather::download, Instant.now());
                TripLink link = TripLink.create(csv, BuildConfig.PAGE);
                mainHandler.post(() -> {
                    if (!isDestroyed()) {
                        sendLink(link);
                    }
                });
            } catch (SharedTrip.TooShort e) {
                warn(R.string.link_too_short);
            } catch (TripLink.TooMany e) {
                warn(R.string.link_too_many);
            } catch (IOException e) {
                Log.w("Termovago", "link for " + csv.getName(), e);
                warn(R.string.link_not_created);
            }
        }).start();
    }

    private void sendLink(TripLink link) {
        startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, link.address(BuildConfig.PAGE)), null));
    }

    private void deleteLink(TripLink link) {
        File csv = file();
        new Thread(() -> {
            try {
                link.delete(csv, BuildConfig.PAGE);
                warn(R.string.link_deleted);
            } catch (IOException e) {
                Log.w("Termovago", "deleting the link for " + csv.getName(), e);
                warn(R.string.link_not_deleted);
            }
        }).start();
    }

    // A short message at the bottom, from any thread and even if the screen has been closed in the meantime.
    private void warn(int phrase) {
        mainHandler.post(() -> Toast.makeText(getApplicationContext(), phrase, Toast.LENGTH_LONG).show());
    }

    // The weather lines to show, start and end; none if there is no weather or it cannot be read.
    private List<String> weather() {
        List<String> lines = new ArrayList<>();
        try {
            for (Weather m : Weather.read(file())) {
                lines.add(m.line(this::getString));
            }
        } catch (IOException e) {
            Log.w("Termovago", "weather of " + fileName(), e);
        }
        return lines;
    }

    // Opens Android's share sheet with the CSV and, if they exist, the notes and the weather. The files stay where they are:
    // whoever receives them is allowed to read only those. The "note" and "meteo" suffixes stay in Italian because files already
    // shared have them.
    private void share() {
        File csv = file();
        File notes = Note.file(csv);
        File weather = Weather.file(csv);
        String name = Recording.sharedName(csv);
        ArrayList<Uri> attachments = new ArrayList<>();
        attachments.add(address(csv, name));
        if (notes.exists()) {
            attachments.add(address(notes, name.replace(".csv", " note.txt")));
        }
        if (weather.exists()) {
            attachments.add(address(weather, name.replace(".csv", " meteo.txt")));
        }
        Intent send = attachments.size() == 1
                ? new Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, attachments.get(0))
                : new Intent(Intent.ACTION_SEND_MULTIPLE).setType("text/*")
                        .putParcelableArrayListExtra(Intent.EXTRA_STREAM, attachments);
        send.putExtra(Intent.EXTRA_SUBJECT, "Termovago, " + name.replace(".csv", ""));
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        startActivity(Intent.createChooser(send, null));
    }

    private Uri address(File f, String name) {
        return FileProvider.getUriForFile(this, getPackageName() + ".file", f, name);
    }

    // The notes saved in this recording; none if the file cannot be read, because the rest is useful anyway.
    protected List<Note> notes() {
        try {
            return Note.read(file());
        } catch (IOException e) {
            Log.w("Termovago", "notes of " + fileName(), e);
            return List.of();
        }
    }

    private void setTitle(String newValue) {
        try {
            Recording.setTitle(file(), newValue);
        } catch (IOException e) {
            Log.w("Termovago", "title of " + fileName(), e);
            Toast.makeText(this, R.string.title_not_saved, Toast.LENGTH_LONG).show();
        }
        writeTitle();
    }

    // The link goes away with the recording: afterwards, the phone would no longer know which one to remove.
    private void delete() {
        TripLink link = TripLink.read(file(), Instant.now());
        try {
            Recording.delete(file());
        } catch (IOException e) {
            Log.w("Termovago", "deleting " + fileName(), e);
            Toast.makeText(this, R.string.not_deleted, Toast.LENGTH_LONG).show();
            return;
        }
        if (link != null && link.canBeDeleted()) {
            deleteLink(link);
        }
        RecordingService.forget(fileName());
        finish();
    }

    protected boolean inProgress() {
        State s = RecordingService.state();
        return s.active && fileName().equals(s.file);
    }

    @Override
    protected void onPostCreate(Bundle savedState) {
        super.onPostCreate(savedState);
        State s = RecordingService.state();
        if (fileName().equals(s.file)) {
            track = s.track;
            return;
        }
        File file = file();
        new Thread(() -> {
            try {
                Track readTrack = Track.read(file);
                mainHandler.post(() -> {
                    if (!isDestroyed()) {
                        track = readTrack;
                        show(readTrack);
                    }
                });
            } catch (IOException e) {
                Log.w("Termovago", "reading " + fileName(), e);
                mainHandler.post(this::unreadable);
            }
        }).start();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (fileName().equals(RecordingService.state().file)) {
            follow.run();
        }
    }

    @Override
    protected void onPause() {
        mainHandler.removeCallbacks(follow);
        super.onPause();
    }
}
