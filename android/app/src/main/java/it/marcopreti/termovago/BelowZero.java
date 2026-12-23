// Decides when to alert that the temperature has dropped below zero: at the first negative reading, then again only after it has
// risen back to at least 1 degree. Without this margin, with the temperature hovering around zero, there would be dozens of
// alerts. Pure Java, covered by BelowZeroTest.
package it.marcopreti.termovago;

final class BelowZero {

    private static final int RECOVERY_TENTHS = 10;

    private boolean alerted;

    // True if this reading calls for the alert.
    boolean shouldAlert(int tenths) {
        if (tenths >= RECOVERY_TENTHS) {
            alerted = false;
        }
        if (tenths >= 0 || alerted) {
            return false;
        }
        alerted = true;
        return true;
    }
}
