package de.neitzel.net.jmap.stalwart.directory;

import de.neitzel.net.jmap.core.JmapReadResult;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Typed Java view of a Stalwart registry {@code /get} under {@code urn:stalwart:jmap}.
 * Includes successful and missing IDs for every confirmed chunk.
 * @param <T> allowlisted Stalwart 1.2.1 directory projection
 */
public final class DirectoryResult<T> {
    private final JmapReadResult.Status status;
    private final String state;
    private final List<String> notFound;
    private final String errorType;
    private final Map<String, T> objects;

    DirectoryResult(JmapReadResult raw, Function<Map<String, Object>, T> decode) {
        status = raw.status();
        state = raw.state();
        notFound = raw.notFound();
        var error = raw.methodError();
        errorType = error == null ? null : (String) error.arguments().get("type");
        var records = new LinkedHashMap<String, T>();
        raw.objects().forEach((id, value) -> records.put(id, decode.apply(value)));
        objects = Collections.unmodifiableMap(records);
    }

    /**
     * Reports completeness of the underlying Java read.
     * @return terminal status distinguishing completion, cancellation, revision change and method rejection
     */
    public JmapReadResult.Status status() { return status; }

    /**
     * Reads wire {@code state} of Standard JMAP Core Get (RFC 8620 §5.1) as supplied by the registry.
     * @return opaque revision or null when the Stalwart registry omits a state
     */
    public String state() { return state; }

    /**
     * Reads Standard JMAP Core wire {@code notFound} for Stalwart registry Get (RFC 8620 §5.1).
     * @return immutable list of confirmed missing IDs in request order
     */
    public List<String> notFound() { return notFound; }

    /**
     * Reads Standard JMAP Core wire {@code error.type} (RFC 8620 §3.6) for a rejected registry method.
     * @return method error identifier, or null when the method returned no such error
     */
    public String errorType() { return errorType; }

    /**
     * Reads Standard JMAP Core wire {@code list} (RFC 8620 §5.1) using the selected
     * Stalwart registry type's projection under {@code urn:stalwart:jmap}.
     * @return immutable typed records indexed by wire ID in caller order
     */
    public Map<String, T> objects() { return objects; }
}
