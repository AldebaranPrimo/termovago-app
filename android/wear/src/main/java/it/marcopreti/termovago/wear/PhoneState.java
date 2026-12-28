// What the phone has sent last, kept on the watch so that tile, watch face and screen can show it even after a restart: whether
// the phone is recording, the same two lines as its permanent notification, and the temperature alone, or NaN when it is not
// recent, with the time the phone sent it. The phone writes it in Google's Data Layer under PATH (Watch.java in the phone app, with
// the same names): change them together. During a recording the phone sends something at least every minute; after STALE_MS of
// silence the data is stale (the phone has switched off, Android has closed the app, the two are apart without a network) and
// the watch says so instead of showing an old temperature as current.
package it.marcopreti.termovago.wear;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Locale;

final class PhoneState {

    static final String PATH = "/termovago/state";
    static final String ACTIVE = "active";
    static final String TITLE = "title";
    static final String TEXT = "text";
    static final String DEGREES = "degrees";
    static final String TIME = "time";

    static final long STALE_MS = 3 * 60_000;

    final boolean active;
    final String title;
    final String text;
    final double degrees;
    final long time;   // when the phone sent it, milliseconds since 1970

    PhoneState(boolean active, String title, String text, double degrees, long time) {
        this.active = active;
        this.title = title;
        this.text = text;
        this.degrees = degrees;
        this.time = time;
    }

    // From this moment a recording that has not been heard from again is stale.
    long staleFrom() {
        return time + STALE_MS;
    }

    // Recording, and heard from recently enough to show its lines as current.
    boolean recording(long now) {
        return active && now < staleFrom();
    }

    static SharedPreferences preferences(Context c) {
        return c.getSharedPreferences("phone", Context.MODE_PRIVATE);
    }

    // Until the phone has sent anything, the watch says that nothing is being recorded.
    static PhoneState read(Context c) {
        SharedPreferences p = preferences(c);
        return new PhoneState(p.getBoolean(ACTIVE, false), p.getString(TITLE, ""), p.getString(TEXT, ""),
                Double.longBitsToDouble(p.getLong(DEGREES, Double.doubleToLongBits(Double.NaN))), p.getLong(TIME, 0));
    }

    void save(Context c) {
        preferences(c).edit().putBoolean(ACTIVE, active).putString(TITLE, title).putString(TEXT, text)
                .putLong(DEGREES, Double.doubleToLongBits(degrees)).putLong(TIME, time).apply();
    }

    // For the watch face, where there is room for a few characters: "3.7°", "3,7°" in Italy, or a dash when there is nothing to
    // show. The number follows the watch's conventions, as the phone does with its own.
    static String shortTemperature(double degrees, Locale country) {
        return Double.isNaN(degrees) ? "--" : String.format(country, "%.1f°", degrees);
    }
}
