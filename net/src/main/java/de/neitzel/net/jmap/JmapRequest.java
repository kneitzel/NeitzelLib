package de.neitzel.net.jmap;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Standard JMAP Core Request envelope (RFC 8620 §3.3, {@code urn:ietf:params:jmap:core}). */
public final class JmapRequest {
    private final List<String> using;
    private final List<JmapInvocation> calls;
    private final Map<String, String> createdIds;

    /**
     * Builds an immutable Standard JMAP Core request in caller-supplied processing order.
     * @param using capability URIs; Core is included automatically, duplicates are removed
     * @param calls ordered wire {@code methodCalls}
     * @param createdIds initial wire creation-ID map, null to omit it, empty to request mappings in the response
     * @throws NullPointerException for a null list, list element or key/value in the optional map
     */
    public JmapRequest(List<String> using, List<JmapInvocation> calls, Map<String, String> createdIds) {
        var capabilities = new LinkedHashSet<String>();
        capabilities.add(JmapSession.CORE);
        capabilities.addAll(using);
        this.using = List.copyOf(capabilities);
        this.calls = List.copyOf(calls);
        this.createdIds = createdIds == null ? null : Map.copyOf(createdIds);
    }

    /**
     * Reads Standard JMAP Core wire member {@code using} (RFC 8620 §3.3).
     * @return capabilities declared by this request
     */
    public List<String> using() { return using; }

    /**
     * Reads Standard JMAP Core wire member {@code methodCalls} (RFC 8620 §3.3).
     * @return method invocations in server execution order
     */
    public List<JmapInvocation> methodCalls() { return calls; }

    /**
     * Reads Standard JMAP Core wire member {@code createdIds} (RFC 8620 §3.3).
     * @return initial server-ID mappings, or null when the property is omitted
     */
    public Map<String, String> createdIds() { return createdIds; }

    /**
     * Plans independently sendable Standard JMAP Core Request envelopes in order
     * (RFC 8620 §§2, 3.3, 3.7). Calls between a reference and its producer stay
     * together. An unknown hash-prefixed value is conservatively treated as a
     * possible creation reference to an earlier invocation. This Java planning
     * operation performs no I/O. Submit the parts in order and retain each
     * result before continuing.
     * @param session Session advertising {@code maxCallsInRequest} and {@code maxSizeRequest}
     * @return immutable list of valid request envelopes
     * @throws IllegalArgumentException if a required group or envelope exceeds a limit,
     *                                  or an unresolved result reference prevents splitting
     */
    public List<JmapRequest> partition(JmapSession session) {
        return BatchPlanner.partition(this, RequestLimits.from(session));
    }

    JmapRequest withCalls(List<JmapInvocation> part) {
        return new JmapRequest(using, part, createdIds);
    }

    String json() {
        var result = new LinkedHashMap<String, Object>();
        result.put("using", using);
        result.put("methodCalls", calls.stream().map(JmapInvocation::wire).toList());
        if (createdIds != null) result.put("createdIds", createdIds);
        return JmapJson.CODEC.toJson(result);
    }
}
