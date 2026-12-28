// Receives from the phone, through Google's Data Layer, the state written by its recording service every time the permanent
// notification changes, at least once a minute while recording, and when it stops. It keeps it (PhoneState) and asks the system to redraw tile and watch face; the screen, if open, follows
// by itself. Android starts it only when something arrives, under the path declared in the manifest.
package it.marcopreti.termovago.wear;

import android.content.ComponentName;

import androidx.wear.tiles.TileService;
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester;

import com.google.android.gms.wearable.DataEvent;
import com.google.android.gms.wearable.DataEventBuffer;
import com.google.android.gms.wearable.DataMap;
import com.google.android.gms.wearable.DataMapItem;
import com.google.android.gms.wearable.WearableListenerService;

public class PhoneListener extends WearableListenerService {

    @Override
    public void onDataChanged(DataEventBuffer events) {
        for (DataEvent event : events) {
            if (event.getType() != DataEvent.TYPE_CHANGED
                    || !PhoneState.PATH.equals(event.getDataItem().getUri().getPath())) {
                continue;
            }
            DataMap data = DataMapItem.fromDataItem(event.getDataItem()).getDataMap();
            new PhoneState(data.getBoolean(PhoneState.ACTIVE), data.getString(PhoneState.TITLE, ""),
                    data.getString(PhoneState.TEXT, ""), data.getDouble(PhoneState.DEGREES, Double.NaN),
                    data.getLong(PhoneState.TIME, System.currentTimeMillis())).save(this);
            TileService.getUpdater(this).requestUpdate(TemperatureTile.class);
            ComplicationDataSourceUpdateRequester.create(this, new ComponentName(this, TemperatureComplication.class))
                    .requestUpdateAll();
        }
    }
}
