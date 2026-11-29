package de.neitzel.net.jmap.quota;

import java.math.BigDecimal;
import java.util.*;

/**
 * One Standard Quota object under urn:ietf:params:jmap:quota (RFC 9425 §4.1).
 * @param id unique quota identifier
 * @param name human-readable quota name
 * @param scope scope such as account, domain or global
 * @param resourceType measurement unit count or octets
 * @param types data types visible under the requested capabilities
 * @param used current usage in the selected resource unit
 * @param hardLimit mandatory upper limit, including zero
 * @param warnLimit optional warning threshold or null when absent
 * @param softLimit optional soft threshold or null when absent
 * @param description optional human-readable description
 */
public record Quota(
        String id,
        String name,
        String scope,
        String resourceType,
        List<String> types,
        long used,
        long hardLimit,
        Long warnLimit,
        Long softLimit,
        String description) {
    /**
     * Constructs a Standard Quota record. Numerical quotas are JMAP UnsignedInt values.
     * @param id unique quota identifier
     * @param name human-readable quota name
     * @param scope scope such as account, domain or global
     * @param resourceType measurement unit count or octets
     * @param types data types visible under the requested capabilities
     * @param used current usage in the selected resource unit
     * @param hardLimit mandatory upper limit, including zero
     * @param warnLimit optional warning threshold or null when absent
     * @param softLimit optional soft threshold or null when absent
     * @param description optional human-readable description
     * @throws IllegalArgumentException for a value outside the wire numeric range
     */
    public Quota {
        Objects.requireNonNull(id);
        Objects.requireNonNull(name);
        Objects.requireNonNull(scope);
        Objects.requireNonNull(resourceType);
        types = List.copyOf(types);
        validate(used);
        validate(hardLimit);
        if (softLimit != null) validate(softLimit);
        if (warnLimit != null) validate(warnLimit);
    }

    /**
     * Reads wire {@code id} (Standard JMAP Quota, RFC 9425 §4.1).
     * @return unique quota identifier
     */
    public String id() {
        return id;
    }

    /**
     * Reads wire {@code name} (Standard JMAP Quota, RFC 9425 §4.1).
     * @return human-readable quota name
     */
    public String name() {
        return name;
    }

    /**
     * Reads wire {@code scope} (Standard JMAP Quota, RFC 9425 §4.1).
     * @return scope such as account, domain or global
     */
    public String scope() {
        return scope;
    }

    /**
     * Reads wire {@code resourceType} (Standard JMAP Quota, RFC 9425 §4.1).
     * @return measurement unit count or octets
     */
    public String resourceType() {
        return resourceType;
    }

    /**
     * Reads wire {@code types} (Standard JMAP Quota, RFC 9425 §4.1).
     * @return data types visible under the requested capabilities
     */
    public List<String> types() {
        return types;
    }

    /**
     * Reads wire {@code used} (Standard JMAP Quota, RFC 9425 §4.1).
     * @return current usage in the selected resource unit
     */
    public long used() {
        return used;
    }

    /**
     * Reads wire {@code hardLimit} (Standard JMAP Quota, RFC 9425 §4.1).
     * @return mandatory upper limit, including zero
     */
    public long hardLimit() {
        return hardLimit;
    }

    /**
     * Reads wire {@code warnLimit} (Standard JMAP Quota, RFC 9425 §4.1).
     * @return optional warning threshold or null when absent
     */
    public Long warnLimit() {
        return warnLimit;
    }

    /**
     * Reads wire {@code softLimit} (Standard JMAP Quota, RFC 9425 §4.1).
     * @return optional soft threshold or null when absent
     */
    public Long softLimit() {
        return softLimit;
    }

    /**
     * Reads wire {@code description} (Standard JMAP Quota, RFC 9425 §4.1).
     * @return optional human-readable description
     */
    public String description() {
        return description;
    }

    /**
     * Decodes the advertised resource, type scope and limits of a quota.
     * @param row wire record being decoded
     * @return typed quota projection
     * @throws IllegalArgumentException if required quota values are missing or malformed
     */
    static Quota from(Map<String, Object> row) {
        if (!(row.get("types") instanceof List<?> types))
            throw new IllegalArgumentException("Missing Quota.types");
        return new Quota(
                (String) row.get("id"),
                (String) row.get("name"),
                (String) row.get("scope"),
                (String) row.get("resourceType"),
                types.stream().map(String.class::cast).toList(),
                number(row, "used"),
                number(row, "hardLimit"),
                number(row, "warnLimit"),
                number(row, "softLimit"),
                (String) row.get("description"));
    }

    /**
     * Reads an optional exact integer quota property.
     * @param row wire record being decoded
     * @param name numeric quota property to decode
     * @return the numeric property or null
     * @throws IllegalArgumentException if the quota value has an unexpected wire type
     * @throws ArithmeticException if the number cannot be represented as an exact long
     */
    private static Long number(Map<String, Object> row, String name) {
        Object value = row.get(name);
        if (value == null) return null;
        if (value instanceof BigDecimal n) return n.longValueExact();
        throw new IllegalArgumentException("Invalid Quota." + name);
    }

    /**
     * Rejects values outside the unsigned JMAP integer range.
     * @param value candidate quota counter
     * @throws IllegalArgumentException if the count is negative or exceeds the JMAP integer bound
     */
    private static void validate(long value) {
        if (value < 0 || value > ((1L << 53) - 1))
            throw new IllegalArgumentException("Invalid unsigned JMAP quota value");
    }
}
