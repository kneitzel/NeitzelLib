package de.neitzel.grid;

import java.util.*;

/**
 * Immutable query. Filters combine with AND; sort keys include the source's stable-key tie-breaker.
 * @param filters column conditions combined in the query
 * @param sort ordered keys determining result ordering
 * @param page bounded page or all-row selection
 */
public record GridQuery(List<FilterCondition> filters, List<SortKey> sort, PageRequest page) {
    /**
     * Creates the grid query with column conditions combined in the query, ordered keys determining result ordering.
     *
     * @param filters column conditions combined in the query
     * @param sort ordered keys determining result ordering
     * @param page bounded page or all-row selection
     */
    public GridQuery {
        filters = List.copyOf(filters);
        sort = List.copyOf(sort);
        Objects.requireNonNull(page);
        Set<String> ids = new HashSet<>();
        for (var f : filters) {
            Checks.id(f.columnId());
            Checks.id(f.typeId());
            if (!ids.add(f.columnId()))
                throw new IllegalArgumentException("Multiple filters for " + f.columnId());
        }
        ids.clear();
        for (var key : sort)
            if (!ids.add(key.columnId())) throw new IllegalArgumentException("Duplicate sort key");
    }
}
