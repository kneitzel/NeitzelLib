package de.neitzel.fx.rdp;

/** Checks the viewport hit range and bounds integral desktop coordinates. */
final class DesktopCoordinates {

    /** Keeps this collection of static operations uninstantiable. */
    private DesktopCoordinates() {
    }

    /**
     * Checks whether a coordinate lies in the margin or at the excluded image edge.
     *
     * @param value local coordinate on one axis
     * @param min first included edge
     * @param max first excluded edge
     * @return whether the coordinate compares outside the half-open interval, or {@code false} for NaN
     */
    /*@ normal_behavior
      @ requires Double.isFinite(min) && Double.isFinite(max) && min <= max;
      @ assignable \nothing;
      @ ensures \result == (!Double.isNaN(value) && !(min <= value && value < max));
      @*/
    static boolean outside(double value, double min, double max) {
        return value < min || value >= max;
    }

    /**
     * Bounds the rounded pixel to the valid indices of a nonempty desktop axis.
     *
     * @param pixel integral coordinate after rounding and narrowing
     * @param size positive length of the desktop axis
     * @return the nearest valid pixel index
     */
    /*@ normal_behavior
      @ requires size > 0;
      @ assignable \nothing;
      @ ensures 0 <= \result && \result < size;
      @ ensures \result == (pixel < 0 ? 0 : pixel >= size ? size - 1 : pixel);
      @*/
    static int clampPixel(int pixel, int size) {
        return Math.min(Math.max(pixel, 0), size - 1);
    }
}
