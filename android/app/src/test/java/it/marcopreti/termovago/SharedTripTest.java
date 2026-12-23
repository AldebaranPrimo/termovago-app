// Tests of what ends up on the internet with a link: nothing within 200 metres of start and finish, not even indirectly
// (inaccurate positions, coming back halfway, notes, weather, thermometer address). And of the link: created, remembered,
// deleted.
package it.marcopreti.termovago;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public class SharedTripTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private static final OffsetDateTime TIME = OffsetDateTime.parse("2026-12-15T10:00:00.000+01:00");
    private static final double HOME_LAT = 46.6;
    private static final double HOME_LON = 12.35;
    private File csv;
    private int seconds;

    @Before
    public void prepare() throws Exception {
        csv = folder.newFile("2026-12-15_10-00-00.csv");
        Files.writeString(csv.toPath(), Recording.HEADER + "\n");
    }

    // A reading this many metres north of home, with the given accuracy.
    private void reading(double metresNorth, double accuracy) throws IOException {
        String line = String.format(Locale.ROOT, "%s,AA:BB:CC:DD:EE:FF,5.0,80,100,-60,%.7f,%.7f,150.0,%.1f,1.2,0.5\n",
                Recording.TIME.format(TIME.plusSeconds(seconds)), HOME_LAT + metresNorth / 111_320, HOME_LON, accuracy);
        Files.writeString(csv.toPath(), Files.readString(csv.toPath()) + line);
        seconds += 10;
    }

    // From home in a straight line for this many metres, and back.
    private void thereAndBack(int metres) throws IOException {
        for (int m = 0; m <= metres; m += 20) {
            reading(m, 5);
        }
        for (int m = metres; m >= 0; m -= 20) {
            reading(m, 5);
        }
    }

    // The positions that can be read in the published text, in metres from home.
    private static List<Double> metresFromHome(String text) {
        List<Double> metres = new ArrayList<>();
        for (String line : text.replace("\\n", "\n").split("\n")) {
            String[] c = line.split(",", -1);
            if (c.length == 12 && c[6].startsWith("4")) {
                metres.add(SharedTrip.metres(Double.parseDouble(c[6]), Double.parseDouble(c[7]), HOME_LAT, HOME_LON));
            }
        }
        return metres;
    }

    @Test
    public void nothingCloseToHome() throws Exception {
        thereAndBack(1000);
        String text = SharedTrip.text(csv);
        List<Double> metres = metresFromHome(text);
        assertEquals(80, metres.size());   // from 220 to 1000 and back, every 20 metres: the first and the last are at 220
        for (double m : metres) {
            assertTrue("at " + m + " metres", m > 200);
        }
        assertFalse("thermometer address", text.contains("AA:BB"));
        assertFalse("altitude", text.contains("150.0"));
        // The removed readings do not leave even their time: the first line is the one at 220 metres, after 110 seconds.
        assertTrue(text.contains("2026-12-15T10:01:50.000+01:00"));
        assertFalse(text.contains("2026-12-15T10:01:40.000+01:00"));
    }

    @Test
    public void passingHomeAgainKeepsOnlyTheTemperatures() throws Exception {
        thereAndBack(400);
        thereAndBack(400);
        String text = SharedTrip.text(csv);
        for (double m : metresFromHome(text)) {
            assertTrue("at " + m + " metres", m > 200);
        }
        assertTrue("readings without a position halfway", text.contains(",,5.0,80,,,,,,,,\\n"));
    }

    @Test
    public void anInaccuratePositionDoesNotGiveHomeAway() throws Exception {
        for (int m = 0; m <= 1000; m += 20) {
            reading(m, 5);
        }
        reading(10, 80);   // the phone places it near home, with an error of 80 metres
        for (int m = 1000; m <= 2000; m += 20) {
            reading(m, 5);
        }
        for (double m : metresFromHome(SharedTrip.text(csv))) {
            assertTrue("at " + m + " metres", m > 200);
        }
    }

    @Test
    public void notesAndWeatherWithoutHome() throws Exception {
        thereAndBack(1000);
        Recording.setTitle(csv, "Così \"freddo\"\\");
        new Note(TIME.plusSeconds(20), HOME_LAT, HOME_LON, "appena uscito").save(csv);
        new Note(TIME.plusSeconds(300), HOME_LAT, HOME_LON, "segnata qui vicino").save(csv);
        new Note(TIME.plusSeconds(400), HOME_LAT + 0.007, HOME_LON, "Più freddo").save(csv);
        Weather.append(csv, new Weather(Weather.START, TIME, HOME_LAT, HOME_LON));
        String text = SharedTrip.text(csv);
        assertTrue(text, text.startsWith("{\"titolo\":\"Così \\\"freddo\\\"\\\\\","));
        assertFalse("note outside the stretch", text.contains("appena uscito"));
        assertTrue(text.contains("\\u0009\\u0009\\u0009segnata qui vicino\\n"));
        assertTrue(text.contains("46.6070000\\u000912.3500000\\u0009Più freddo\\n"));
        assertTrue(text.contains("inizio\\u0009"));
        assertFalse("area of the weather", text.contains("46.60\\u0009") || text.contains("12.35\\u0009"));
        // The file on the phone stays whole.
        assertTrue(Files.readString(Weather.file(csv).toPath()).contains("46.60\t12.35"));
    }

    @Test
    public void tooShortOrWithoutPositions() throws Exception {
        thereAndBack(180);
        assertThrows(SharedTrip.TooShort.class, () -> SharedTrip.text(csv));
        Files.writeString(csv.toPath(), Recording.HEADER
                + "\n2026-12-15T10:00:00.000+01:00,AA:BB:CC:DD:EE:FF,5.0,80,100,-60,,,,,,\n");
        assertTrue(SharedTrip.text(csv).contains("10:00:00.000+01:00,,5.0,80,"));
    }

    @Test
    public void weatherForAnOldTrip() throws Exception {
        thereAndBack(1000);
        Weather.prepare(csv);
        List<Weather> lines = Weather.read(csv);
        assertEquals(2, lines.size());
        assertEquals(TIME, lines.get(0).time);
        assertEquals(TIME.plusSeconds(seconds - 10), lines.get(1).time);
        Weather.prepare(csv);
        assertEquals(2, Weather.read(csv).size());
    }

    @Test
    public void theLinkIsCreatedRememberedAndDeleted() throws Exception {
        thereAndBack(1000);
        long expiry = Instant.now().getEpochSecond() + 1000;
        List<String> calls = Collections.synchronizedList(new ArrayList<>());
        // An HTTP server in a few lines: the Android build does not see the JDK's one.
        ServerSocket server = new ServerSocket(0, 5, InetAddress.getLoopbackAddress());
        Thread service = new Thread(() -> {
            while (!server.isClosed()) {
                try (Socket s = server.accept()) {
                    reply(s, expiry, calls);
                } catch (IOException e) {
                    return;   // closed at the end of the test
                }
            }
        });
        service.setDaemon(true);
        service.start();
        try {
            String page = "http://127.0.0.1:" + server.getLocalPort();
            assertNull(TripLink.read(csv, Instant.now()));
            limitReached.set(true);
            assertThrows(TripLink.TooMany.class, () -> TripLink.create(csv, page));
            assertNull(TripLink.read(csv, Instant.now()));

            limitReached.set(false);
            TripLink.create(csv, page);
            TripLink link = TripLink.read(csv, Instant.now());
            assertNotNull(link);
            assertEquals(page + "/k7Fq9xT2mBpR4sVw", link.address(page));
            assertNull("expired", TripLink.read(csv, Instant.ofEpochSecond(expiry + 1)));

            assertTrue(link.canBeDeleted());
            String remembered = Files.readString(TripLink.file(csv).toPath());
            Files.writeString(TripLink.file(csv).toPath(), remembered.replace("theCode", "another"));
            assertThrows(IOException.class, () -> TripLink.read(csv, Instant.now()).delete(csv, page));
            assertNotNull("if the server refuses, the link stays", TripLink.read(csv, Instant.now()));
            link.delete(csv, page);
            assertNull(TripLink.read(csv, Instant.now()));
            assertEquals("DELETE /api/trips/k7Fq9xT2mBpR4sVw Bearer theCode", calls.get(calls.size() - 1));
        } finally {
            server.close();
        }
    }

    // The links of version 0.13.0 have no code: they are still shown, but not deleted.
    @Test
    public void anOldLinkIsShownButCannotBeDeleted() throws Exception {
        thereAndBack(1000);
        Files.writeString(TripLink.file(csv).toPath(), "k7Fq9xT2mBpR4sVw\t" + (Instant.now().getEpochSecond() + 1000) + "\n");
        assertFalse(TripLink.read(csv, Instant.now()).canBeDeleted());
    }

    private final AtomicBoolean limitReached = new AtomicBoolean();

    // Answers a request as pagina/server/server.js would, and notes down method, address and code.
    private void reply(Socket s, long expiry, List<String> calls) throws IOException {
        DataInputStream inside = new DataInputStream(s.getInputStream());
        String[] requestLine = inside.readLine().split(" ");
        String secret = "";
        int length = 0;
        for (String line = inside.readLine(); !line.isEmpty(); line = inside.readLine()) {
            if (line.startsWith("Authorization: ")) {
                secret = line.substring(15);
            } else if (line.toLowerCase(Locale.ROOT).startsWith("content-length: ")) {
                length = Integer.parseInt(line.substring(16));
            }
        }
        byte[] body = new byte[length];
        inside.readFully(body);
        calls.add(requestLine[0] + " " + requestLine[1] + " " + secret);
        String result = "204 No Content";
        String text = "";
        if (requestLine[0].equals("DELETE")) {
            result = secret.equals("Bearer theCode") ? result : "401 Unauthorized";
        } else if (limitReached.get()) {
            result = "429 Too Many Requests";
        } else {
            byte[] trip = new GZIPInputStream(new ByteArrayInputStream(body)).readAllBytes();
            boolean valid = secret.isEmpty() && new String(trip, StandardCharsets.UTF_8).startsWith("{\"titolo\":");
            result = valid ? "201 Created" : "400 Bad Request";
            text = "{\"key\":\"k7Fq9xT2mBpR4sVw\",\"expiry\":" + expiry + ",\"deleteCode\":\"theCode\"}";
        }
        String lengthHeader = result.startsWith("204") ? "" : "Content-Length: " + text.length() + "\r\n";
        s.getOutputStream().write(("HTTP/1.1 " + result + "\r\n" + lengthHeader + "Connection: close\r\n\r\n" + text)
                .getBytes(StandardCharsets.UTF_8));
    }
}