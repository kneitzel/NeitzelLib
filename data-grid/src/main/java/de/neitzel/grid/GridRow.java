package de.neitzel.grid;

import java.util.Objects;

/**
 * Row identity is independent of page position. The model is application-owned, not deep-copied.
 * @param <K> type of the stable lookup key
 * @param <T> element type handled by this operation
 * @param key stable row identity used for selection and lookup
 * @param model application object represented by the view or result row
 */
public record GridRow<K, T>(K key, T model) {
    /**
     * Creates the grid row with stable key identifying the entry, application object represented by the view or result row.
     *
     * @param key stable row identity used for selection and lookup
     * @param model application object represented by the view or result row
     */
    public GridRow {
        Objects.requireNonNull(key);
        Objects.requireNonNull(model);
    }
}
