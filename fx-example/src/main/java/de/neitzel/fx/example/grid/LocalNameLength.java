package de.neitzel.fx.example.grid;

import de.neitzel.grid.FilterCondition;

/** Deliberately memory-only condition used to demonstrate visible backend rejection.
 * @param columnId identifier of the column in the query schema
 */
public record LocalNameLength(String columnId) implements FilterCondition {
    /**
     * Supplies the stable identifier used to match this condition to its evaluator or codec.
     *
     * @return the stable identifier used to match this condition to its evaluator or codec
     */
    public String typeId() {
        return "demo.name-length";
    }
}
