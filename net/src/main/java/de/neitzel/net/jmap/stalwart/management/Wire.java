package de.neitzel.net.jmap.stalwart.management;

import java.io.IOException;
import java.util.Map;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;

/** Type-checks projected registry fields without including their contents in diagnostics. */
final class Wire {
    /** Starts a loopback mail server advertising the capabilities selected for this test. */
    private Wire() { }

    /**
     * Reads the original string of an optional registry field.
     * @param row object containing the field
     * @param key projected wire property name
     * @return original string, or null if absent
     * @throws IOException when the value does not match its wire type
     */
    static String text(Map<String, Object> row, String key) throws IOException {
        Object value = row.get(key);
        if (value == null || value instanceof String) return (String) value;
        throw new IOException("Invalid Stalwart field " + key);
    }

    /**
     * Reads the parsed UTC timestamp of an optional registry field.
     * @param row object containing the field
     * @param key projected wire property name
     * @return parsed UTC timestamp, or null if absent
     * @throws IOException when the value does not match its wire type
     */
    static Instant date(Map<String, Object> row, String key) throws IOException {
        String value = text(row, key);
        if (value == null) return null;
        try { return Instant.parse(value); }
        catch (DateTimeParseException invalid) { throw new IOException("Invalid Stalwart timestamp " + key); }
    }

    /**
     * Reads the nonnegative integer of an optional registry field.
     * @param row object containing the field
     * @param key projected wire property name
     * @return nonnegative integer, or null if absent
     * @throws IOException when the value does not match its wire type
     */
    static Long number(Map<String, Object> row, String key) throws IOException {
        Object value = row.get(key);
        if (value == null) return null;
        if (value instanceof BigDecimal n && n.signum() >= 0) {
            try { return n.longValueExact(); }
            catch (ArithmeticException invalid) { throw new IOException("Invalid Stalwart integer " + key); }
        }
        throw new IOException("Invalid Stalwart integer " + key);
    }

    /**
     * Verifies a nested object before decoding its child properties.
     * @param value nested wire value
     * @param key public field name for a diagnostic
     * @return immutable string-keyed JSON object validated by the standard parser
     * @throws IOException unless the value is an object
     */
    @SuppressWarnings("unchecked") // JmapInvocation already validated every JSON key and froze the object.
    static Map<String, Object> object(Object value, String key) throws IOException {
        if (value instanceof Map<?, ?> map) return (Map<String, Object>) map;
        throw new IOException("Invalid Stalwart object " + key);
    }
}
