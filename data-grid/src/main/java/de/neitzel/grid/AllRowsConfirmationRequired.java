package de.neitzel.grid;

/**
 * Source stopped before materializing an unpaged result. Any snapshot/transaction has been
 * released.
 */
public final class AllRowsConfirmationRequired extends RuntimeException {
    /** Matching row count reported before unbounded materialization. */
    private final long count;

    /**
     * Creates the all rows confirmation required with number of matching or collected entries.
     *
     * @param count number of matching or collected entries
     */
    public AllRowsConfirmationRequired(long count) {
        super("Loading all " + count + " matching rows requires confirmation");
        if (count < 0) throw new IllegalArgumentException("Negative count");
        this.count = count;
    }

    /**
     * Reports the row count that triggered the consent request.
     *
     * @return number of matching or collected entries
     */
    public long count() {
        return count;
    }
}
