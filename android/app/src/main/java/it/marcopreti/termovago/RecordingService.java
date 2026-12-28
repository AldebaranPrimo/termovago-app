// Foreground service: the heart of the app. It listens to the thermometer over Bluetooth, follows the position with GPS and
// writes one row every 2 seconds and at every change of value (Sampler, Recording). It keeps going with the screen off and even
// when the screen is closed; it stops only with "Stop", in the app or in the notification, which also shows the current
// temperature, as the widget (WidgetTemperatura) and the watch (Watch) do. If Bluetooth is turned off, it waits for it to come
// back on and resumes in the same recording. When the temperature drops below zero it says so with a separate silent
// notification (BelowZero); if battery saver, which stops GPS, turns on, with a notification that vibrates. Until a thermometer
// has been chosen it only lists the ones it hears (State.nearby) and does not record. At the first good position and at the end
// it fetches the weather of the area (Weather). Actions: START (default), STOP, CHOOSE with the address of the thermometer.
// Everything runs on the main thread: that is where Android delivers both Bluetooth advertisements and positions.
package it.marcopreti.termovago;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothManager;
import android.bluetooth.le.BluetoothLeScanner;
import android.bluetooth.le.ScanCallback;
import android.bluetooth.le.ScanFilter;
import android.bluetooth.le.ScanRecord;
import android.bluetooth.le.ScanResult;
import android.bluetooth.le.ScanSettings;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.graphics.drawable.Icon;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.location.LocationRequest;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.ParcelUuid;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

// MainActivity starts the service only after obtaining the permissions.
@SuppressLint("MissingPermission")
public class RecordingService extends Service {

    static final String START = "it.marcopreti.termovago.START";
    static final String STOP = "it.marcopreti.termovago.STOP";
    static final String CHOOSE = "it.marcopreti.termovago.CHOOSE";
    // Preference keys and folder name are kept in Italian because they are already saved on phones.
    static final String ADDRESS = "indirizzo";
    static final String MODEL = "modello";
    static final String FOLDER = "registrazioni";

    private static final String TAG = "Termovago";
    // Channel ids are kept in Italian because they are already saved on phones, with the user's settings for each channel.
    private static final String CHANNEL = "registrazione";
    private static final String CHANNEL_BELOW_ZERO = "sotto_zero";
    private static final String CHANNEL_BATTERY_SAVER = "risparmio";
    private static final int ID_NOTIFICATION = 1;
    private static final int ID_BELOW_ZERO = 2;
    private static final int ID_BATTERY_SAVER = 3;
    // Three short vibrations: they can be felt with the phone in a pocket, and are not mistaken for a call.
    private static final long[] VIBRATION = {0, 300, 200, 300, 200, 300};
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final long POSITION_EVERY_MS = 1000;

    // After 5 minutes this phone downgrades a continuous scan to the slow mode, and gaps of up to a minute and a half open
    // between one signal and the next ("ScanTimeoutMillis: 300000" in dumpsys bluetooth_manager, read on 16 December 2026; the
    // Android source said 10). Restarting the scan before then resets the count.
    private static final long RESTART_EVERY_MS = 4 * 60 * 1000;

    // How often to check whether the notification needs rewriting, and after how much silence it stops showing the temperature.
    private static final long NOTIFY_EVERY_MS = 5_000;
    static final long SILENCE_MS = 30_000;

    // Bluetooth service assigned to SwitchBot: its data hold the model and the battery level.
    private static final ParcelUuid SERVICE = ParcelUuid.fromString("0000fd3d-0000-1000-8000-00805f9b34fb");

    private static State state = new State();

    static State state() {
        return state;
    }

    // To be called after deleting a recording: the last one stays in memory even when stopped, and the main screen would go on
    // showing it.
    static void forget(String file) {
        if (!state.active && file.equals(state.file)) {
            state = new State();
        }
    }

    // Address and model of the thermometer chosen last time, kept from one start to the next.
    static SharedPreferences preferences(android.content.Context c) {
        return c.getSharedPreferences("termovago", MODE_PRIVATE);
    }

    // Name to show, for example "Outdoor Meter (EE:FF)", or null if no thermometer has been chosen. The name given in the
    // SwitchBot app is not broadcast: the end of the address tells apart two thermometers of the same model.
    static String thermometerName(android.content.Context c) {
        String address = preferences(c).getString(ADDRESS, null);
        if (address == null) {
            return null;
        }
        return preferences(c).getString(MODEL, c.getString(R.string.thermometer))
                + " (" + address.substring(address.length() - 5) + ")";
    }

    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private BluetoothLeScanner scanner;
    private final Sampler sampler = new Sampler();
    private final BelowZero belowZero = new BelowZero();
    private Recording recording;
    private Location position;
    private boolean startWeatherTaken;   // the start weather of this recording has already been taken
    private PowerManager.WakeLock wakeLock;
    private String shownInNotification;

    // The notification is rewritten only if something changes: every rewrite costs battery. The watch also receives the same lines
    // once a minute, so that it knows the phone is still recording.
    private final Runnable updateNotification = new Runnable() {
        @Override
        public void run() {
            if (!(notificationTitle() + notificationText()).equals(shownInNotification)) {
                getSystemService(NotificationManager.class).notify(ID_NOTIFICATION, notification());
            } else if (Watch.due()) {
                writeWatch();
            }
            mainHandler.postDelayed(this, NOTIFY_EVERY_MS);
        }
    };

    // Bluetooth can go off while recording: aeroplane mode, a tap in the quick settings, or Android restarting it by itself after
    // a fault. When it comes back on, listening starts again.
    private final BroadcastReceiver onBluetooth = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent intent) {
            int adapterState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR);
            if (adapterState == BluetoothAdapter.STATE_ON) {
                Log.i(TAG, "Bluetooth on: listening again");
                restartScan.run();
            } else if (adapterState == BluetoothAdapter.STATE_TURNING_OFF || adapterState == BluetoothAdapter.STATE_OFF) {
                mainHandler.removeCallbacks(restartScan);
                state.bluetoothOff = true;
            }
        }
    };

    // Battery saver can turn on by itself halfway through a trip, when the battery drops below a threshold: from then on, with
    // the screen off, GPS stops and that stretch can never be recovered. The user is told at once, with a vibration, and it is
    // written among the notes, so that the map explains why points are missing there. Only once for as long as it stays on.
    private boolean batterySaverAlerted;
    private final BroadcastReceiver onBatterySaver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent intent) {
            boolean stopsGps = batterySaverStopsGps(c);
            if (stopsGps && !batterySaverAlerted && recording != null) {
                Log.i(TAG, "battery saver turned on while recording");
                alertBatterySaver();
            }
            batterySaverAlerted = stopsGps;
        }
    };

    // True if battery saver is on and, as it is configured, stops GPS: Android does so as soon as the screen goes off, and no app
    // can prevent it (seen on a Samsung phone with Android 17).
    static boolean batterySaverStopsGps(Context c) {
        PowerManager power = c.getSystemService(PowerManager.class);
        return power.isPowerSaveMode() && power.getLocationPowerSaveMode() != PowerManager.LOCATION_MODE_NO_CHANGE;
    }

    private final Runnable restartScan = () -> {
        stopScan();
        startScan();
    };

    private final ScanCallback scanCallback = new ScanCallback() {
        @Override
        public void onScanResult(int type, ScanResult result) {
            onAdvertisement(result);
        }

        @Override
        public void onScanFailed(int code) {
            problem(getString(R.string.error_search, code));
        }
    };

    private final LocationListener gps = new LocationListener() {
        @Override
        public void onLocationChanged(Location newLocation) {
            position = newLocation;
            state.lat = newLocation.getLatitude();
            state.lon = newLocation.getLongitude();
            state.accuracy = newLocation.hasAccuracy() ? newLocation.getAccuracy() : null;
            state.lastPositionMs = newLocation.getElapsedRealtimeMillis();
            if (newLocation.hasSpeed()) {
                state.width.update(state.lastPositionMs, newLocation.getSpeed());
            }
            // The start weather is taken at the first good position: at start-up GPS often has no fix yet.
            if (recording != null && !startWeatherTaken
                    && Track.reliable(0, newLocation.hasAccuracy() ? newLocation.getAccuracy() : null)) {
                startWeatherTaken = true;
                takeWeather(Weather.START, newLocation);
            }
        }
    };

    // Writes the time and position of the weather and requests the values, off the main thread: without a connection they remain
    // to be requested, and the list of recordings completes them.
    private void takeWeather(String moment, Location where) {
        File csv = recording.file;
        Weather weather = new Weather(moment, OffsetDateTime.now(), where.getLatitude(), where.getLongitude());
        Weather.QUEUE.execute(() -> {
            try {
                Weather.append(csv, weather);
                Weather.complete(csv, Weather::download, java.time.Instant.now());
            } catch (IOException e) {
                Log.w(TAG, "weather of " + csv.getName(), e);
            }
        });
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null || intent.getAction() == null ? START : intent.getAction();
        switch (action) {
            case STOP:
                stopSelf();   // the real shutdown is in onDestroy, which covers every way of ending
                break;
            case CHOOSE:
                if (state.active) {
                    choose(intent.getStringExtra(ADDRESS));
                } else {
                    stopSelf();
                }
                break;
            default:
                startForeground(ID_NOTIFICATION, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                        | ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION);
                if (!state.active) {
                    start();
                }
        }
        // If Android kills the process there is no automatic restart: from the background, access to the position would be
        // denied.
        return START_NOT_STICKY;
    }

    private void start() {
        state = new State();
        state.active = true;
        // Without this, with the screen off the processor falls asleep between one signal and the next.
        wakeLock = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Termovago:recording");
        wakeLock.acquire();
        LocationManager locations = getSystemService(LocationManager.class);
        locations.requestLocationUpdates(LocationManager.GPS_PROVIDER,
                new LocationRequest.Builder(POSITION_EVERY_MS)
                        .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build(),
                getMainExecutor(), gps);
        String chosen = preferences(this).getString(ADDRESS, null);
        if (chosen != null) {
            openRecording(chosen);
        }
        // Only the system can send this broadcast: no need to open up to other apps.
        registerReceiver(onBluetooth, new IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED), RECEIVER_NOT_EXPORTED);
        // If already on at the start, the main screen says so, and the user is looking at it. The alert is only for when it turns
        // on later.
        batterySaverAlerted = batterySaverStopsGps(this);
        registerReceiver(onBatterySaver, new IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), RECEIVER_NOT_EXPORTED);
        startScan();
        mainHandler.postDelayed(updateNotification, NOTIFY_EVERY_MS);
    }

    // The user has tapped a thermometer in the list: from here on only that one is listened to, and recording begins.
    private void choose(String address) {
        if (address == null || state.chosen != null) {
            return;
        }
        preferences(this).edit().putString(ADDRESS, address).remove(MODEL).apply();
        openRecording(address);
        restartScan.run();
    }

    private void openRecording(String address) {
        state.chosen = address;
        // The app's folder in shared storage: it can be read from the PC with adb; uninstalling the app deletes it.
        File folder = getExternalFilesDir(FOLDER);
        try {
            recording = new Recording(folder, OffsetDateTime.now());
            state.file = recording.file.getName();
            Log.i(TAG, "recording " + address + " to " + recording.file);
        } catch (IOException e) {
            problem(getString(R.string.error_create, e.getMessage()));
        }
    }

    private void startScan() {
        BluetoothAdapter bluetooth = getSystemService(BluetoothManager.class).getAdapter();
        scanner = bluetooth == null ? null : bluetooth.getBluetoothLeScanner();
        state.bluetoothOff = scanner == null;
        if (scanner == null) {
            return;   // onBluetooth will start it again
        }
        // A filter is mandatory: without one, Android suspends the scan when the screen is off. The manufacturer data begin with
        // the address of the thermometer, so they are enough to ask for the chosen one only; while searching, the byte with a
        // zero mask means "any SwitchBot device".
        ScanFilter.Builder filter = new ScanFilter.Builder();
        if (state.chosen == null) {
            filter.setManufacturerData(Reading.MANUFACTURER, new byte[] {0}, new byte[] {0});
        } else {
            filter.setManufacturerData(Reading.MANUFACTURER, Reading.addressBytes(state.chosen));
        }
        ScanSettings mode = new ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build();
        scanner.startScan(List.of(filter.build()), mode, scanCallback);
        mainHandler.postDelayed(restartScan, RESTART_EVERY_MS);
    }

    private void stopScan() {
        mainHandler.removeCallbacks(restartScan);
        BluetoothAdapter bluetooth = getSystemService(BluetoothManager.class).getAdapter();
        if (scanner != null && bluetooth != null && bluetooth.isEnabled()) {
            scanner.stopScan(scanCallback);
        }
    }

    private void onAdvertisement(ScanResult result) {
        ScanRecord data = result.getScanRecord();
        if (!state.active || data == null) {
            return;
        }
        Reading reading = Reading.fromManufacturer(data.getManufacturerSpecificData(Reading.MANUFACTURER));
        if (reading == null) {
            return;
        }
        byte[] service = data.getServiceData(SERVICE);
        String model = Reading.model(service);
        if (state.chosen == null) {
            onNearby(reading, model, result.getRssi());
        } else if (state.chosen.equals(reading.address)) {
            // The model comes with the battery level, not in every signal: it is remembered the first time it is heard.
            if (model != null && !preferences(this).contains(MODEL)) {
                preferences(this).edit().putString(MODEL, model).apply();
            }
            onReading(reading, model == null ? null : Reading.battery(service), result.getRssi());
        }
    }

    // While searching: only devices recognised as thermometers at least once are listed.
    private void onNearby(Reading reading, String model, int signal) {
        State.Nearby nearby = state.nearby.get(reading.address);
        if (nearby == null) {
            if (model == null) {
                return;
            }
            nearby = new State.Nearby();
            nearby.model = model;
            state.nearby.put(reading.address, nearby);
        }
        nearby.reading = reading;
        nearby.signal = signal;
    }

    private void onReading(Reading reading, Integer battery, int signal) {
        long now = SystemClock.elapsedRealtime();
        state.lastSignalMs = now;
        state.reading = reading;
        state.signal = signal;
        if (battery != null) {
            state.battery = battery;
        }
        if (belowZero.shouldAlert(reading.tenths)) {
            alertBelowZero(reading);
        }
        if (recording == null || !sampler.shouldWrite(now, reading)) {
            return;
        }
        OffsetDateTime time = OffsetDateTime.now();
        Recording.Position where = currentPosition(now);
        state.track.append(time, reading.tenths, reading.humidity, where);
        try {
            recording.append(time, reading, state.battery, signal, where);
        } catch (IOException e) {
            problem(getString(R.string.error_write, e.getMessage()));
        }
    }

    // The last known position, with its age: whoever reads the data back decides whether it is too old.
    private Recording.Position currentPosition(long now) {
        Location p = position;
        if (p == null) {
            return null;
        }
        return new Recording.Position(p.getLatitude(), p.getLongitude(),
                p.hasAltitude() ? p.getAltitude() : null, p.hasAccuracy() ? p.getAccuracy() : null,
                p.hasSpeed() ? p.getSpeed() : null, (now - p.getElapsedRealtimeMillis()) / 1000.0);
    }

    private void problem(String text) {
        Log.w(TAG, text);
        state.error = text;
    }

    @Override
    public void onDestroy() {
        if (state.active) {
            state.active = false;
            mainHandler.removeCallbacks(updateNotification);
            unregisterReceiver(onBluetooth);
            unregisterReceiver(onBatterySaver);
            stopScan();
            getSystemService(LocationManager.class).removeUpdates(gps);
            wakeLock.release();
            if (recording != null) {
                if (position != null) {
                    takeWeather(Weather.END, position);   // with the last known position, even if old
                }
                try {
                    recording.close();
                } catch (IOException e) {
                    problem(getString(R.string.error_close, e.getMessage()));
                }
            }
            Log.i(TAG, "stopped; rows " + state.track.readings.size());
            WidgetTemperatura.write(this, null, null);
            Watch.write(this, false, "", "", Double.NaN);
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // The temperature, as long as it is recent; otherwise what is going on.
    private String notificationTitle() {
        return recent() ? Language.number("%.1f °C", state.reading.degrees()) : getString(R.string.notification);
    }

    private void writeWatch() {
        Watch.write(this, true, notificationTitle(), notificationText(), recent() ? state.reading.degrees() : Double.NaN);
    }

    private boolean recent() {
        return state.reading != null && !state.bluetoothOff
                && SystemClock.elapsedRealtime() - state.lastSignalMs <= SILENCE_MS;
    }

    private String notificationText() {
        if (state.bluetoothOff) {
            return getString(R.string.bluetooth_off);
        }
        if (state.reading == null) {
            return getString(state.chosen == null ? R.string.choose : R.string.listening);
        }
        if (SystemClock.elapsedRealtime() - state.lastSignalMs > SILENCE_MS) {
            return getString(R.string.silence);
        }
        return getString(R.string.notification_details, state.reading.humidity,
                FeelsLike.degrees(state.reading.degrees(), state.reading.humidity));
    }

    // A silent notification, by choice: neither sound nor vibration. It has its own channel, so in the Android settings it can be
    // turned off, or made to sound, without touching the permanent one. It stays, with the time, until it is tapped or dismissed.
    private void alertBelowZero(Reading reading) {
        NotificationManager notifications = getSystemService(NotificationManager.class);
        notifications.createNotificationChannel(new NotificationChannel(
                CHANNEL_BELOW_ZERO, getString(R.string.channel_below_zero), NotificationManager.IMPORTANCE_LOW));
        notifications.notify(ID_BELOW_ZERO, new Notification.Builder(this, CHANNEL_BELOW_ZERO)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(getColor(R.color.accent))
                .setContentTitle(getString(R.string.below_zero))
                .setContentText(getString(R.string.below_zero_text, reading.degrees(),
                        OffsetDateTime.now().format(TIME)))
                .setContentIntent(openApp())
                .setAutoCancel(true)
                .build());
    }

    // A notification without sound but with vibration, on its own channel: Android vibrates if the phone is in vibrate mode, not
    // if it is fully silent (AudioManager.RINGER_MODE_SILENT, "will not vibrate"). Tapping it opens the battery saver settings,
    // where it can be turned off. Along with it, a note is written automatically at the point where it happened.
    private void alertBatterySaver() {
        NotificationManager notifications = getSystemService(NotificationManager.class);
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_BATTERY_SAVER, getString(R.string.channel_battery_saver), NotificationManager.IMPORTANCE_DEFAULT);
        channel.setSound(null, null);
        channel.enableVibration(true);
        channel.setVibrationPattern(VIBRATION);
        notifications.createNotificationChannel(channel);
        notifications.notify(ID_BATTERY_SAVER, new Notification.Builder(this, CHANNEL_BATTERY_SAVER)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(getColor(R.color.accent))
                .setContentTitle(getString(R.string.battery_saver_on))
                .setContentText(getString(R.string.battery_saver_on_text, OffsetDateTime.now().format(TIME)))
                .setContentIntent(PendingIntent.getActivity(this, 2,
                        new Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS), PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true)
                .build());
        boolean withPlace = state.lat != null && Track.reliable(
                (SystemClock.elapsedRealtime() - state.lastPositionMs) / 1000.0, state.accuracy);
        try {
            new Note(OffsetDateTime.now(), withPlace ? state.lat : null, withPlace ? state.lon : null,
                    getString(R.string.note_battery_saver)).save(recording.file);
        } catch (IOException e) {
            problem(getString(R.string.error_battery_saver, e.getMessage()));
        }
    }

    private PendingIntent openApp() {
        return PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
    }

    // Permanent notification: tapping it opens the app, "Stop" ends the recording. Widget and watch show the same two lines.
    private Notification notification() {
        getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(
                CHANNEL, getString(R.string.channel), NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, RecordingService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        shownInNotification = notificationTitle() + notificationText();
        WidgetTemperatura.write(this, notificationTitle(), notificationText());
        writeWatch();
        return new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setColor(getColor(R.color.accent))
                .setContentTitle(notificationTitle())
                .setContentText(notificationText())
                .setOnlyAlertOnce(true)
                .setContentIntent(openApp())
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(
                        Icon.createWithResource(this, R.drawable.ic_notification), getString(R.string.stop), stop).build())
                .build();
    }
}
