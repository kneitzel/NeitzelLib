package de.neitzel.grid;

import java.util.Set;

/**
 * Explicit allowed values. An empty set with includeMissing=false matches nothing, not everything.
 * @param columnId identifier of the column in the query schema
 * @param values values retained for the current comparison or presentation
 * @param includeMissing whether absent values also satisfy the checklist
 */
public record ValueFilter(String columnId, Set<FilterValue> values, boolean includeMissing)
        implements FilterCondition {
    /**
     * Creates the value filter with identifier of the column in the query schema, values retained for the current comparison or presentation.
     *
     * @param columnId identifier of the column in the query schema
     * @param values values retained for the current comparison or presentation
     * @param includeMissing whether absent values also satisfy the checklist
     */
    public ValueFilter {
        Checks.id(columnId);
        values = Set.copyOf(values);
    }

    /**
     * Supplies the stable identifier used to match this condition to its evaluator or codec.
     *
     * @return the stable identifier used to match this condition to its evaluator or codec
     */
    public String typeId() {
        return "neitzel.values";
    }

    /**
     * Tests a candidate value against this condition's matching rules.
     *
     * @param value candidate column value tested by this filter
     * @return a candidate value against this condition's matching rules
     */
    public boolean matches(FilterValue value) {
        return value == null ? includeMissing : values.contains(value);
    }
}
