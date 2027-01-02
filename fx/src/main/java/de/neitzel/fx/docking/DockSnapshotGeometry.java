package de.neitzel.fx.docking;

/** Checks the dimensions stored in a docking snapshot. */
final class DockSnapshotGeometry {

    /** Prevents construction of this utility type. */
    private DockSnapshotGeometry() {
    }

    /**
     * Checks a floating window or remembered group dimension.
     *
     * @param value candidate dimension in logical pixels
     * @return whether the dimension is finite and greater than zero
     */
    /*@ normal_behavior
      @ ensures \result == (0.0 < value && value < Double.POSITIVE_INFINITY);
      @*/
    static /*@ pure @*/ boolean positive(double value) {
        return Double.isFinite(value) && value > 0;
    }

    /**
     * Checks a preferred root dimension.
     *
     * @param value stored dimension in logical pixels or the default-size sentinel
     * @return whether the dimension is finite and positive or equals -1
     */
    /*@ normal_behavior
      @ ensures \result == (value == -1.0 || (0.0 < value && value < Double.POSITIVE_INFINITY));
      @*/
    static /*@ pure @*/ boolean extent(double value) {
        return value == -1 || positive(value);
    }
}
