package de.neitzel.net.jmap.core;

import de.neitzel.net.jmap.JmapInvocation;
import java.util.Arrays;
import java.util.Map;

/**
 * Standard JMAP Core {@code FilterCondition} or nested {@code FilterOperator}
 * for {@code Foo/query} ({@code urn:ietf:params:jmap:core}, RFC 8620 §5.5).
 * The object type and its capability determine which condition properties are available.
 */
public final class JmapFilter {
    /** Immutable wire representation of this filter. */
    final Map<String, Object> wire;

    /**
     * Takes an immutable snapshot of the filter passed to a query.
     * @param wire wire form of the filter condition or operator
     */
    private JmapFilter(Map<String, ?> wire) {
        this.wire = new JmapInvocation("Foo/query", wire, "query").arguments();
    }

    /**
     * Creates a Standard JMAP Core {@code FilterCondition} (RFC 8620 §5.5).
     * @param properties object-specific condition fields and JSON-compatible values
     * @return immutable filter interpreted according to the selected object type
     * @throws NullPointerException for a null map
     * @throws IllegalArgumentException if the reserved operator field occurs or a value cannot be represented in JSON
     */
    public static JmapFilter condition(Map<String, ?> properties) {
        if (properties.containsKey("operator")) throw new IllegalArgumentException("Reserved FilterCondition property");
        return new JmapFilter(properties);
    }

    /**
     * Uses Standard JMAP Core {@code operator: AND} (RFC 8620 §5.5).
     * @param conditions wire {@code conditions} to combine
     * @return a filter matching all operands
     * @throws NullPointerException for a null array or operand
     */
    public static JmapFilter allOf(JmapFilter... conditions) { return operator("AND", conditions); }

    /**
     * Uses Standard JMAP Core {@code operator: OR} (RFC 8620 §5.5).
     * @param conditions wire {@code conditions} to combine
     * @return a filter matching at least one operand
     * @throws NullPointerException for a null array or operand
     */
    public static JmapFilter anyOf(JmapFilter... conditions) { return operator("OR", conditions); }

    /**
     * Uses Standard JMAP Core {@code operator: NOT} (RFC 8620 §5.5).
     * @param conditions wire {@code conditions} to negate
     * @return a filter matching when none of the operands match
     * @throws NullPointerException for a null array or operand
     */
    public static JmapFilter noneOf(JmapFilter... conditions) { return operator("NOT", conditions); }

    /**
     * Combines filter conditions into an operator node.
     * @param name logical operator name
     * @param conditions filter operands in wire order
     * @return composite JMAP filter
     */
    private static JmapFilter operator(String name, JmapFilter[] conditions) {
        return new JmapFilter(Map.of("operator", name, "conditions",
                Arrays.stream(conditions).map(condition -> condition.wire).toList()));
    }
}
