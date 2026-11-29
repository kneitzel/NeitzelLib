package de.neitzel.grid;

import java.math.BigDecimal;
import java.util.Objects;

/** Exact numeric comparison. Column/domain precision validation belongs to the source mapping.
 * @param columnId identifier of the column in the query schema
 * @param operator comparison applied to the configured operands
 * @param operand value against which a candidate is compared
 * @param upper upper operand of the numeric range
 */
public record NumericFilter(
        String columnId, Operator operator, BigDecimal operand, BigDecimal upper)
        implements FilterCondition {
    /** Specifies the comparison between an exact numeric value and the configured operands. */
    public enum Operator {
        /** Requires the candidate to equal the configured operand. */
        EQUALS,
        /** Accepts candidates strictly below the operand. */
        LESS,
        /** Accepts candidates at or below the operand. */
        LESS_OR_EQUAL,
        /** Accepts candidates strictly greater than the operand. */
        GREATER,
        /** Accepts candidates at or above the operand. */
        GREATER_OR_EQUAL,
        /** Compares candidates with both configured range bounds. */
        RANGE
    }

    /**
     * Creates the numeric filter with identifier of the column in the query schema, comparison applied to the configured operands.
     *
     * @param columnId identifier of the column in the query schema
     * @param operator comparison applied to the configured operands
     * @param operand value against which a candidate is compared
     * @param upper upper operand of the numeric range
     */
    public NumericFilter {
        Checks.id(columnId);
        Objects.requireNonNull(operator);
        Objects.requireNonNull(operand);
        if (operator == Operator.RANGE) {
            Objects.requireNonNull(upper);
            if (operand.compareTo(upper) > 0) throw new IllegalArgumentException("Reversed range");
        } else if (upper != null)
            throw new IllegalArgumentException("Upper bound is only valid for a range");
    }

    /**
     * Supplies the stable identifier used to match this condition to its evaluator or codec.
     *
     * @return the stable identifier used to match this condition to its evaluator or codec
     */
    public String typeId() {
        return "neitzel.number";
    }

    /**
     * Tests a candidate value against this condition's matching rules.
     *
     * @param value candidate column value tested by this filter
     * @return a candidate value against this condition's matching rules
     */
    public boolean matches(BigDecimal value) {
        if (value == null) return false;
        int c = value.compareTo(operand);
        return switch (operator) {
            case EQUALS -> c == 0;
            case LESS -> c < 0;
            case LESS_OR_EQUAL -> c <= 0;
            case GREATER -> c > 0;
            case GREATER_OR_EQUAL -> c >= 0;
            case RANGE -> c >= 0 && value.compareTo(upper) <= 0;
        };
    }
}
