package de.neitzel.net.jmap;

import com.google.gson.JsonObject;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import lombok.Getter;
import lombok.experimental.Accessors;

/** Standard JMAP Core Request envelope (RFC 8620 §3.3, {@code urn:ietf:params:jmap:core}). */
@Accessors(fluent = true)
public final class JmapRequest {
    /**
     * Reads Standard JMAP Core wire member {@code using} (RFC 8620 §3.3).
     * @return capabilities declared by this request
     */
    @Getter
    private final List<String> using;
    /** Method invocations in request order.
     * -- GETTER --
     * Reads Standard JMAP Core wire member {@code methodCalls} (RFC 8620 §3.3).
     * @return method invocations in server execution order
     */
    @Getter
    private final List<JmapInvocation> methodCalls;
    /**
     * Reads Standard JMAP Core wire member {@code createdIds} (RFC 8620 §3.3).
     * @return initial server-ID mappings, or null when the property is omitted
     */
    @Getter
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
        this.methodCalls = List.copyOf(calls);
        this.createdIds = createdIds == null ? null : Map.copyOf(createdIds);
    }

    /**
     * Plans independently sendable Standard JMAP Core Request envelopes in order
     * (RFC 8620 §§2, 3.3, 3.7). Calls between a reference and its producer stay
     * together. An unknown hash-prefixed value is conservatively treated as a
     * possible creation reference to an earlier invocation. A result reference supplying
     * {@code #create} or {@code #emails} determines its creation IDs at execution time.
     * Its method stays with potential earlier and later creators of the same IDs
     * and with calls that could consume those IDs, including IDs present in the
     * initial {@code createdIds} mapping. A method that takes a result reference
     * can also receive creation-ID references within that resolved argument, so
     * it stays with possible earlier creators. {@code Core/echo} returns its
     * arguments verbatim and treats creation-ID strings as literal data. This Java planning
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

    /**
     * Checks Standard JMAP Core wire limits {@code maxCallsInRequest} and
     * {@code maxSizeRequest} before transmission (RFC 8620 §2,
     * {@code urn:ietf:params:jmap:core}). Size is measured in serialized UTF-8 octets.
     * @param session Session publishing the limits
     * @return true if this complete envelope fits both limits
     * @throws IllegalArgumentException for an invalid advertised limit
     */
    public boolean fits(JmapSession session) {
        return RequestLimits.from(session).exceeded(this) == null;
    }

    /**
     * Copies the envelope's capabilities and creation bindings for one batch.
     * @param part ordered calls retained for this envelope
     * @return request containing the supplied calls
     */
    JmapRequest withCalls(List<JmapInvocation> part) {
        return new JmapRequest(using, part, createdIds);
    }

    /**
     * Encodes the capabilities, ordered calls and optional creation bindings.
     * @return wire JSON for this envelope
     */
    String json() {
        var result = new JsonObject();
        result.add("using", JmapJson.element(using));
        result.add("methodCalls", JmapJson.element(methodCalls.stream().map(JmapInvocation::wire).toList()));
        if (createdIds != null) result.add("createdIds", JmapJson.element(createdIds));
        return JmapJson.CODEC.toJson(result);
    }
}
