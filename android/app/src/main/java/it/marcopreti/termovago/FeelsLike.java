// The feels-like temperature, calculated from temperature and humidity. It is Steadman's "apparent temperature" in the form
// published by the Australian weather service: what an adult walking in the shade feels. The wind is unknown and counts as zero:
// with wind it feels colder than this. It is not saved in the file but recalculated: if the formula changes, it changes for old
// recordings too.
// Pure Java, covered by FeelsLikeTest.
package it.marcopreti.termovago;

final class FeelsLike {

    private FeelsLike() {
    }

    // Feels-like degrees Celsius, from the temperature in degrees and the relative humidity as a percentage.
    static double degrees(double temperature, int humidity) {
        double vapour = humidity / 100.0 * 6.105 * Math.exp(17.27 * temperature / (237.7 + temperature));   // in hPa
        return temperature + 0.33 * vapour - 4.00;
    }
}
