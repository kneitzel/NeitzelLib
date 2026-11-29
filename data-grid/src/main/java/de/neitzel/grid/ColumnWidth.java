package de.neitzel.grid;

/** Saved sizing intention, independent of a theme's current default. */
public sealed interface ColumnWidth {
    /** Uses the width declared in the column schema. */
    record Default() implements ColumnWidth {}

    /**
     * Overrides the declared column width with a stored value.
     *
     * @param value value to read or apply
     */
    record Explicit(double value) implements ColumnWidth {
        /**
         * Initializes {@code Explicit} for {@code ColumnWidth}.
         *
         * @param value value to read or apply
         */
        public Explicit {
            if (!Double.isFinite(value) || value <= 0)
                throw new IllegalArgumentException("Width must be finite and positive");
        }
    }
}
