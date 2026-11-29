package de.neitzel.grid;

import java.math.BigDecimal;
import java.util.Objects;

/** Immutable portable checklist values; missing is represented separately by ValueFilter. */
public sealed interface FilterValue {
    /**
     * Stores literal text without changing case or applying numeric conversion.
     *
     * @param value scalar payload of this filter operand
     */
    record Text(String value) implements FilterValue {
        /**
         * Initializes {@code Text} for {@code FilterValue}.
         *
         * @param value scalar payload of this filter operand
         */
        public Text {
            Objects.requireNonNull(value);
        }
    }

    /**
     * Represents an integral value for typed filters and grouping.
     *
     * @param value scalar payload of this filter operand
     */
    record IntegerValue(long value) implements FilterValue {}

    /**
     * Preserves an exact decimal for typed comparison and persistence.
     *
     * @param value scalar payload of this filter operand
     */
    record Decimal(BigDecimal value) implements FilterValue {
        /**
         * Initializes {@code Decimal} for {@code FilterValue}.
         *
         * @param value scalar payload of this filter operand
         */
        public Decimal {
            Objects.requireNonNull(value);
            value = value.stripTrailingZeros();
        }
    }

    /**
     * Represents an explicit true or false filter value.
     *
     * @param value scalar payload of this filter operand
     */
    record BooleanValue(boolean value) implements FilterValue {}
}
