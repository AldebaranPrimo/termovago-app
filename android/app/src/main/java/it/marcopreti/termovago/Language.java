// How numbers and dates are written on the screens. Numbers follow the phone's conventions, as Android already does in the
// sentences of strings.xml: 7,5 in Italy, 7.5 in the United Kingdom. The names of days and months follow instead the language the
// app is shown in, which on a German phone is English: otherwise "Dezember" would appear in the middle of an English sentence.
// Recording files do not go through here: they have a single format (Recording).
package it.marcopreti.termovago;

import android.content.Context;

import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class Language {

    private Language() {
    }

    // A number or a sentence with numbers in it, for example number("%.1f °C", 7.5).
    static String number(String format, Object... values) {
        return String.format(Locale.getDefault(), format, values);
    }

    // A date format with names in the language of the app, for example "EEEE d MMMM yyyy".
    static DateTimeFormatter date(Context c, String format) {
        return DateTimeFormatter.ofPattern(format, Locale.forLanguageTag(c.getString(R.string.language)));
    }
}