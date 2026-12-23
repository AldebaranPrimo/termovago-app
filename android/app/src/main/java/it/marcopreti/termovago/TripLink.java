// The link to a trip published on the page for the PC: creating it, remembering it, deleting it. The server
// (pagina/server/server.js) gives the key, the expiry and the code to delete it, which are kept in a file next to the CSV: they are
// needed to show the link and to take it off the internet early. Only this phone knows the code. That file is neither exported nor shared: it is valid only on this phone and for a
// few days. What gets published is decided by SharedTrip. Pure Java, covered by SharedTripTest; the calls must be made off the main
// thread.
package it.marcopreti.termovago;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPOutputStream;

final class TripLink {

    private static final int TIMEOUT_MS = 30_000;
    private static final String PATH = "/api/trips";
    private static final int TOO_MANY = 429;

    // The server has reached one of its daily limits: trying again only helps tomorrow.
    static final class TooMany extends IOException {
        TooMany(String message) {
            super(message);
        }
    }

    final String key;
    final Instant expiry;
    private final String deleteCode;   // null for links created up to version 0.13.0

    private TripLink(String key, Instant expiry, String deleteCode) {
        this.key = key;
        this.expiry = expiry;
        this.deleteCode = deleteCode;
    }

    // The address to send, for example https://termovago.tomita.it/k7Fq9xT2mBpR4sVw.
    String address(String page) {
        return page + "/" + key;
    }

    // Links without a code can only be left to expire.
    boolean canBeDeleted() {
        return deleteCode != null;
    }

    static File file(File csv) {
        return new File(csv.getParentFile(), csv.getName().replace(".csv", "_link.txt"));
    }

    // The link of a recording; null if there is none, it has expired or it cannot be read.
    static TripLink read(File csv, Instant now) {
        try {
            String[] c = Files.readString(file(csv).toPath()).trim().split("\t");
            TripLink link = new TripLink(c[0], Instant.ofEpochSecond(Long.parseLong(c[1])),
                    c.length > 2 ? c[2] : null);
            return link.expiry.isAfter(now) ? link : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    // Publishes the trip and remembers its link. SharedTrip.TooShort if nothing is left to show.
    static TripLink create(File csv, String page) throws IOException {
        ByteArrayOutputStream compressed = new ByteArrayOutputStream();
        try (OutputStream output = new GZIPOutputStream(compressed)) {
            output.write(SharedTrip.text(csv).getBytes(StandardCharsets.UTF_8));
        }
        byte[] trip = compressed.toByteArray();
        HttpURLConnection connection = open(page + PATH, "POST");
        try {
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(trip.length);
            connection.setRequestProperty("Content-Type", "application/gzip");
            try (OutputStream output = connection.getOutputStream()) {
                output.write(trip);
            }
            check(connection, HttpURLConnection.HTTP_CREATED);
            String response;
            try (InputStream input = connection.getInputStream()) {
                response = new String(input.readAllBytes(), StandardCharsets.UTF_8);
            }
            Matcher key = Pattern.compile("\"key\"\\s*:\\s*\"([A-Za-z0-9]+)\"").matcher(response);
            Matcher expiry = Pattern.compile("\"expiry\"\\s*:\\s*(\\d+)").matcher(response);
            Matcher code = Pattern.compile("\"deleteCode\"\\s*:\\s*\"([A-Za-z0-9]+)\"").matcher(response);
            if (!key.find() || !expiry.find() || !code.find()) {
                throw new IOException("unexpected response from the server");
            }
            Files.writeString(file(csv).toPath(), key.group(1) + "\t" + expiry.group(1) + "\t" + code.group(1) + "\n");
            return new TripLink(key.group(1), Instant.ofEpochSecond(Long.parseLong(expiry.group(1))), code.group(1));
        } finally {
            connection.disconnect();
        }
    }

    // Takes the trip off the internet and forgets the link. If the server does not answer the link stays, to try again.
    void delete(File csv, String page) throws IOException {
        HttpURLConnection connection = open(page + PATH + "/" + key, "DELETE");
        connection.setRequestProperty("Authorization", "Bearer " + deleteCode);
        try {
            check(connection, HttpURLConnection.HTTP_NO_CONTENT);
        } finally {
            connection.disconnect();
        }
        Files.deleteIfExists(file(csv).toPath());
    }

    private static HttpURLConnection open(String address, String method) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
        connection.setRequestMethod(method);
        connection.setConnectTimeout(TIMEOUT_MS);
        connection.setReadTimeout(TIMEOUT_MS);
        return connection;
    }

    private static void check(HttpURLConnection connection, int expected) throws IOException {
        int status = connection.getResponseCode();
        if (status != expected) {
            InputStream error = connection.getErrorStream();
            String reason = error == null ? "" : new String(error.readAllBytes(), StandardCharsets.UTF_8);
            String message = "the server answers " + status + " " + reason;
            throw status == TOO_MANY ? new TooMany(message) : new IOException(message);
        }
    }
}
