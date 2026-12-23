// The Home screen widget: the current temperature and, below it, feels like and humidity, that is, the same two lines as the
// permanent notification. The recording service writes them every time the notification changes; when recording is stopped it
// says that nothing is being recorded. A tap opens the app. It has no periodic updates of its own: without a recording there is
// nothing to say.
// The class keeps its Italian name because Android ties widgets already placed on a home screen to it, and renaming it would make
// them disappear.
package it.marcopreti.termovago;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

public class WidgetTemperatura extends AppWidgetProvider {

    // Android calls this when the widget is added or the Home screen restarts.
    @Override
    public void onUpdate(Context c, AppWidgetManager manager, int[] widgetIds) {
        boolean active = RecordingService.state().active;
        write(c, active ? c.getString(R.string.notification) : null, null);
    }

    // Rewrites all the widgets placed: title and text as in the notification, or null when recording is stopped.
    static void write(Context c, String title, String text) {
        AppWidgetManager manager = AppWidgetManager.getInstance(c);
        int[] widgetIds = manager.getAppWidgetIds(new ComponentName(c, WidgetTemperatura.class));
        if (widgetIds.length == 0) {
            return;
        }
        RemoteViews view = new RemoteViews(c.getPackageName(), R.layout.widget_temperature);
        view.setTextViewText(R.id.widget_title, title != null ? title : c.getString(R.string.app_name));
        view.setTextViewText(R.id.widget_text, title != null ? (text != null ? text : "") : c.getString(R.string.widget_stopped));
        view.setOnClickPendingIntent(R.id.widget, PendingIntent.getActivity(c, 0, new Intent(c, MainActivity.class),
                PendingIntent.FLAG_IMMUTABLE));
        manager.updateAppWidget(widgetIds, view);
    }
}
