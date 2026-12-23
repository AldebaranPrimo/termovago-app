// Tests of the weather at the start and at the end: the right request, reading a real Open-Meteo response, the file that is saved
// and read back, completing it later when there is no connection, and the line that is shown.
package it.marcopreti.termovago;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

public class WeatherTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private static final OffsetDateTime TIME = OffsetDateTime.parse("2026-12-15T18:07:41.250+01:00");

    // Real response of 22 December 2026, for a point in Venice at 17:00 UTC on 15 December.
    private static final String RESPONSE = "{\"latitude\":45.436157,\"longitude\":12.332276,\"generationtime_ms\":0.2,"
            + "\"utc_offset_seconds\":0,\"timezone\":\"GMT\",\"timezone_abbreviation\":\"GMT\",\"elevation\":14.0,"
            + "\"minutely_15_units\":{\"time\":\"unixtime\",\"temperature_2m\":\"°C\"},"
            + "\"minutely_15\":{\"time\":[1797354000],\"temperature_2m\":[5.7],\"apparent_temperature\":[3.8],"
            + "\"relative_humidity_2m\":[90],\"cloud_cover\":[13],\"weather_code\":[1],\"precipitation\":[0.00],"
            + "\"wind_speed_10m\":[3.4],\"wind_gusts_10m\":[5.4],\"shortwave_radiation\":[0.0],\"direct_radiation\":[0.0],"
            + "\"is_day\":[0]}}";

    @Test
    public void theRequestRoundsAndAsksForTheQuarterHour() {
        Weather m = new Weather(Weather.START, TIME, 45.437891, 12.334567);
        String address = m.address();
        assertTrue(address, address.startsWith("https://api.open-meteo.com/v1/forecast?latitude=45.44&longitude=12.33&"));
        // 18:07 in Italy is 17:07 UTC: the quarter-hour is the 17:00 one.
        assertTrue(address, address.contains("start_minutely_15=2026-12-15T17:00&end_minutely_15=2026-12-15T17:00"));
        assertTrue(address, address.contains("shortwave_radiation"));
        assertFalse(address, address.contains("45.4378"));
    }

    @Test
    public void readsARealResponse() {
        Weather m = new Weather(Weather.START, TIME, 45.44, 12.33);
        m.readResponse(RESPONSE);
        assertEquals(Long.valueOf(1797354000L), m.dataTime);
        assertEquals("14.0", m.altitude);
        assertEquals("5.7", m.values[Weather.TEMPERATURE]);
        assertEquals("1", m.values[Weather.CODE]);
        assertEquals("0", m.values[Weather.VARIABLES.length - 1]);
    }

    @Test
    public void anErrorResponseLeavesTheLineToComplete() {
        Weather m = new Weather(Weather.START, TIME, 45.44, 12.33);
        assertThrows(IllegalArgumentException.class, () -> m.readResponse(
                "{\"reason\":\"Parameter 'start_minutely_15' is out of allowed range\",\"error\":true}"));
        assertThrows(IllegalArgumentException.class, () -> m.readResponse("<html>"));
        assertFalse(m.downloaded());
    }

    @Test
    public void isSavedAndReadBackWithoutDuplicates() throws Exception {
        Locale before = Locale.getDefault();
        Locale.setDefault(Locale.ITALY);
        try {
            File csv = folder.newFile("2026-12-15_17-56-19.csv");
            assertTrue(Weather.read(csv).isEmpty());
            Weather.append(csv, new Weather(Weather.START, TIME, 45.437, 12.334));
            Weather.append(csv, new Weather(Weather.START, TIME.plusMinutes(3), 46, 13));   // GPS got its fix again
            Weather.append(csv, new Weather(Weather.END, TIME.plusHours(1), 45.5, 12.4));
            assertTrue(new File(folder.getRoot(), "2026-12-15_17-56-19_meteo.txt").exists());
            List<Weather> lines = Weather.read(csv);
            assertEquals(2, lines.size());
            assertEquals(Weather.START, lines.get(0).moment);
            assertEquals(TIME, lines.get(0).time);
            assertEquals(45.44, lines.get(0).lat, 0);
            assertFalse(lines.get(0).downloaded());
            assertNull(lines.get(0).values[Weather.TEMPERATURE]);
            assertEquals(Weather.END, lines.get(1).moment);
            String text = Files.readString(Weather.file(csv).toPath());
            assertTrue(text, text.startsWith(Weather.HEADER + "\n"));
            assertTrue(text, text.contains("\t45.44\t12.33\t"));   // point, not comma, even on an Italian phone
        } finally {
            Locale.setDefault(before);
        }
    }

    @Test
    public void offlineIsCompletedLater() throws Exception {
        File csv = folder.newFile("2026-12-15_17-56-19.csv");
        Weather.append(csv, new Weather(Weather.START, TIME, 45.44, 12.33));
        Weather.append(csv, new Weather(Weather.END, TIME.plusHours(1), 45.44, 12.33));
        Instant soonAfter = TIME.plusHours(2).toInstant();

        assertEquals(0, Weather.complete(csv, address -> {
            throw new UncheckedIOException(new IOException("no network"));
        }, soonAfter));
        assertFalse(Weather.read(csv).get(0).downloaded());

        AtomicInteger requests = new AtomicInteger();
        assertEquals(2, Weather.complete(csv, address -> {
            requests.incrementAndGet();
            return RESPONSE;
        }, soonAfter));
        List<Weather> lines = Weather.read(csv);
        assertTrue(lines.get(0).downloaded());
        assertTrue(lines.get(1).downloaded());
        assertEquals("5.7", lines.get(1).values[Weather.TEMPERATURE]);

        // Already complete: no further requests.
        assertEquals(0, Weather.complete(csv, address -> {
            requests.incrementAndGet();
            return RESPONSE;
        }, soonAfter));
        assertEquals(2, requests.get());
    }

    @Test
    public void tooLateIsNotAsked() throws Exception {
        File csv = folder.newFile("2026-12-15_17-56-19.csv");
        Weather.append(csv, new Weather(Weather.START, TIME, 45.44, 12.33));
        assertEquals(0, Weather.complete(csv, address -> {
            throw new AssertionError("it should not have asked");
        }, TIME.plusDays(91).toInstant()));
    }

    @Test
    public void completeAllSkipsRecordingsWithoutWeather() throws Exception {
        File without = folder.newFile("2026-12-14_10-00-00.csv");
        File with = folder.newFile("2026-12-15_17-56-19.csv");
        Weather.append(with, new Weather(Weather.START, TIME, 45.44, 12.33));
        Weather.completeAll(folder.getRoot(), address -> RESPONSE, TIME.plusHours(1).toInstant());
        assertTrue(Weather.read(with).get(0).downloaded());
        assertFalse(Weather.file(without).exists());
    }

    @Test
    public void aCorruptLineIsSkipped() throws Exception {
        File csv = folder.newFile("2026-12-15_17-56-19.csv");
        Weather.append(csv, new Weather(Weather.START, TIME, 45.44, 12.33));
        Files.writeString(Weather.file(csv).toPath(), Files.readString(Weather.file(csv).toPath()) + "fine\tieri\t1\n");
        assertEquals(1, Weather.read(csv).size());
    }

    @Test
    public void theLineToShow() throws Exception {
        Weather.Texts italian = LanguagesTest.texts("values-it", Locale.ITALY);
        Weather.Texts english = LanguagesTest.texts("values", Locale.UK);
        Weather m = new Weather(Weather.START, TIME, 45.44, 12.33);
        assertEquals("Inizio 18:07 · meteo non ancora scaricato", m.line(italian));
        m.readResponse(RESPONSE);
        assertEquals("Inizio 18:07 · 5,7 °C, percepita 3,8 °C · quasi sereno (nuvole 13%) · sole 0 W/m² · vento 3 km/h, "
                + "raffiche 5 km/h", m.line(italian));
        assertEquals("Start 18:07 · 5.7 °C, feels like 3.8 °C · mainly clear (clouds 13%) · sun 0 W/m² · wind 3 km/h, "
                + "gusts 5 km/h", m.line(english));
        m.values[Weather.RAIN] = "1.25";
        m.values[Weather.CODE] = "42";
        assertTrue(m.line(italian), m.line(italian).contains("· codice meteo 42 (nuvole 13%) · pioggia 1,3 mm ·"));
    }

    @Test
    public void theSkyInWords() {
        assertEquals(R.string.sky_clear, Weather.sky(0));
        assertEquals(R.string.sky_overcast, Weather.sky(3));
        assertEquals(R.string.sky_fog, Weather.sky(48));
        assertEquals(R.string.sky_snow_showers, Weather.sky(86));
        assertEquals(R.string.sky_thunderstorm_hail, Weather.sky(99));
        assertEquals(R.string.sky_other, Weather.sky(42));
    }
}
