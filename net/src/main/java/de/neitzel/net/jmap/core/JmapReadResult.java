package de.neitzel.net.jmap.core;

import de.neitzel.net.jmap.JmapInvocation;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable Java result of a paged Standard JMAP Core {@code Foo/query} or
 * {@code Foo/get} ({@code urn:ietf:params:jmap:core}, RFC 8620 §§5.1, 5.5).
 * A partial result contains only validated pages belonging to the same observed state.
 */
public final class JmapReadResult {
    /** Java completion reason for a read of Standard JMAP Core object methods. */
    public enum Status {
        /** The query reached its end or Get accounted for every requested ID. */
        COMPLETE,
        /** The caller cancelled before the load finished. */
        CANCELLED,
        /** A query repeated IDs or returned an unexpected position. */
        NO_PROGRESS,
        /** The pages reported different states. Reload or synchronize before using a complete view. */
        STATE_CHANGED,
        /** The server returned wire method {@code error} (Standard JMAP Core, RFC 8620 §3.6). */
        METHOD_ERROR
    }

    private final Status status;
    private final List<String> ids;
    private final Map<String, Map<String, Object>> objects;
    private final List<String> notFound;
    private final String state;
    private final JmapInvocation methodError;

    JmapReadResult(Status status, List<String> ids, Map<String, Map<String, Object>> objects,
                   List<String> notFound, String state, JmapInvocation methodError) {
        this.status = status;
        this.ids = List.copyOf(ids);
        this.objects = Collections.unmodifiableMap(new LinkedHashMap<>(objects));
        this.notFound = List.copyOf(notFound);
        this.state = state;
        this.methodError = methodError;
    }

    /**
     * Reports how this Java read operation ended.
     * @return completion reason for interpreting the accumulated pages
     */
    public Status status() { return status; }

    /**
     * Reads Standard JMAP Core {@code ids} across query pages (RFC 8620 §5.5).
     * For Get this is the ordered subset of requested IDs accounted for by completed chunks.
     * @return immutable IDs in query or caller order, including missing IDs for Get
     */
    public List<String> ids() { return ids; }

    /**
     * Indexes Standard JMAP Core {@code list} from Get by wire {@code id} (RFC 8620 §5.1).
     * @return immutable projected JSON objects in request order (empty for Query)
     */
    public Map<String, Map<String, Object>> objects() { return objects; }

    /**
     * Collects Standard JMAP Core {@code notFound} from Get (RFC 8620 §5.1).
     * @return missing requested IDs in request order (empty for Query)
     */
    public List<String> notFound() { return notFound; }

    /**
     * Reads Standard JMAP Core {@code queryState} for Query or {@code state} for
     * Get (RFC 8620 §§5.1, 5.5). The former belongs to the query, the latter to the type.
     * @return opaque state of accepted pages, null before the first page or for extensions omitting state
     */
    public String state() { return state; }

    /**
     * Reads a Standard JMAP Core {@code error} invocation (RFC 8620 §3.6).
     * @return original method error with its wire {@code type} and details, null for other outcomes
     */
    public JmapInvocation methodError() { return methodError; }
}
