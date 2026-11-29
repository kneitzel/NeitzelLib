package de.neitzel.grid;

import java.util.*;
import java.util.function.*;

/**
 * Explicit scalar mapping; custom compilers validate their condition and produce local evaluators.
 * @param <T> element type handled by this operation
 * @param id identifier used to look up this entry
 * @param kind discriminator selecting the applicable representation
 * @param read function extracting the mapped value from a row
 * @param customFilters condition evaluators registered for this mapped column
 */
public record MemoryColumn<T>(
        String id,
        Kind kind,
        Function<T, FilterValue> read,
        Map<String, Function<FilterCondition, Predicate<FilterValue>>> customFilters) {
    /** Identifies the typed values accepted by an in-memory column. */
    public enum Kind {
        /** Values are interpreted as literal text. */
        TEXT,
        /** Values use integral comparison. */
        INTEGER,
        /** Values use exact decimal comparison. */
        DECIMAL,
        /** Values are logical true or false. */
        BOOLEAN
    }

    /**
     * Creates the memory column with identifier used to look up this entry, discriminator selecting the applicable representation.
     *
     * @param id identifier used to look up this entry
     * @param kind discriminator selecting the applicable representation
     * @param read function extracting the mapped value from a row
     */
    public MemoryColumn(String id, Kind kind, Function<T, FilterValue> read) {
        this(id, kind, read, Map.of());
    }

    /**
     * Creates the memory column with identifier used to look up this entry, discriminator selecting the applicable representation.
     *
     * @param id identifier used to look up this entry
     * @param kind discriminator selecting the applicable representation
     * @param read function extracting the mapped value from a row
     * @param customFilters condition evaluators registered for this mapped column
     */
    public MemoryColumn {
        Checks.id(id);
        Objects.requireNonNull(kind);
        Objects.requireNonNull(read);
        customFilters = Map.copyOf(customFilters);
        customFilters.keySet().forEach(Checks::id);
    }

    /**
     * Checks that a captured value matches the declared column kind.
     *
     * @param value typed filter operand to validate against the in-memory column
     */
    void validate(FilterValue value) {
        if (value == null) return;
        boolean valid =
                switch (kind) {
                    case TEXT -> value instanceof FilterValue.Text;
                    case INTEGER -> value instanceof FilterValue.IntegerValue;
                    case DECIMAL -> value instanceof FilterValue.Decimal;
                    case BOOLEAN -> value instanceof FilterValue.BooleanValue;
                };
        if (!valid) throw new IllegalArgumentException("Value type does not match column " + id);
    }
}
