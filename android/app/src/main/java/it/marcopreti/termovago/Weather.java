// The weather in the area at the start and at the end of a recording, to make better sense of the measured temperature: in the
// sun the thermometer reads higher, in the wind it feels colder. It comes from Open-Meteo (https://open-meteo.com), free and
// without a key for non-commercial use. Only the position rounded to about one kilometre is sent: the weather model has cells of
// a few kilometres, so nothing is lost, and the exact route stays on the phone. The two lines are kept in a file next to the CSV,
// which stays raw data; the format is in docs/data-format.md. Moment and position are written at once; the values are requested
// from the service, and without a connection they stay empty and are requested again later with the same request, which also
// works for a quarter of an hour in the past. Pure Java, covered by WeatherTest.
package it.marcopreti.termovago;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Weather {

    // Kept in Italian because they are already in saved and exported files.
    static final String START = "inizio";
    static final String END = "fine";

    // The quantities requested, with the service's name and the name of the column in the file, in the same order. The column
    // names are kept in Italian because they are already in saved and exported files.
    static final String[] VARIABLES = {"temperature_2m", "apparent_temperature", "relative_humidity_2m", "cloud_cover",
            "weather_code", "precipitation", "wind_speed_10m", "wind_gusts_10m", "shortwave_radiation", "direct_radiation",
            "is_day"};
    private static final String[] COLUMNS = {"temperatura_c", "percepita_c", "umidita_pct", "nuvole_pct", "codice_wmo",
            "pioggia_mm", "vento_kmh", "raffiche_kmh", "sole_wm2", "sole_diretto_wm2", "giorno"};
    static final int TEMPERATURE = 0, FEELS_LIKE = 1, HUMIDITY = 2, CLOUDS = 3, CODE = 4, RAIN = 5, WIND = 6, GUSTS = 7,
            SUN = 8;

    static final String HEADER = "momento\tora\tlat\tlon\tora_dato\tquota_m\t" + String.join("\t", COLUMNS);

    // The service gives quarter-hours up to 92 days back (tried on 22 December 2026); we stay a little below that.
    static final Duration RECOVERABLE = Duration.ofDays(90);
    private static final int TIMEOUT_MS = 10_000;
    private static final String SERVICE = "https://api.open-meteo.com/v1/forecast";
    private static final DateTimeFormatter QUARTER_HOUR = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm", Locale.ROOT);

    // A single queue for requests and writes: the start and the end of the same recording never overlap.
    static final ExecutorService QUEUE = Executors.newSingleThreadExecutor();

    final String moment;       // START or END
    final OffsetDateTime time;   // when the weather was taken, with the phone's time zone
    final double lat;           // already rounded
    final double lon;
    Long dataTime;               // start of the quarter-hour the values refer to, in UTC seconds; null if not downloaded yet
    String altitude;               // metres above sea level of the point, from the service
    final String[] values = new String[VARIABLES.length];   // as the service gives them, without conversions; null if missing

    Weather(String moment, OffsetDateTime time, double lat, double lon) {
        this.moment = moment;
        this.time = time;
        this.lat = round(lat);
        this.lon = round(lon);
    }

    // Two decimals of a degree: about one kilometre.
    static double round(double degrees) {
        return Math.round(degrees * 100) / 100.0;
    }

    // The weather file of a recording; it may not exist. The suffix is kept in Italian because it is already in saved files.
    static File file(File csv) {
        return new File(csv.getParentFile(), csv.getName().replace(".csv", "_meteo.txt"));
    }

    boolean downloaded() {
        return dataTime != null;
    }

    // True if the values are missing and the service can still give them.
    boolean needsCompleting(Instant now) {
        return !downloaded() && Duration.between(time.toInstant(), now).compareTo(RECOVERABLE) < 0;
    }

    // The request for the quarter-hour that contains the moment, in UTC: the same one live and days later.
    String address() {
        String quarter = QUARTER_HOUR.format(quarterHour(time));
        return String.format(Locale.ROOT, "%s?latitude=%.2f&longitude=%.2f&minutely_15=%s&start_minutely_15=%s"
                + "&end_minutely_15=%s&timeformat=unixtime", SERVICE, lat, lon, String.join(",", VARIABLES), quarter, quarter);
    }

    static OffsetDateTime quarterHour(OffsetDateTime time) {
        OffsetDateTime utc = time.withOffsetSameInstant(ZoneOffset.UTC).truncatedTo(ChronoUnit.MINUTES);
        return utc.withMinute(utc.getMinute() / 15 * 15);
    }

    // Fills in the values from the service's response. IllegalArgumentException if it is an error or does not have the expected
    // shape: the line is still to be completed.
    void readResponse(String json) {
        Matcher error = Pattern.compile("\"reason\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        if (error.find()) {
            throw new IllegalArgumentException(error.group(1));
        }
        int block = json.indexOf("\"minutely_15\"");
        if (block < 0) {
            throw new IllegalArgumentException("response without minutely_15");
        }
        String data = json.substring(block);
        String timeText = first(data, "time");
        if (timeText == null) {
            throw new IllegalArgumentException("response without a time");
        }
        String[] readValues = new String[VARIABLES.length];
        for (int i = 0; i < VARIABLES.length; i++) {
            readValues[i] = first(data, VARIABLES[i]);
        }
        Matcher altitude = Pattern.compile("\"elevation\"\\s*:\\s*(-?[0-9.]+)").matcher(json);
        this.altitude = altitude.find() ? altitude.group(1) : null;
        System.arraycopy(readValues, 0, values, 0, values.length);
        dataTime = Long.valueOf(timeText);
    }

    // The first value of the list "name":[…]; null if it is missing or is null.
    private static String first(String data, String name) {
        Matcher m = Pattern.compile("\"" + name + "\"\\s*:\\s*\\[\\s*([^,\\]\\s]+)").matcher(data);
        if (!m.find() || m.group(1).equals("null")) {
            return null;
        }
        return m.group(1);
    }

    // ---- File ----

    // The weather lines of a recording; none if the file does not exist. Unreadable lines are skipped.
    static List<Weather> read(File csv) throws IOException {
        synchronized (Weather.class) {
            List<Weather> lines = new ArrayList<>();
            File f = file(csv);
            if (!f.exists()) {
                return lines;
            }
            for (String line : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
                String[] c = line.split("\t", -1);
                if (c.length != 6 + VARIABLES.length || c[0].equals("momento")) {
                    continue;
                }
                try {
                    Weather m = new Weather(c[0], OffsetDateTime.parse(c[1]), Double.parseDouble(c[2]), Double.parseDouble(c[3]));
                    m.dataTime = c[4].isEmpty() ? null : Long.valueOf(c[4]);
                    m.altitude = emptyToNull(c[5]);
                    for (int i = 0; i < VARIABLES.length; i++) {
                        m.values[i] = emptyToNull(c[6 + i]);
                    }
                    lines.add(m);
                } catch (RuntimeException e) {
                    // Unreadable number or date: the line is skipped, as in the notes.
                }
            }
            return lines;
        }
    }

    // Adds the line of a moment, if it is not there yet: START is taken only once, even if GPS gets its fix again.
    static void append(File csv, Weather added) throws IOException {
        synchronized (Weather.class) {
            List<Weather> lines = read(csv);
            for (Weather m : lines) {
                if (m.moment.equals(added.moment)) {
                    return;
                }
            }
            lines.add(added);
            write(csv, lines);
        }
    }

    // Requests the missing values of a recording from the service and writes them. The network is used outside the lock on the
    // file, so whoever adds a line in the meantime does not wait. Returns how many lines it completed; a failed request leaves
    // the line as it was.
    static int complete(File csv, Function<String, String> connection, Instant now) throws IOException {
        List<Weather> missing = new ArrayList<>();
        for (Weather m : read(csv)) {
            if (m.needsCompleting(now)) {
                missing.add(m);
            }
        }
        List<Weather> completed = new ArrayList<>();
        for (Weather m : missing) {
            try {
                m.readResponse(connection.apply(m.address()));
                completed.add(m);
            } catch (UncheckedIOException | IllegalArgumentException e) {
                // No connection or an error response: it is tried again next time.
            }
        }
        if (completed.isEmpty()) {
            return 0;
        }
        synchronized (Weather.class) {
            List<Weather> lines = read(csv);
            for (int i = 0; i < lines.size(); i++) {
                for (Weather c : completed) {
                    if (lines.get(i).moment.equals(c.moment) && !lines.get(i).downloaded()) {
                        lines.set(i, c);
                    }
                }
            }
            write(csv, lines);
        }
        return completed.size();
    }

    // Completes the weather of all the recordings in the folder that still need it.
    static void completeAll(File folder, Function<String, String> connection, Instant now) {
        File[] csv = folder.listFiles((d, name) -> name.endsWith(".csv"));
        if (csv == null) {
            return;
        }
        for (File f : csv) {
            if (file(f).exists()) {
                try {
                    complete(f, connection, now);
                } catch (IOException e) {
                    // A file that cannot be read does not stop the others.
                }
            }
        }
    }

    // Prepares the weather lines of a trip made before the app recorded the weather, from the first and the last reliable
    // position; complete() then requests the values. Does nothing if the weather is already there or if no reading has a
    // position.
    static void prepare(File csv) throws IOException {
        if (file(csv).exists()) {
            return;
        }
        List<Track.TrackPoint> points = Track.read(csv).points;
        if (points.isEmpty()) {
            return;
        }
        Track.TrackPoint first = points.get(0);
        Track.TrackPoint last = points.get(points.size() - 1);
        append(csv, new Weather(START, first.time, first.lat, first.lon));
        append(csv, new Weather(END, last.time, last.lat, last.lon));
    }

    // The text of the file. Without the area, for a published trip, position and altitude stay empty.
    static String text(List<Weather> lines, boolean withArea) {
        StringBuilder text = new StringBuilder(HEADER).append('\n');
        for (Weather m : lines) {
            text.append(m.moment).append('\t').append(Recording.TIME.format(m.time)).append('\t')
                    .append(withArea ? String.format(Locale.ROOT, "%.2f\t%.2f", m.lat, m.lon) : "\t").append('\t')
                    .append(m.dataTime == null ? "" : m.dataTime).append('\t').append(withArea ? nullToEmpty(m.altitude) : "");
            for (String v : m.values) {
                text.append('\t').append(nullToEmpty(v));
            }
            text.append('\n');
        }
        return text.toString();
    }

    // Rewrites the whole file by way of a copy: if it stops halfway, the previous one remains.
    private static void write(File csv, List<Weather> lines) throws IOException {
        String text = text(lines, true);
        File f = file(csv);
        File copy = new File(f.getParentFile(), f.getName() + ".nuovo");
        Files.write(copy.toPath(), text.getBytes(StandardCharsets.UTF_8));
        Files.move(copy.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private static String emptyToNull(String s) {
        return s.isEmpty() ? null : s;
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    // ---- Network ----

    // Downloads the text of a response, error responses included: Open-Meteo explains the reason in the body.
    // UncheckedIOException if the network does not answer within TIMEOUT_MS.
    static String download(String address) {
        try {
            HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setConnectTimeout(TIMEOUT_MS);
            connection.setReadTimeout(TIMEOUT_MS);
            try {
                int result = connection.getResponseCode();
                InputStream body = result < 400 ? connection.getInputStream() : connection.getErrorStream();
                if (body == null) {
                    throw new IOException("empty response, code " + result);
                }
                try (InputStream input = body) {
                    ByteArrayOutputStream received = new ByteArrayOutputStream();
                    input.transferTo(received);
                    return received.toString(StandardCharsets.UTF_8.name());
                }
            } finally {
                connection.disconnect();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    // ---- How it is shown ----

    // Gives a phrase of strings.xml in the language of the app, with the values in place: in the app it is Context.getString.
    interface Texts {
        String get(int phrase, Object... values);
    }

    // A line for the screen, for example "Start 14:02 · 9.3 °C, feels like 7.2 °C · partly cloudy (clouds 69%) · sun 233 W/m² ·
    // wind 9 km/h, gusts 14 km/h". Hours and minutes are the phone's at the time of the recording.
    String line(Texts texts) {
        List<String> parts = new ArrayList<>();
        parts.add(texts.get(moment.equals(START) ? R.string.weather_start : R.string.weather_end,
                String.format(Locale.ROOT, "%02d:%02d", time.getHour(), time.getMinute())));
        if (!downloaded()) {
            parts.add(texts.get(R.string.weather_missing));
            return String.join(" · ", parts);
        }
        if (values[TEMPERATURE] != null) {
            parts.add(values[FEELS_LIKE] == null ? texts.get(R.string.weather_degrees, number(TEMPERATURE))
                    : texts.get(R.string.weather_degrees_feels_like, number(TEMPERATURE), number(FEELS_LIKE)));
        }
        if (values[CODE] != null) {
            int code = (int) number(CODE);
            String sky = texts.get(sky(code), code);
            parts.add(values[CLOUDS] == null ? sky : texts.get(R.string.weather_clouds, sky, number(CLOUDS)));
        }
        if (values[RAIN] != null && number(RAIN) > 0) {
            parts.add(texts.get(R.string.weather_rain, number(RAIN)));
        }
        if (values[SUN] != null) {
            parts.add(texts.get(R.string.weather_sun, number(SUN)));
        }
        if (values[WIND] != null) {
            parts.add(values[GUSTS] == null ? texts.get(R.string.weather_wind, number(WIND))
                    : texts.get(R.string.weather_wind_gusts, number(WIND), number(GUSTS)));
        }
        return String.join(" · ", parts);
    }

    private double number(int which) {
        return Double.parseDouble(values[which]);
    }

    // The phrase that describes the sky, from the weather codes of the World Meteorological Organization (WMO) that Open-Meteo
    // uses (table in https://open-meteo.com/en/docs, "WMO Weather interpretation codes"). The same as in pagina/src/rules.js.
    static int sky(int code) {
        switch (code) {
            case 0: return R.string.sky_clear;
            case 1: return R.string.sky_mainly_clear;
            case 2: return R.string.sky_partly_cloudy;
            case 3: return R.string.sky_overcast;
            case 45: case 48: return R.string.sky_fog;
            case 51: case 53: case 55: return R.string.sky_drizzle;
            case 56: case 57: return R.string.sky_freezing_drizzle;
            case 61: case 63: case 65: return R.string.sky_rain;
            case 66: case 67: return R.string.sky_freezing_rain;
            case 71: case 73: case 75: case 77: return R.string.sky_snow;
            case 80: case 81: case 82: return R.string.sky_showers;
            case 85: case 86: return R.string.sky_snow_showers;
            case 95: return R.string.sky_thunderstorm;
            case 96: case 99: return R.string.sky_thunderstorm_hail;
            default: return R.string.sky_other;
        }
    }
}