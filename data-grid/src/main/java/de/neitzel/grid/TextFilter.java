package de.neitzel.grid;

import java.util.Locale;
import java.util.Objects;

/**
 * Literal text comparison; missing values never match. No accent removal or Unicode normalization.
 * @param columnId identifier of the column in the query schema
 * @param operator comparison applied to the configured operands
 * @param operand value against which a candidate is compared
 * @param caseSensitive whether matching distinguishes uppercase and lowercase characters
 */
public record TextFilter(String columnId, Operator operator, String operand, boolean caseSensitive)
        implements FilterCondition {
    /** Selects literal equality, prefix, suffix or substring matching. */
    public enum Operator {
        /** Requires the candidate to equal the configured operand. */
        EQUALS,
        /** Requires the candidate to contain the literal operand. */
        CONTAINS,
        /** Requires the candidate to start with the literal operand. */
        STARTS_WITH,
        /** Requires the candidate to end with the literal operand. */
        ENDS_WITH
    }

    /**
     * Creates the text filter with identifier of the column in the query schema, comparison applied to the configured operands.
     *
     * @param columnId identifier of the column in the query schema
     * @param operator comparison applied to the configured operands
     * @param operand value against which a candidate is compared
     * @param caseSensitive whether matching distinguishes uppercase and lowercase characters
     */
    public TextFilter {
        Checks.id(columnId);
        Objects.requireNonNull(operator);
        Objects.requireNonNull(operand);
        if (operand.isEmpty() && operator != Operator.EQUALS)
            throw new IllegalArgumentException("Empty search operand");
    }

    /**
     * Supplies the stable identifier used to match this condition to its evaluator or codec.
     *
     * @return the stable identifier used to match this condition to its evaluator or codec
     */
    public String typeId() {
        return "neitzel.text";
    }

    /**
     * Tests a candidate value against this condition's matching rules.
     *
     * @param value candidate column value tested by this filter
     * @return a candidate value against this condition's matching rules
     */
    public boolean matches(String value) {
        if (value == null) return false;
        String left = caseSensitive ? value : value.toLowerCase(Locale.ROOT),
                right = caseSensitive ? operand : operand.toLowerCase(Locale.ROOT);
        return switch (operator) {
            case EQUALS -> left.equals(right);
            case CONTAINS -> left.contains(right);
            case STARTS_WITH -> left.startsWith(right);
            case ENDS_WITH -> left.endsWith(right);
        };
    }
}
