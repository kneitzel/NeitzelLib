package de.neitzel.grid;

import java.util.Objects;

/** Sort by mapped column, with missing values last in either direction.
 * @param columnId identifier of the column in the query schema
 * @param direction requested ordering or movement direction
 */
public record SortKey(String columnId, Direction direction) {
    /** Selects ascending or descending order for one sort key. */
    public enum Direction {
        /** Orders smaller values before larger values. */
        ASCENDING,
        /** Orders larger values before smaller values. */
        DESCENDING
    }

    /**
     * Creates the sort key with identifier of the column in the query schema, requested ordering or movement direction.
     *
     * @param columnId identifier of the column in the query schema
     * @param direction requested ordering or movement direction
     */
    public SortKey {
        Checks.id(columnId);
        Objects.requireNonNull(direction);
    }
}
