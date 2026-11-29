package de.neitzel.grid.jdbc;

import de.neitzel.grid.*;

import java.math.*;
import java.util.*;

/** Approved physical identifier and scalar domain. Text keys are maintained by the application.
 * @param id identifier used to look up this entry
 * @param sqlName validated database column identifier used in generated SQL
 * @param kind discriminator selecting the applicable representation
 * @param comparisonKey mapped SQL expression used for deterministic comparisons
 * @param precision maximum number of significant decimal digits
 * @param scale number of digits after the decimal point
 */
public record JdbcColumn(
        String id, String sqlName, Kind kind, String comparisonKey, int precision, int scale) {
    /** SQL value families supported by the grid column mapping. */
    public enum Kind {
        /** Values are interpreted as literal text. */
        TEXT,
        /** Values use integral comparison. */
        INTEGER,
        /** Values use exact decimal comparison. */
        DECIMAL
    }

    /**
     * Creates the jdbc column with identifier used to look up this entry, validated database column identifier used in generated SQL.
     *
     * @param id identifier used to look up this entry
     * @param sqlName validated database column identifier used in generated SQL
     * @param kind discriminator selecting the applicable representation
     * @param comparisonKey mapped SQL expression used for deterministic comparisons
     * @param precision maximum number of significant decimal digits
     * @param scale number of digits after the decimal point
     */
    public JdbcColumn {
        if (id == null || id.isBlank())
            throw new IllegalArgumentException("Missing column identity");
        identifier(sqlName);
        Objects.requireNonNull(kind);
        if (kind == Kind.TEXT) identifier(comparisonKey);
        else if (comparisonKey != null)
            throw new IllegalArgumentException("Only text has comparison keys");
        if (kind == Kind.DECIMAL && (precision < 1 || scale < 0 || scale > precision))
            throw new IllegalArgumentException("Invalid decimal domain");
    }

    /**
     * Creates a typed SQL mapping for the declared grid column.
     *
     * @param id identifier used to look up this entry
     * @param column column definition or identifier for the target value
     * @param key SQL column holding the comparison key for the text value
     * @return a typed SQL mapping for the declared grid column
     */
    public static JdbcColumn text(String id, String column, String key) {
        return new JdbcColumn(id, column, Kind.TEXT, key, 0, 0);
    }

    /**
     * Creates a typed SQL mapping for the declared grid column.
     *
     * @param id identifier used to look up this entry
     * @param column column definition or identifier for the target value
     * @return a typed SQL mapping for the declared grid column
     */
    public static JdbcColumn integer(String id, String column) {
        return new JdbcColumn(id, column, Kind.INTEGER, null, 0, 0);
    }

    /**
     * Creates a typed SQL mapping for the declared grid column.
     *
     * @param id identifier used to look up this entry
     * @param column column definition or identifier for the target value
     * @param precision maximum number of significant decimal digits
     * @param scale number of digits after the decimal point
     * @return a typed SQL mapping for the declared grid column
     */
    public static JdbcColumn decimal(String id, String column, int precision, int scale) {
        return new JdbcColumn(id, column, Kind.DECIMAL, null, precision, scale);
    }

    /**
     * Validates a simple SQL identifier before building a query from it.
     *
     * @param name simple database identifier to validate before composing SQL
     * @return validated identifier for subsequent lookup or query construction
     */
    static String identifier(String name) {
        if (name == null || !name.matches("[A-Za-z_][A-Za-z0-9_]*"))
            throw new IllegalArgumentException("Expected an approved simple SQL identifier");
        return name;
    }

    /**
     * Reads a typed scalar for filter evaluation and SQL parameter binding.
     *
     * @param value number to check against this column's precision and scale
     */
    void number(BigDecimal value) {
        if (kind == Kind.INTEGER) value.longValueExact();
        else if (kind == Kind.DECIMAL) {
            if (value.setScale(scale, RoundingMode.UNNECESSARY).precision() > precision)
                throw new IllegalArgumentException("Decimal exceeds " + precision + "," + scale);
        } else
            throw new IllegalArgumentException("Numeric condition requires numeric column " + id);
    }

    /**
     * Reads a typed scalar for filter evaluation and SQL parameter binding.
     *
     * @param value typed filter operand to convert to a JDBC parameter
     * @return a typed scalar for filter evaluation and SQL parameter binding
     */
    Object value(FilterValue value) {
        if (kind == Kind.TEXT && value instanceof FilterValue.Text t) return t.value();
        if (kind == Kind.INTEGER && value instanceof FilterValue.IntegerValue n) return n.value();
        if (kind == Kind.DECIMAL && value instanceof FilterValue.Decimal n) {
            number(n.value());
            return n.value();
        }
        throw new IllegalArgumentException("Checklist type does not match " + id);
    }
}
