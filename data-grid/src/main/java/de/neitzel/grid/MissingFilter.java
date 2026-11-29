package de.neitzel.grid;

/** Explicit missing/present test; empty strings are present.
 * @param columnId identifier of the column in the query schema
 * @param missing whether the condition matches absent column values
 */
public record MissingFilter(String columnId, boolean missing) implements FilterCondition {
    /**
     * Creates the missing filter with identifier of the column in the query schema, whether the condition matches absent column values.
     *
     * @param columnId identifier of the column in the query schema
     * @param missing whether the condition matches absent column values
     */
    public MissingFilter {
        Checks.id(columnId);
    }

    /**
     * Supplies the stable identifier used to match this condition to its evaluator or codec.
     *
     * @return the stable identifier used to match this condition to its evaluator or codec
     */
    public String typeId() {
        return "neitzel.missing";
    }

    /**
     * Tests a candidate value against this condition's matching rules.
     *
     * @param value candidate column value tested by this filter
     * @return a candidate value against this condition's matching rules
     */
    public boolean matches(Object value) {
        return (value == null) == missing;
    }
}
