// The tiles into which the map of the world is divided, following the grid shared by all maps on the web: at each zoom level the
// side is halved. It serves to know which ones to download to cover an area, and how many there are. Pure Java, covered by
// TilesTest.
package it.marcopreti.termovago;

import java.util.ArrayList;
import java.util.List;

final class Tiles {

    // From the level at which a whole region is visible to the most detailed one OpenFreeMap offers: closer in, the map enlarges
    // the tiles of level 14, which are drawings and not images, and stay sharp.
    static final int MIN_ZOOM = 6;
    static final int MAX_ZOOM = 14;

    // A rectangular area, in degrees.
    static final class Area {
        final double south;
        final double west;
        final double north;
        final double east;

        Area(double south, double west, double north, double east) {
            this.south = south;
            this.west = west;
            this.north = north;
            this.east = east;
        }

        boolean contains(double lat, double lon) {
            return lat >= south && lat <= north && lon >= west && lon <= east;
        }

        double widthKm() {
            return (east - west) * 111.32 * Math.cos(Math.toRadians((south + north) / 2));
        }

        double heightKm() {
            return (north - south) * 111.2;
        }
    }

    private Tiles() {
    }

    // How many are needed. They are counted without listing them: with the map of a continent they would be millions.
    static long count(Area z) {
        long sum = 0;
        for (int zoom = MIN_ZOOM; zoom <= MAX_ZOOM; zoom++) {
            sum += (long) (column(z.east, zoom) - column(z.west, zoom) + 1) * (row(z.south, zoom) - row(z.north, zoom) + 1);
        }
        return sum;
    }

    // All of them, as {zoom, column, row}, from the widest to the most detailed. The row is counted from the north.
    static List<int[]> tilesOf(Area z) {
        List<int[]> all = new ArrayList<>();
        for (int zoom = MIN_ZOOM; zoom <= MAX_ZOOM; zoom++) {
            for (int x = column(z.west, zoom); x <= column(z.east, zoom); x++) {
                for (int y = row(z.north, zoom); y <= row(z.south, zoom); y++) {
                    all.add(new int[] {zoom, x, y});
                }
            }
        }
        return all;
    }

    static int column(double lon, int zoom) {
        return clamped((lon + 180) / 360, zoom);
    }

    static int row(double lat, int zoom) {
        double tangent = Math.tan(Math.toRadians(lat));
        double y = Math.log(tangent + Math.sqrt(tangent * tangent + 1));
        return clamped((1 - y / Math.PI) / 2, zoom);
    }

    private static int clamped(double fraction, int zoom) {
        int side = 1 << zoom;
        return Math.max(0, Math.min(side - 1, (int) Math.floor(fraction * side)));
    }
}
