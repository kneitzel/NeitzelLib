package de.neitzel.fx.grid.filter;

import de.neitzel.grid.*;

import java.util.*;

/**
 * Describes the column, committed condition and available candidates for an editor session.
 *
 * @param columnId identifier of the column in the query schema
 * @param configuration settings applied to the target operation
 * @param committed condition currently applied to the displayed results
 * @param otherFilters conditions on other columns that constrain the candidate set
 * @param checklist candidate enumeration policy for the filter editor
 */
public record FilterEditorContext(
        String columnId,
        FilterColumn configuration,
        FilterCondition committed,
        List<FilterCondition> otherFilters,
        FilterColumn.Checklist checklist) {
    /**
     * Creates the filter editor context with identifier of the column in the query schema, settings applied to the target operation.
     *
     * @param columnId identifier of the column in the query schema
     * @param configuration settings applied to the target operation
     * @param committed condition currently applied to the displayed results
     * @param otherFilters conditions on other columns that constrain the candidate set
     * @param checklist candidate enumeration policy for the filter editor
     */
    public FilterEditorContext {
        Objects.requireNonNull(columnId);
        Objects.requireNonNull(configuration);
        Objects.requireNonNull(checklist);
        otherFilters = List.copyOf(otherFilters);
        if (checklist == FilterColumn.Checklist.INHERIT)
            throw new IllegalArgumentException("Resolve checklist default first");
        if (checklist != FilterColumn.Checklist.DISABLED && configuration.candidates() == null)
            throw new IllegalArgumentException(
                    "Enabled checklist requires a provider for " + columnId);
        if (committed != null && !columnId.equals(committed.columnId()))
            throw new IllegalArgumentException("Wrong committed column");
        if (otherFilters.stream().anyMatch(c -> c.columnId().equals(columnId)))
            throw new IllegalArgumentException("Own filter in candidate context");
    }
}
