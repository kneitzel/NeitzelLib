package de.neitzel.gson.grid;

/** Selects the supported schema for a stored grid setup. */
final class GridSetupFormat {

    /** Keeps this schema selector free of instances. */
    private GridSetupFormat() {
    }

    /**
     * Determines whether the stored format uses the schema with grouping.
     *
     * @param format the decoded integer format version
     * @return true for version 2 and false for version 1
     * @throws IllegalArgumentException if the format version is unsupported
     */
    /*@ normal_behavior
      @ requires format == 1 || format == 2;
      @ assignable \nothing;
      @ ensures \result == (format == 2);
      @ also
      @ exceptional_behavior
      @ requires format != 1 && format != 2;
      @ assignable \nothing;
      @ signals_only IllegalArgumentException;
      @*/
    static boolean requiresGrouping(int format) {
        return switch (format) {
            case 1 -> false;
            case 2 -> true;
            default -> throw new IllegalArgumentException("Unsupported setup format version: " + format);
        };
    }
}
