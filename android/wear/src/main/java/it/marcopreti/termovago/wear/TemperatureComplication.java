// The temperature as a piece of data for the watch face (a "complication"), short text only: "3.7°" while the phone is recording
// and the thermometer is heard, a dash otherwise, also when the phone has not been heard from for 3 minutes. A tap opens the
// screen of the watch app. No periodic updates: PhoneListener asks for one every time the phone sends something.
package it.marcopreti.termovago.wear;

import android.app.PendingIntent;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.wear.watchface.complications.data.ComplicationData;
import androidx.wear.watchface.complications.data.ComplicationType;
import androidx.wear.watchface.complications.data.PlainComplicationText;
import androidx.wear.watchface.complications.data.ShortTextComplicationData;
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceService;
import androidx.wear.watchface.complications.datasource.ComplicationDataTimeline;
import androidx.wear.watchface.complications.datasource.ComplicationRequest;
import androidx.wear.watchface.complications.datasource.TimeInterval;
import androidx.wear.watchface.complications.datasource.TimelineEntry;

import java.time.Instant;
import java.util.List;
import java.util.Locale;

public class TemperatureComplication extends ComplicationDataSourceService {

    @Override
    public void onComplicationRequest(@NonNull ComplicationRequest request, @NonNull ComplicationRequestListener listener) {
        PhoneState phone = PhoneState.read(this);
        try {
            if (phone.recording(System.currentTimeMillis())) {
                // The temperature until it goes stale, then the dash: the watch face switches by itself at the right moment.
                listener.onComplicationDataTimeline(new ComplicationDataTimeline(stale(),
                        List.of(new TimelineEntry(new TimeInterval(Instant.now(), Instant.ofEpochMilli(phone.staleFrom())),
                                current(phone)))));
            } else {
                listener.onComplicationData(phone.active ? stale() : dash(R.string.stopped));
            }
        } catch (android.os.RemoteException e) {
            // The watch face has gone away in the meantime: it will ask again.
        }
    }

    private ComplicationData current(PhoneState phone) {
        return Double.isNaN(phone.degrees)
                ? dash(R.string.waiting)
                : data(PhoneState.shortTemperature(phone.degrees, Locale.getDefault()),
                        getString(R.string.temperature_description, phone.degrees), true);
    }

    private ComplicationData stale() {
        return dash(R.string.stale);
    }

    private ComplicationData dash(int description) {
        return data(PhoneState.shortTemperature(Double.NaN, Locale.getDefault()), getString(description), true);
    }

    @Override
    public ComplicationData getPreviewData(@NonNull ComplicationType type) {
        return type == ComplicationType.SHORT_TEXT
                ? data(PhoneState.shortTemperature(3.7, Locale.getDefault()), getString(R.string.app_name), false)
                : null;
    }

    private ShortTextComplicationData data(String text, String description, boolean tap) {
        ShortTextComplicationData.Builder data = new ShortTextComplicationData.Builder(
                new PlainComplicationText.Builder(text).build(), new PlainComplicationText.Builder(description).build());
        if (tap) {
            data.setTapAction(PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                    PendingIntent.FLAG_IMMUTABLE));
        }
        return data.build();
    }
}
