// Sends the watch app (Wear OS, the :wear module) what the widget shows: whether recording is on, the same two lines as the
// permanent notification, and the temperature alone for the watch face, or NaN when it is not recent. It goes through Google's
// Data Layer, which hands it to the watch over Bluetooth or, when the two are apart but both online, through Google's servers.
// Never the position. Without a watch, or without Google Play services, nothing reaches anyone and no error is shown.
// Every message carries the time it was sent, and during a recording one leaves at least every minute even if nothing has changed:
// the watch takes the data as stale after 3 minutes of silence (PhoneState.STALE_MS), so it does not go on showing a recording
// after the phone has switched off or Android has closed the app without a goodbye.
// Path and names are the same as PhoneState in the watch app: change them together.
package it.marcopreti.termovago;

import android.content.Context;
import android.os.SystemClock;

import com.google.android.gms.wearable.DataMap;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.Wearable;

final class Watch {

    private static final String PATH = "/termovago/state";
    static final long KEEP_ALIVE_MS = 60_000;

    private static long lastSentMs = Long.MIN_VALUE / 2;

    private Watch() {
    }

    // title and text as in the notification; when recording stops, false with empty lines.
    static void write(Context c, boolean active, String title, String text, double degrees) {
        PutDataMapRequest request = PutDataMapRequest.create(PATH);
        DataMap data = request.getDataMap();
        data.putBoolean("active", active);
        data.putString("title", title);
        data.putString("text", text);
        data.putDouble("degrees", degrees);
        // The phone's clock: the watch takes the time from the phone.
        data.putLong("time", System.currentTimeMillis());
        lastSentMs = SystemClock.elapsedRealtime();
        // Urgent: otherwise Google may hold it back for up to half an hour, and the temperature would be old when it arrives.
        Wearable.getDataClient(c).putDataItem(request.asPutDataRequest().setUrgent());
    }

    // True when a minute has gone by since the last message.
    static boolean due() {
        return SystemClock.elapsedRealtime() - lastSentMs >= KEEP_ALIVE_MS;
    }
}
