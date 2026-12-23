// Tests of the tile grid: known places, a count equal to the list, and large areas counted without listing them.
package it.marcopreti.termovago;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.List;

public class TilesTest {

    private static final Tiles.Area TRE_CIME = new Tiles.Area(46.57, 12.23, 46.66, 12.36);

    @Test
    public void knownPlaces() {
        // At zoom 1 the world is in four tiles, divided by the equator and by Greenwich; at zoom 2 the first row, from the north,
        // ends at 66.513 degrees (a quarter of the height of the Mercator projection).
        assertEquals(1, Tiles.column(0.001, 1));
        assertEquals(0, Tiles.column(-0.001, 1));
        assertEquals(0, Tiles.row(0.001, 1));
        assertEquals(1, Tiles.row(-0.001, 1));
        assertEquals(0, Tiles.row(66.52, 2));
        assertEquals(1, Tiles.row(66.50, 2));
        assertEquals(0, Tiles.column(-180, 6));
        assertEquals(63, Tiles.column(180, 6));
        assertEquals(0, Tiles.row(89, 6));
        assertEquals(63, Tiles.row(-89, 6));
    }

    @Test
    public void countsAsManyAsItLists() {
        List<int[]> all = Tiles.tilesOf(TRE_CIME);
        assertEquals(Tiles.count(TRE_CIME), all.size());
        assertEquals(Tiles.MIN_ZOOM, all.get(0)[0]);
        assertEquals(Tiles.MAX_ZOOM, all.get(all.size() - 1)[0]);
        assertEquals(all.size(), all.stream().map(r -> r[0] + "/" + r[1] + "/" + r[2]).distinct().count());
    }

    @Test
    public void aContinentIsCountedWithoutListingIt() {
        assertTrue(Tiles.count(new Tiles.Area(35, -10, 70, 40)) > 1_000_000);
    }

    @Test
    public void sizesAndEdges() {
        assertEquals(10, TRE_CIME.widthKm(), 0.1);
        assertEquals(10, TRE_CIME.heightKm(), 0.1);
        assertTrue(TRE_CIME.contains(46.62, 12.30));
        assertFalse(TRE_CIME.contains(46.62, 12.40));
    }
}
