// Tests of the below zero alert: when it goes off, and when it must not repeat itself.
package it.marcopreti.termovago;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class BelowZeroTest {

    @Test
    public void alertsOnlyBelowZero() {
        BelowZero s = new BelowZero();
        assertFalse(s.shouldAlert(3));
        assertFalse("exactly zero is not below zero", s.shouldAlert(0));
        assertTrue(s.shouldAlert(-1));
    }

    @Test
    public void alertsAlsoWhenStartingBelowZero() {
        assertTrue(new BelowZero().shouldAlert(-52));
    }

    @Test
    public void doesNotRepeatAroundZero() {
        BelowZero s = new BelowZero();
        assertTrue(s.shouldAlert(-1));
        for (int tenths : new int[] {0, -1, 2, -3, 9, -1}) {
            assertFalse("at " + tenths + " tenths", s.shouldAlert(tenths));
        }
    }

    @Test
    public void repeatsAfterARealRecovery() {
        BelowZero s = new BelowZero();
        assertTrue(s.shouldAlert(-1));
        assertFalse(s.shouldAlert(10));
        assertFalse(s.shouldAlert(1));
        assertTrue(s.shouldAlert(-1));
    }
}
