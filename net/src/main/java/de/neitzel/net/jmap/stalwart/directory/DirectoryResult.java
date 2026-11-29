package de.neitzel.net.jmap.stalwart.directory;

import de.neitzel.net.jmap.core.JmapReadResult;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Typed Java view of a Stalwart registry {@code /query} or {@code /get} under {@code urn:stalwart:jmap}.
 * Includes successful and missing IDs for every confirmed chunk.
 * @param <T> allowlisted Stalwart 1.2.1 directory projection, or String for an ID scan
 */
@Accessors(fluent = true)
public final class DirectoryResult<T> {
    /**
     * Reports completeness of the underlying Java read.
     * @return terminal status distinguishing completion, cancellation, revision change and method rejection
     */
    @Getter
    private final JmapReadResult.Status status;
    /**
     * Collects confirmed Standard JMAP Core wire {@code ids} (RFC 8620 §5.5) or
     * accounts for requested IDs in Stalwart registry Get (RFC 8620 §5.1).
     * @return immutable IDs in query or request order, including confirmed missing IDs for Get
     */
    @Getter
    private final List<String> ids;
    /**
     * Reads wire {@code state} or {@code queryState} of Standard JMAP Core (RFC 8620 §§5.1, 5.5) as supplied by the registry.
     * @return opaque revision or null when the Stalwart registry omits a state
     */
    @Getter
    private final String state;
    /**
     * Reads Standard JMAP Core wire {@code notFound} for Stalwart registry Get (RFC 8620 §5.1).
     * @return immutable list of confirmed missing IDs in request order
     */
    @Getter
    private final List<String> notFound;
    /**
     * Reads Standard JMAP Core wire {@code error.type} (RFC 8620 §3.6) for a rejected registry method.
     * @return method error identifier, or null when the method returned no such error
     */
    @Getter
    private final String errorType;
    /**
     * Reads Standard JMAP Core wire {@code list} (RFC 8620 §5.1) using the selected
     * Stalwart registry type's projection under {@code urn:stalwart:jmap}.
     * @return immutable typed records indexed by wire ID in caller order, empty for Query
     */
    @Getter
    private final Map<String, T> objects;

    /**
     * Captures typed records and the underlying read status, IDs and error evidence.
     * @param raw unmodified wire read outcome
     * @param records typed objects indexed by ID
     */
    DirectoryResult(JmapReadResult raw, Map<String, T> records) {
        ids = raw.ids();
        status = raw.status();
        state = raw.state();
        notFound = raw.notFound();
        var error = raw.methodError();
        errorType = error == null ? null : (String) error.arguments().get("type");
        objects = Collections.unmodifiableMap(records);
    }

    /**
     * Decodes only confirmed wire objects and retains the partial-read evidence.
     * @param raw unmodified wire read outcome
     * @param decode converter for one confirmed row
     * @param <T> decoded record type
     * @return typed directory result
     */
    static <T> DirectoryResult<T> projectObjects(JmapReadResult raw, Function<Map<String, Object>, T> decode) {
        var records = new LinkedHashMap<String, T>();
        raw.objects().forEach((id, value) -> records.put(id, decode.apply(value)));
        return new DirectoryResult<>(raw, records);
    }
}
