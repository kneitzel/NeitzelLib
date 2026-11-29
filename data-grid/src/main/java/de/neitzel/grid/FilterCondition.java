package de.neitzel.grid;

/**
 * Immutable column condition. Custom implementations must preserve value semantics and declare a
 * stable type ID.
 */
public interface FilterCondition {
    /**
     * Identifies the grid column whose values this condition tests.
     *
     * @return the grid column whose values this condition tests
     */
    String columnId();

    /**
     * Supplies the stable identifier used to match this condition to its evaluator or codec.
     *
     * @return the stable identifier used to match this condition to its evaluator or codec
     */
    String typeId();
}
