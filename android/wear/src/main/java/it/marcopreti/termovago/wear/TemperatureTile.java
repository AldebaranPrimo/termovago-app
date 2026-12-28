// The tile: the name of the app, then the same two lines as the permanent notification on the phone (the temperature, large, and
// feels like with humidity below it), "Not recording" when the phone is not recording, "No news from the phone" when it has not
// been heard from for 3 minutes (PhoneState.STALE_MS). A tap opens the screen of the watch app. It has no periodic updates:
// PhoneListener asks for one every time the phone sends something.
package it.marcopreti.termovago.wear;

import static androidx.wear.protolayout.DimensionBuilders.dp;
import static androidx.wear.protolayout.DimensionBuilders.expand;
import static androidx.wear.protolayout.DimensionBuilders.sp;

import androidx.annotation.NonNull;
import androidx.concurrent.futures.CallbackToFutureAdapter;
import androidx.wear.protolayout.ActionBuilders;
import androidx.wear.protolayout.ColorBuilders;
import androidx.wear.protolayout.LayoutElementBuilders;
import androidx.wear.protolayout.ModifiersBuilders;
import androidx.wear.protolayout.ResourceBuilders;
import androidx.wear.protolayout.TimelineBuilders;
import androidx.wear.tiles.RequestBuilders;
import androidx.wear.tiles.TileBuilders;
import androidx.wear.tiles.TileService;

import com.google.common.util.concurrent.ListenableFuture;

public class TemperatureTile extends TileService {

    // The tile has no images: its resources never change.
    private static final String RESOURCES = "1";

    // From the dark theme of the phone app (values-night/colors.xml): watches are always dark.
    private static final int TEXT = 0xFFE8EDF2;
    private static final int TEXT_SECONDARY = 0xFF9AA6B2;
    private static final int ACCENT = 0xFFFFC93C;

    @NonNull
    @Override
    protected ListenableFuture<TileBuilders.Tile> onTileRequest(@NonNull RequestBuilders.TileRequest request) {
        PhoneState phone = PhoneState.read(this);
        // On a round screen the corners are cut off: the side margins keep the longer lines inside the circle.
        float margin = request.getDeviceConfiguration().getScreenWidthDp() * 0.12f;
        TimelineBuilders.Timeline.Builder timeline = new TimelineBuilders.Timeline.Builder();
        if (phone.recording(System.currentTimeMillis())) {
            // The lines of the phone until they go stale, then "No news from the phone": the system switches by itself, at the
            // right moment, without waking the app. The second entry has no validity, so it is the fallback shown when no other
            // entry is valid; an interval with only a start would count as ending at 0, never valid.
            timeline.addTimelineEntry(entry(layout(phone, false, margin),
                    new TimelineBuilders.TimeInterval.Builder().setEndMillis(phone.staleFrom()).build()));
            timeline.addTimelineEntry(entry(layout(phone, true, margin), null));
        } else {
            timeline.addTimelineEntry(entry(layout(phone, phone.active, margin), null));
        }
        return done(new TileBuilders.Tile.Builder()
                .setResourcesVersion(RESOURCES)
                .setTileTimeline(timeline.build())
                .build());
    }

    private static TimelineBuilders.TimelineEntry entry(LayoutElementBuilders.LayoutElement layout,
            TimelineBuilders.TimeInterval validity) {
        TimelineBuilders.TimelineEntry.Builder entry = new TimelineBuilders.TimelineEntry.Builder()
                .setLayout(LayoutElementBuilders.Layout.fromLayoutElement(layout));
        if (validity != null) {
            entry.setValidity(validity);
        }
        return entry.build();
    }

    // stale: recording, but the phone has not been heard from for too long.
    private LayoutElementBuilders.LayoutElement layout(PhoneState phone, boolean stale, float margin) {
        LayoutElementBuilders.Column.Builder column = new LayoutElementBuilders.Column.Builder()
                .setWidth(expand())
                .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
                .addContent(text(getString(R.string.app_name), 14, ACCENT, false, 1));
        if (stale) {
            column.addContent(text(getString(R.string.stale), 16, TEXT, true, 2));
            column.addContent(text(getString(R.string.stale_hint), 14, TEXT_SECONDARY, false, 3));
        } else if (phone.active) {
            // The temperature is short and goes large; while waiting for it the title is a sentence, and goes smaller.
            column.addContent(text(phone.title, Double.isNaN(phone.degrees) ? 16 : 36, TEXT, true, 3));
            if (!phone.text.isEmpty()) {
                column.addContent(text(phone.text, 14, TEXT_SECONDARY, false, 3));
            }
        } else {
            column.addContent(text(getString(R.string.stopped), 16, TEXT, true, 2));
        }
        return new LayoutElementBuilders.Box.Builder()
                .setWidth(expand())
                .setHeight(expand())
                .setModifiers(new ModifiersBuilders.Modifiers.Builder()
                        .setPadding(new ModifiersBuilders.Padding.Builder().setStart(dp(margin)).setEnd(dp(margin)).build())
                        .setClickable(new ModifiersBuilders.Clickable.Builder()
                                .setId("open")
                                .setOnClick(new ActionBuilders.LaunchAction.Builder()
                                        .setAndroidActivity(new ActionBuilders.AndroidActivity.Builder()
                                                .setPackageName(getPackageName())
                                                .setClassName(MainActivity.class.getName())
                                                .build())
                                        .build())
                                .build())
                        .build())
                .addContent(column.build())
                .build();
    }

    @NonNull
    @Override
    protected ListenableFuture<ResourceBuilders.Resources> onTileResourcesRequest(
            @NonNull RequestBuilders.ResourcesRequest request) {
        return done(new ResourceBuilders.Resources.Builder().setVersion(RESOURCES).build());
    }

    private static LayoutElementBuilders.Text text(String text, float size, int colour, boolean bold, int lines) {
        return new LayoutElementBuilders.Text.Builder()
                .setText(text)
                .setMaxLines(lines)
                .setMultilineAlignment(LayoutElementBuilders.TEXT_ALIGN_CENTER)
                .setOverflow(LayoutElementBuilders.TEXT_OVERFLOW_ELLIPSIZE)
                .setFontStyle(new LayoutElementBuilders.FontStyle.Builder()
                        .setSize(sp(size))
                        .setWeight(bold ? LayoutElementBuilders.FONT_WEIGHT_BOLD : LayoutElementBuilders.FONT_WEIGHT_NORMAL)
                        .setColor(ColorBuilders.argb(colour))
                        .build())
                .build();
    }

    // Android wants the answer as a future; here it is ready at once.
    private static <T> ListenableFuture<T> done(T value) {
        return CallbackToFutureAdapter.getFuture(completer -> completer.set(value));
    }
}
