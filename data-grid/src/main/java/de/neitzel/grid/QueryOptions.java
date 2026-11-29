package de.neitzel.grid;

/** Per-attempt execution consent. Never persist this with a setup or reuse across user requests.
 * @param allWarningThreshold row count above which an all-row request requires confirmation
 * @param allApproved whether this execution already has consent for all matching rows
 */
public record QueryOptions(long allWarningThreshold, boolean allApproved) {
    /**
     * Creates the query options with row count above which an all-row request requires confirmation, whether this execution already has consent for all matching rows.
     *
     * @param allWarningThreshold row count above which an all-row request requires confirmation
     * @param allApproved whether this execution already has consent for all matching rows
     */
    public QueryOptions {
        if (allWarningThreshold < 0)
            throw new IllegalArgumentException("Negative All warning threshold");
    }

    /**
     * Creates the guard settings used when no explicit options are supplied.
     *
     * @return the guard settings used when no explicit options are supplied
     */
    public static QueryOptions defaults() {
        return new QueryOptions(1000, false);
    }
}
