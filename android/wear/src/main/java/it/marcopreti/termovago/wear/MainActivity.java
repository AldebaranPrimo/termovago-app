// The screen of the watch app, opened from the list of apps, from the tile and from the watch face: the same lines as the tile,
// updated while it is open. Recording is started and stopped on the phone.
package it.marcopreti.termovago.wear;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.View;
import android.widget.TextView;

public class MainActivity extends Activity {

    private final SharedPreferences.OnSharedPreferenceChangeListener onChange = (preferences, key) -> show();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable showAgain = this::show;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(R.layout.activity_main);
    }

    @Override
    protected void onStart() {
        super.onStart();
        PhoneState.preferences(this).registerOnSharedPreferenceChangeListener(onChange);
        show();
    }

    @Override
    protected void onStop() {
        PhoneState.preferences(this).unregisterOnSharedPreferenceChangeListener(onChange);
        handler.removeCallbacks(showAgain);
        super.onStop();
    }

    private void show() {
        PhoneState phone = PhoneState.read(this);
        TextView title = findViewById(R.id.title);
        TextView text = findViewById(R.id.text);
        long now = System.currentTimeMillis();
        handler.removeCallbacks(showAgain);
        if (phone.recording(now)) {
            // If nothing more arrives, at the right moment it goes to "No news from the phone".
            handler.postDelayed(showAgain, phone.staleFrom() - now);
        }
        if (phone.active && !phone.recording(now)) {
            title.setText(R.string.stale);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            text.setText(R.string.stale_hint);
            text.setVisibility(View.VISIBLE);
        } else if (phone.active) {
            title.setText(phone.title);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, Double.isNaN(phone.degrees) ? 16 : 36);
            text.setText(phone.text);
            text.setVisibility(phone.text.isEmpty() ? View.GONE : View.VISIBLE);
        } else {
            title.setText(R.string.stopped);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
            text.setText(R.string.start_on_phone);
            text.setVisibility(View.VISIBLE);
        }
    }
}
