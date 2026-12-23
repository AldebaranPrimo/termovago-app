// What the full-screen chart can show: temperature, humidity or feels-like temperature. Each entry knows how to get its own value
// from a reading, how to write it and the minimum height of the chart, so that a small oscillation of the sensor does not look
// like a jump.
package it.marcopreti.termovago;

import java.util.function.ToDoubleFunction;

enum Quantity {

    TEMPERATURE(R.string.temperature, " °C", ColorScale.MIN_SPAN, true, p -> p.tenths / 10.0),
    FEELS_LIKE(R.string.feels_like, " °C", ColorScale.MIN_SPAN, true, p -> FeelsLike.degrees(p.tenths / 10.0, p.humidity)),
    HUMIDITY(R.string.humidity, "%", 20, false, p -> p.humidity);

    final int name;             // text of the button that selects it
    final double minSpan;
    final boolean degrees;      // only degrees have the colours from blue to red
    final ToDoubleFunction<Track.TrackPoint> value;
    private final String unit;

    Quantity(int name, String unit, double minSpan, boolean degrees, ToDoubleFunction<Track.TrackPoint> value) {
        this.name = name;
        this.unit = unit;
        this.minSpan = minSpan;
        this.degrees = degrees;
        this.value = value;
    }

    // A tick on the chart: with the decimal only if the step between ticks is smaller than one.
    String format(double v, double step) {
        return Language.number(step < 1 ? "%.1f" : "%.0f", v) + unit;
    }
}
