// Main screen: starts and stops the recording, lets the user choose the thermometer among those heard nearby, shows which
// thermometer is in use and its temperature, with the chart of the last 30 minutes and a small map of the current position: a tap
// opens them full screen, without stopping anything. While recording, the user can make a note of how it feels, which stays tied
// to that moment and that place. It also leads to past recordings and, if a connected watch does not have the app yet, offers to
// install it there. It warns when the phone's battery saver would turn GPS off. It
// does not own the recording, which lives in RecordingService: it rereads its state every second.
package it.marcopreti.termovago;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class MainActivity extends Activity {

    private static final long UPDATE_EVERY_MS = 1000;
    // Beyond this silence the temperature or position on screen is old, and the screen says so.
    private static final long SILENCE_MS = RecordingService.SILENCE_MS;

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private TextView thermometer;
    private TextView temperature;
    private TextView subtitle;
    private FrameLayout chartBox;
    private ChartView chart;
    private LinearLayout mapRow;
    private FrameLayout mapBox;
    private TextView gpsWaiting;
    private SmallMap map;         // null until needed: creating it is costly, and it is not visible when not recording
    private TextView details;
    private TextView notice;
    private Button openBatterySaver;
    private LinearLayout list;
    private Button startStop;
    private Button makeNoteButton;
    private Button changeThermometerButton;
    private Button offline;
    private Button installOnWatch;
    private Set<String> watchesWithoutApp = Set.of();
    private LinearLayout choiceHeader;      // arrow and title while choosing or changing the thermometer
    private TextView choiceTitle;
    // The thermometer in use before "Change thermometer", to put it back if the user goes back; null if it is not being changed.
    private String previousAddress;
    private String previousModel;

    private final Runnable update = new Runnable() {
        @Override
        public void run() {
            show(RecordingService.state());
            mainHandler.postDelayed(this, UPDATE_EVERY_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        build();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (map != null) {
            map.view.onStart();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (map != null) {
            map.resume();
        }
        update.run();
        // Asked again at every return: in the meantime the app may have been installed, or the watch connected.
        WatchInstall.findWatchesWithoutApp(this, watches -> {
            watchesWithoutApp = watches;
            show(RecordingService.state());
        });
    }

    @Override
    protected void onPause() {
        mainHandler.removeCallbacks(update);
        if (map != null) {
            map.view.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onStop() {
        if (map != null) {
            map.view.onStop();
        }
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        if (map != null) {
            map.view.onDestroy();
        }
        super.onDestroy();
    }

    // "Start recording": first the missing permissions, with the reason for the location one, then the service. The notification is optional, the other two are not.
    private void start() {
        List<String> missing = new ArrayList<>();
        for (String p : new String[] {Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.POST_NOTIFICATIONS}) {
            if (!granted(p)) {
                missing.add(p);
            }
        }
        if (missing.isEmpty()) {
            startRecordingService();
        } else {
            Runnable request = () -> requestPermissions(missing.toArray(new String[0]), 1);
            if (missing.contains(Manifest.permission.ACCESS_FINE_LOCATION)) {
                new LocationPanel(this, request).show();
            } else {
                request.run();
            }
        }
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        if (granted(Manifest.permission.BLUETOOTH_SCAN) && granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            startRecordingService();
        } else if (permissions.length > 0) {
            // After two refusals Android no longer shows the request: open the page where they can be granted by hand.
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", getPackageName(), null)));
        }
    }

    private boolean granted(String permission) {
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private void startRecordingService() {
        startForegroundService(command(RecordingService.START));
        mainHandler.post(() -> show(RecordingService.state()));
    }

    private Intent command(String action) {
        return new Intent(this, RecordingService.class).setAction(action);
    }

    // Redraws everything from a snapshot of the service's state.
    private void show(State s) {
        String name = RecordingService.thermometerName(this);
        long now = SystemClock.elapsedRealtime();
        boolean waitingForChoice = s.active && s.chosen == null;

        thermometer.setVisibility(name == null ? View.GONE : View.VISIBLE);
        thermometer.setText(name);
        temperature.setText(s.reading == null ? "– °C"
                : Language.number("%.1f °C", s.reading.degrees()));
        subtitle.setText(!s.active ? getString(name == null ? R.string.stopped_no_thermometer : R.string.stopped)
                : waitingForChoice ? getString(R.string.choose)
                : s.reading == null ? getString(R.string.listening)
                : getString(R.string.recording_status, (now - s.lastSignalMs) / 1000));

        chartBox.setVisibility(s.reading == null ? View.GONE : View.VISIBLE);
        mapRow.setVisibility(s.reading == null ? View.GONE : View.VISIBLE);
        if (s.reading != null) {
            chart.show(s.track);
            showMap(s);
            details.setText(getString(R.string.details,
                    s.reading.humidity,
                    FeelsLike.degrees(s.reading.degrees(), s.reading.humidity),
                    s.battery == null ? "–" : s.battery + "%",
                    s.signal,
                    s.accuracy == null ? getString(R.string.gps_missing)
                            : getString(R.string.gps, Math.round(s.accuracy),
                                    ((s.active ? now : s.lastSignalMs) - s.lastPositionMs) / 1000),
                    s.track.readings.size()));
        }

        boolean gpsOff = batterySaverStopsGps();
        String problem = s.error != null ? s.error
                : s.active && s.bluetoothOff ? getString(R.string.bluetooth_off)
                : gpsOff ? getString(R.string.battery_saver)
                : s.active && s.reading != null && now - s.lastSignalMs > SILENCE_MS ? getString(R.string.silence)
                : s.active && s.accuracy != null && now - s.lastPositionMs > SILENCE_MS
                        ? getString(R.string.gps_lost)
                : null;
        notice.setVisibility(problem == null ? View.GONE : View.VISIBLE);
        notice.setText(problem);
        openBatterySaver.setVisibility(gpsOff ? View.VISIBLE : View.GONE);

        list.setVisibility(waitingForChoice ? View.VISIBLE : View.GONE);
        if (waitingForChoice) {
            showNearby(s);
        }
        startStop.setText(s.active ? R.string.stop : R.string.start);
        startStop.setOnClickListener(v -> {
            if (s.active) {
                startService(command(RecordingService.STOP));
            } else {
                start();
            }
        });
        makeNoteButton.setVisibility(s.active && s.file != null ? View.VISIBLE : View.GONE);
        changeThermometerButton.setVisibility(!s.active && name != null ? View.VISIBLE : View.GONE);
        offline.setVisibility(s.active ? View.GONE : View.VISIBLE);
        installOnWatch.setVisibility(s.active || watchesWithoutApp.isEmpty() ? View.GONE : View.VISIBLE);
        if (name != null) {
            previousAddress = null;   // the new thermometer has been chosen, the change is over
        }
        choiceHeader.setVisibility(waitingForChoice || previousAddress != null ? View.VISIBLE : View.GONE);
        choiceTitle.setText(previousAddress == null ? R.string.choose_thermometer : R.string.change_thermometer);
    }

    // "Note how it feels". Time and place are those of the tap, not of when the user finishes writing: on foot, that is tens of
    // metres further on.
    private void saveNote() {
        State s = RecordingService.state();
        File csv = new File(getExternalFilesDir(RecordingService.FOLDER), s.file);
        OffsetDateTime time = OffsetDateTime.now();
        boolean withPlace = s.lat != null && Track.reliable(
                (SystemClock.elapsedRealtime() - s.lastPositionMs) / 1000.0, s.accuracy);
        Double lat = withPlace ? s.lat : null;
        Double lon = withPlace ? s.lon : null;
        new NotePanel(this, text -> {
            try {
                new Note(time, lat, lon, text).save(csv);
                Toast.makeText(this, withPlace ? R.string.note_saved : R.string.note_saved_without_place, Toast.LENGTH_SHORT).show();
            } catch (IOException e) {
                Log.w("Termovago", "note of " + s.file, e);
                Toast.makeText(this, R.string.note_not_saved, Toast.LENGTH_LONG).show();
            }
        }).show();
    }

    // "Change thermometer": forgets the one in use, so the next start looks for those nearby and lists them.
    private void changeThermometer() {
        SharedPreferences preferences = RecordingService.preferences(this);
        previousAddress = preferences.getString(RecordingService.ADDRESS, null);
        previousModel = preferences.getString(RecordingService.MODEL, null);
        preferences.edit().remove(RecordingService.ADDRESS).remove(RecordingService.MODEL).apply();
        list.removeAllViews();
        show(RecordingService.state());
    }

    // The arrow while choosing: stops the search, if it had started, and puts the previous thermometer back, if there was one.
    // Nothing is lost: until a thermometer is chosen, nothing is recorded.
    private void cancelChoice() {
        State s = RecordingService.state();
        if (s.active && s.chosen != null) {
            return;   // chosen just before the tap: it is already recording, and the arrow must not stop it
        }
        if (previousAddress != null) {
            RecordingService.preferences(this).edit()
                    .putString(RecordingService.ADDRESS, previousAddress)
                    .putString(RecordingService.MODEL, previousModel).apply();
        }
        if (s.active) {
            startService(command(RecordingService.STOP));
        }
        mainHandler.post(() -> show(RecordingService.state()));
    }

    // Until the first GPS fix the tile says so in words: a map without a position would show the whole world.
    private void showMap(State s) {
        gpsWaiting.setVisibility(s.lat == null ? View.VISIBLE : View.GONE);
        if (s.lat == null) {
            return;
        }
        if (map == null) {
            map = new SmallMap(this, mapBox, () -> open(MapActivity.class));
        }
        map.update(s);
    }

    // Opens full screen the map or chart of the recording in progress, or of the last one just stopped.
    private void open(Class<? extends TrackActivity> activity) {
        String file = RecordingService.state().file;
        if (file != null) {
            startActivity(new Intent(this, activity).putExtra(TrackActivity.FILE, file));
        }
    }

    // With battery saver on, Android may turn GPS off as soon as the screen goes off, and no app can prevent it: the recording
    // would continue with a frozen position. If it turns on once recording has started, the service gives the alert.
    private boolean batterySaverStopsGps() {
        return RecordingService.batterySaverStopsGps(this);
    }

    // One button per thermometer, updated in place: rebuilding them every second would lose the tap.
    private void showNearby(State s) {
        for (Map.Entry<String, State.Nearby> item : s.nearby.entrySet()) {
            Button b = list.findViewWithTag(item.getKey());
            if (b == null) {
                b = Ui.button(this, false);
                b.setTag(item.getKey());
                b.setOnClickListener(v -> startService(command(RecordingService.CHOOSE)
                        .putExtra(RecordingService.ADDRESS, (String) v.getTag())));
                list.addView(b, Ui.withMargin(this));
            }
            State.Nearby nearby = item.getValue();
            b.setText(getString(R.string.nearby_thermometer, nearby.model,
                    Language.number("%.1f", nearby.reading.degrees()), item.getKey(), nearby.signal));
        }
    }

    private void build() {
        LinearLayout root = Ui.scrollingColumn(this);

        // Icon and name stay even while recording: without them, an open screen does not tell which app it is.
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView icon = new ImageView(this);
        icon.setImageResource(R.mipmap.ic_launcher);
        int iconSide = Ui.dp(this, 48);
        header.addView(icon, new LinearLayout.LayoutParams(iconSide, iconSide));
        TextView name = Ui.text(this, 24, R.color.text, true);
        name.setText(R.string.app_name);
        name.setPadding(Ui.dp(this, 12), 0, 0, 0);
        header.addView(name);
        root.addView(header);

        choiceTitle = Ui.text(this, 20, R.color.text, true);
        choiceHeader = Ui.header(this, choiceTitle, this::cancelChoice);
        root.addView(choiceHeader, Ui.withMargin(this));

        notice = Ui.text(this, 15, R.color.error, true);
        root.addView(notice, Ui.withMargin(this));
        openBatterySaver = Ui.button(this, false);
        openBatterySaver.setText(R.string.open_battery_saver);
        openBatterySaver.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)));
        root.addView(openBatterySaver, Ui.withMargin(this));

        thermometer = Ui.text(this, 16, R.color.text, true);
        root.addView(thermometer, Ui.withMargin(this));
        temperature = Ui.text(this, 56, R.color.text, true);
        temperature.setIncludeFontPadding(false);
        root.addView(temperature);
        subtitle = Ui.text(this, 16, R.color.text_secondary, false);
        root.addView(subtitle);

        chartBox = tile();
        chart = new ChartView(this, false);
        chartBox.addView(chart);
        chartBox.setContentDescription(getString(R.string.small_chart));
        chartBox.setOnClickListener(v -> open(ChartActivity.class));
        LinearLayout.LayoutParams chartSize = Ui.withMargin(this);
        chartSize.height = Ui.dp(this, 135);   // so that "Recordings and maps" is visible without scrolling
        root.addView(chartBox, chartSize);

        mapRow = new LinearLayout(this);
        mapRow.setGravity(Gravity.CENTER_VERTICAL);
        mapBox = tile();
        gpsWaiting = Ui.text(this, 14, R.color.text_secondary, false);
        gpsWaiting.setText(R.string.gps_waiting);
        gpsWaiting.setGravity(Gravity.CENTER);
        mapBox.addView(gpsWaiting);
        int mapSide = Ui.dp(this, SmallMap.SIDE_DP);
        mapRow.addView(mapBox, new LinearLayout.LayoutParams(mapSide, mapSide));
        details = Ui.text(this, 14, R.color.text, false);
        details.setPadding(Ui.dp(this, 14), 0, 0, 0);
        details.setLineSpacing(Ui.dp(this, 4), 1f);
        mapRow.addView(details);
        root.addView(mapRow, Ui.withMargin(this));

        list = Ui.column(this);
        root.addView(list);

        makeNoteButton = Ui.button(this, false);
        makeNoteButton.setText(R.string.make_note);
        makeNoteButton.setOnClickListener(v -> saveNote());
        root.addView(makeNoteButton, Ui.withMargin(this));

        startStop = Ui.button(this, true);
        root.addView(startStop, Ui.withMargin(this));

        Button recordings = Ui.button(this, false);
        recordings.setText(R.string.recordings_and_maps);
        recordings.setOnClickListener(v -> startActivity(new Intent(this, RecordingsActivity.class)));
        root.addView(recordings, Ui.withMargin(this));

        changeThermometerButton = Ui.button(this, false);
        changeThermometerButton.setText(R.string.change_thermometer);
        changeThermometerButton.setOnClickListener(v -> changeThermometer());
        root.addView(changeThermometerButton, Ui.withMargin(this));

        offline = Ui.button(this, false);
        offline.setText(R.string.offline_maps);
        offline.setOnClickListener(v -> startActivity(new Intent(this, AreaActivity.class)));
        root.addView(offline, Ui.withMargin(this));

        installOnWatch = Ui.button(this, false);
        installOnWatch.setText(R.string.install_on_watch);
        installOnWatch.setOnClickListener(v -> WatchInstall.openPlayStore(this, watchesWithoutApp));
        root.addView(installOnWatch, Ui.withMargin(this));
    }

    // A tile with rounded corners that clips its content.
    private FrameLayout tile() {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(Ui.background(this, R.color.surface));
        f.setClipToOutline(true);
        return f;
    }
}
