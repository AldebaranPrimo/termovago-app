// Chart of the temperature over time, in the same colours as the map; at full screen also of the feels-like temperature and the
// humidity, with a purple line where a note was saved and in grey the first minutes, until the thermometer has settled to the
// outside air. Two uses: small on the main screen, with the last 30 minutes and no gestures; at full screen, with the whole
// recording, two fingers to zoom in on the time and one to scroll. The values always fit the visible part. TimeWindow decides
// what is visible, here it is drawn.
package it.marcopreti.termovago;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.time.ZoneOffset;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

@SuppressLint("ViewConstructor")   // only created from code
final class ChartView extends View {

    private static final long LAST_MS = 30 * 60_000;
    private static final DateTimeFormatter HOURS = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter SECONDS = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT);

    private final boolean fullScreen;
    private final TimeWindow window = new TimeWindow();
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint grid = new Paint();
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF area = new RectF();      // where the line goes, inside the margins of the captions
    private ScaleGestureDetector twoFingers;
    private GestureDetector oneFinger;
    private List<Track.TrackPoint> readings = List.of();
    private long settledMs = Long.MIN_VALUE;   // before this the thermometer was not yet showing the outside air: grey stretch
    private final Paint greyLine = new Paint(Paint.ANTI_ALIAS_FLAG);
    private List<Note> notes = List.of();
    private Quantity quantity = Quantity.TEMPERATURE;
    private final Paint mark = new Paint();

    ChartView(Context c, boolean fullScreen) {
        super(c);
        this.fullScreen = fullScreen;
        text.setColor(c.getColor(R.color.text_secondary));
        text.setTextSize(12 * getResources().getDisplayMetrics().scaledDensity);
        grid.setColor(c.getColor(R.color.grid));
        grid.setStrokeWidth(dp(1));
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(dp(fullScreen ? 3 : 4));
        line.setStrokeCap(Paint.Cap.ROUND);
        line.setStrokeJoin(Paint.Join.ROUND);
        greyLine.set(line);
        greyLine.setColor(ColorScale.SETTLING_GREY);
        dot.setColor(c.getColor(R.color.text));
        mark.setColor(Route.NOTE_PURPLE);
        mark.setStrokeWidth(dp(2));
        if (fullScreen) {
            prepareGestures(c);
        }
    }

    // The readings to draw. To be called again when more arrive: the track can be the same one, grown.
    void show(Track track) {
        readings = track.readings;
        settledMs = track.settledMs();
        if (!readings.isEmpty()) {
            long start = readings.get(0).ms;
            long end = readings.get(readings.size() - 1).ms;
            if (!fullScreen) {
                // The last reading is always on the right, above "now", even in the first minute.
                start = end - Math.max(TimeWindow.MIN_DURATION_MS, Math.min(LAST_MS, end - start));
            }
            window.extend(start, end);
        }
        invalidate();
    }

    // Changes what is shown, without touching the zoomed part of the time.
    void show(Quantity newQuantity) {
        quantity = newQuantity;
        invalidate();
    }

    void showNotes(List<Note> newNotes) {
        notes = newNotes;
        invalidate();
    }

    private double value(int i) {
        return quantity.value.applyAsDouble(readings.get(i));
    }

    private void prepareGestures(Context c) {
        twoFingers = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScale(ScaleGestureDetector d) {
                window.zoom(d.getScaleFactor(), instant(d.getFocusX()));
                invalidate();
                return true;
            }
        });
        twoFingers.setQuickScaleEnabled(false);
        oneFinger = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onDown(MotionEvent e) {
                return true;
            }

            @Override
            public boolean onScroll(MotionEvent first, MotionEvent e, float dx, float dy) {
                window.move(dx * window.duration() / area.width());
                invalidate();
                return true;
            }
        });
    }

    @SuppressLint("ClickableViewAccessibility")   // at full screen there is nothing to press, only to zoom
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (!fullScreen || readings.isEmpty()) {
            return super.onTouchEvent(e);
        }
        twoFingers.onTouchEvent(e);
        oneFinger.onTouchEvent(e);
        return true;
    }

    private double instant(float x) {
        return window.from() + (x - area.left) / area.width() * window.duration();
    }

    private float x(double ms) {
        return (float) (area.left + (ms - window.from()) / window.duration() * area.width());
    }

    @Override
    protected void onDraw(Canvas canvas) {
        if (readings.isEmpty()) {
            return;
        }
        // From the reading just before to the one just after the visible part, so that the line reaches the edges.
        int first = Math.max(0, indexOf(window.from()) - 1);
        int last = Math.min(readings.size() - 1, indexOf(window.to()));
        double low = Double.MAX_VALUE;
        double high = -Double.MAX_VALUE;
        for (int i = first; i <= last; i++) {
            low = Math.min(low, value(i));
            high = Math.max(high, value(i));
        }
        // Never less than the minimum span: without it, the sensor wavering by a tenth would look like a jump.
        double centre = (low + high) / 2;
        double half = Math.max(high - low, quantity.minSpan) / 2 * 1.1;
        low = centre - half;
        high = centre + half;

        float textHeight = text.getTextSize();
        area.set(0, dp(12), getWidth() - dp(16), getHeight() - dp(12) - textHeight * 1.6f);
        double step = TimeWindow.degreeStep(high - low, Math.max(2, (int) (area.height() / dp(fullScreen ? 36 : 24))));
        // Left margin as wide as the captions. At full screen it is fixed, otherwise when zooming the chart would shift sideways
        // every time they change.
        area.left = dp(12) + dp(6) + (fullScreen ? text.measureText("−88,8 °C")
                : Math.max(text.measureText(quantity.format(low, step)),
                        text.measureText(quantity.format(high, step))));
        if (area.width() <= 0 || area.height() <= 0) {
            return;
        }
        drawDegrees(canvas, low, high, step);
        if (fullScreen) {
            drawHours(canvas);
        } else {
            drawMinutes(canvas);
        }
        drawNotes(canvas);
        drawLine(canvas, first, last, low, high);
    }

    private void drawNotes(Canvas canvas) {
        for (Note n : notes) {
            if (n.ms() >= window.from() && n.ms() <= window.to()) {
                canvas.drawLine(x(n.ms()), area.top, x(n.ms()), area.bottom, mark);
            }
        }
    }

    private float y(double degrees, double low, double high) {
        return (float) (area.bottom - (degrees - low) / (high - low) * area.height());
    }

    private void drawDegrees(Canvas canvas, double low, double high, double step) {
        text.setTextAlign(Paint.Align.RIGHT);
        for (double g = Math.ceil(low / step) * step; g <= high; g += step) {
            float y = y(g, low, high);
            canvas.drawLine(area.left, y, area.right, y, grid);
            canvas.drawText(quantity.format(g, step), area.left - dp(6), y + text.getTextSize() * 0.35f, text);
        }
    }

    // Full screen: the actual time, at round intervals.
    private void drawHours(Canvas canvas) {
        ZoneOffset zone = readings.get(readings.size() - 1).time.getOffset();
        long step = TimeWindow.timeStep(window.duration(), Math.max(2, (int) (area.width() / dp(80))));
        DateTimeFormatter format = step < 60_000 ? SECONDS : HOURS;
        long offset = zone.getTotalSeconds() * 1000L;   // the round ticks are those of the clock, not of Greenwich
        text.setTextAlign(Paint.Align.CENTER);
        for (long t = (long) Math.ceil((window.from() + offset) / step) * step - offset; t <= window.to(); t += step) {
            canvas.drawLine(x(t), area.top, x(t), area.bottom, grid);
            String time = format.format(Instant.ofEpochMilli(t).atOffset(zone));
            // The last caption moves away from the edge, otherwise it would be cut off.
            canvas.drawText(time, Math.min(x(t), getWidth() - text.measureText(time) / 2), captions(), text);
        }
    }

    // Small chart: it is enough to know how long ago it starts.
    private void drawMinutes(Canvas canvas) {
        text.setTextAlign(Paint.Align.LEFT);
        canvas.drawText(getContext().getString(R.string.minutes_ago, Math.round(window.duration() / 60_000)),
                area.left, captions(), text);
        text.setTextAlign(Paint.Align.RIGHT);
        canvas.drawText(getContext().getString(R.string.now), area.right, captions(), text);
    }

    private float captions() {
        return area.bottom + text.getTextSize() * 1.5f;
    }

    private void drawLine(Canvas canvas, int first, int last, double low, double high) {
        // The colour follows the scale of the whole recording, as on the map: it does not change when zooming. Humidity has a
        // single colour: going from blue to red would suggest degrees.
        if (quantity.degrees) {
            ColorScale scale = ColorScale.forReadings(readings.subList(indexOf(settledMs), readings.size()), quantity.value);
            line.setShader(new LinearGradient(0, y(scale.min, low, high), 0, y(scale.max, low, high),
                    ColorScale.COLORS, ColorScale.STEPS, Shader.TileMode.CLAMP));
        } else {
            line.setShader(null);
            line.setColor(ColorScale.COLORS[0]);
        }
        Path path = new Path();
        long before = Long.MIN_VALUE / 2;
        for (int i = first; i <= last; i++) {
            Track.TrackPoint p = readings.get(i);
            float x = x(p.ms);
            float y = y(value(i), low, high);
            if (p.ms - before > Track.MAX_PAUSE_MS) {
                path.moveTo(x, y);
            }
            path.lineTo(x, y);
            before = p.ms;
        }
        // The stretch before settling, drawn over in grey up to the first good point so as to leave no gaps.
        Path grey = new Path();
        before = Long.MIN_VALUE / 2;
        for (int i = first; i <= last; i++) {
            Track.TrackPoint p = readings.get(i);
            float x = x(p.ms);
            float y = y(value(i), low, high);
            boolean joined = p.ms - before <= Track.MAX_PAUSE_MS;
            if (p.ms >= settledMs) {
                if (joined) {
                    grey.lineTo(x, y);
                }
                break;
            }
            if (!joined) {
                grey.moveTo(x, y);
            }
            grey.lineTo(x, y);
            before = p.ms;
        }
        canvas.save();
        canvas.clipRect(area.left - dp(2), 0, area.right + dp(8), area.bottom + dp(2));
        canvas.drawPath(path, line);
        canvas.drawPath(grey, greyLine);
        Track.TrackPoint end = readings.get(readings.size() - 1);
        if (end.ms <= window.to()) {
            canvas.drawCircle(x(end.ms), y(value(readings.size() - 1), low, high), dp(5), dot);
        }
        canvas.restore();
    }

    // Index of the first reading not earlier than the given instant (binary search: they are in time order).
    private int indexOf(double ms) {
        int from = 0;
        int to = readings.size();
        while (from < to) {
            int half = (from + to) / 2;
            if (readings.get(half).ms < ms) {
                from = half + 1;
            } else {
                to = half;
            }
        }
        return from;
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }
}
