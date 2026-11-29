package de.neitzel.net.jmap.core;

import de.neitzel.net.jmap.JmapInvocation;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable arguments for Standard JMAP Core {@code Foo/query}
 * ({@code urn:ietf:params:jmap:core}, RFC 8620 §5.5). The selected object type
 * defines its additional capability, filter properties and available comparators.
 */
public final class JmapQuery {
    /** Largest positive integer representable by JMAP Int. */
    static final long MAX_INT = (1L << 53) - 1;
    /** Immutable wire arguments passed to the method. */
    private final Map<String, Object> arguments;

    /**
     * Starts at position zero and omits filter, sort and total calculation.
     * @param pageSize positive requested wire {@code limit} per page (Standard JMAP Core, RFC 8620 §5.5)
     * @throws IllegalArgumentException for a nonpositive size, which cannot advance a scan
     */
    public JmapQuery(int pageSize) {
        if (pageSize <= 0) throw new IllegalArgumentException("Page size must be positive");
        arguments = Map.of("limit", pageSize, "position", 0);
    }

    /**
     * Freezes the current set of query arguments.
     * @param values query arguments to snapshot
     */
    private JmapQuery(Map<String, ?> values) {
        arguments = new JmapInvocation("Foo/query", values, "query").arguments();
    }

    /**
     * Sets wire {@code filter} for Standard JMAP Core (RFC 8620 §5.5).
     * @param condition type-specific FilterCondition or a FilterOperator with
     *                  {@code operator} and {@code conditions}. Null clears the filter
     * @return a new query holding an immutable copy of the JSON object
     * @throws IllegalArgumentException for unsupported JSON values or non-string JSON keys
     */
    public JmapQuery filter(Map<String, ?> condition) {
        return with("filter", condition);
    }

    /**
     * Sets a typed wire {@code filter} for Standard JMAP Core {@code Foo/query} (RFC 8620 §5.5).
     * @param condition composed filter, or null to clear it
     * @return a new query with the requested filter
     */
    public JmapQuery where(JmapFilter condition) {
        return with("filter", condition == null ? null : condition.wire);
    }

    /**
     * Appends a Comparator to wire {@code sort} in significance order
     * (Standard JMAP Core, RFC 8620 §5.5).
     * @param property wire {@code property} to compare for the selected type
     * @param ascending wire {@code isAscending}, true for ascending order
     * @param collation optional wire {@code collation} identifier for string ordering
     * @return a new query with the additional comparator
     * @throws NullPointerException for a null property
     */
    public JmapQuery sortBy(String property, boolean ascending, String collation) {
        var comparator = new LinkedHashMap<String, Object>();
        comparator.put("property", Objects.requireNonNull(property));
        comparator.put("isAscending", ascending);
        if (collation != null) comparator.put("collation", collation);
        var sort = new ArrayList<Object>((List<?>) arguments.getOrDefault("sort", List.of()));
        sort.add(comparator);
        return with("sort", sort);
    }

    /**
     * Uses wire {@code position} as the initial index for Standard JMAP Core
     * {@code Foo/query} (RFC 8620 §5.5). Negative indexes count backwards from the end.
     * @param index signed initial result index
     * @return a new query with position paging
     * @throws IllegalArgumentException if the index exceeds the JMAP Int range
     */
    public JmapQuery fromPosition(long index) {
        checkInt(index);
        var values = new LinkedHashMap<>(arguments);
        values.remove("anchor");
        values.remove("anchorOffset");
        values.put("position", index);
        return new JmapQuery(values);
    }

    /**
     * Locates the first page relative to wire {@code anchor} and {@code anchorOffset}
     * for Standard JMAP Core (RFC 8620 §5.5).
     * @param id existing object ID in the sorted result
     * @param offset signed distance from the anchor's index
     * @return a new query with anchor paging
     * @throws NullPointerException for a null id
     * @throws IllegalArgumentException if the offset exceeds the JMAP Int range
     */
    public JmapQuery fromAnchor(String id, long offset) {
        checkInt(offset);
        var values = new LinkedHashMap<>(arguments);
        values.remove("position");
        values.put("anchor", Objects.requireNonNull(id));
        values.put("anchorOffset", offset);
        return new JmapQuery(values);
    }

    /**
     * Sets wire {@code calculateTotal} for Standard JMAP Core (RFC 8620 §5.5).
     * @param requested whether the server should calculate the total number of matches
     * @return a new query with this setting
     */
    public JmapQuery calculateTotal(boolean requested) {
        return with("calculateTotal", requested);
    }

    /**
     * Rejects numbers outside the exact JMAP Int range.
     * @param value candidate wire integer
     * @throws IllegalArgumentException if the value exceeds the signed JMAP Int range
     */
    private static void checkInt(long value) {
        if (value < -MAX_INT || value > MAX_INT) throw new IllegalArgumentException("Outside the JMAP Int range");
    }

    /**
     * Copies the query while setting or removing one argument.
     * @param key query argument to change
     * @param value replacement value, or null to remove the argument
     * @return updated immutable query
     */
    private JmapQuery with(String key, Object value) {
        var values = new LinkedHashMap<>(arguments);
        if (value == null) values.remove(key);
        else values.put(key, value);
        return new JmapQuery(values);
    }

    /**
     * Builds the wire arguments for the first or subsequent page.
     * @param position absolute offset for subsequent pages, or null to preserve the original cursor
     * @return wire arguments with the selected offset
     */
    Map<String, Object> page(Long position) {
        var values = new LinkedHashMap<>(arguments);
        if (position != null) {
            values.remove("anchor");
            values.remove("anchorOffset");
            values.put("position", position);
        }
        return values;
    }
}
