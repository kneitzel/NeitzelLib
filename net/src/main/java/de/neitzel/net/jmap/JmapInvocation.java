package de.neitzel.net.jmap;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Standard JMAP Core Invocation triple for a method call or one of its responses
 * (RFC 8620 §3.2, {@code urn:ietf:params:jmap:core}). The method's own
 * specification defines its arguments and any additional capability.
 */
@Accessors(fluent = true)
public final class JmapInvocation {
    /**
     * Reads wire position 0 of a Standard JMAP Core Invocation (RFC 8620 §3.2).
     * @return method or response name, including {@code error} for a method failure
     */
    @Getter
    private final String name;
    /**
     * Reads wire position 1 of a Standard JMAP Core Invocation (RFC 8620 §3.2).
     * @return deeply immutable named arguments or return values, including unknown properties
     */
    @Getter
    private final Map<String, Object> arguments;
    /**
     * Reads wire position 2 of a Standard JMAP Core Invocation (RFC 8620 §3.2).
     * @return call ID, shared by all responses emitted by the initiating method
     */
    @Getter
    private final String callId;

    /**
     * Constructs an immutable Invocation in wire order (RFC 8620 §3.2).
     * @param name method or response name
     * @param arguments JSON object with named method arguments or return values
     * @param callId client-provided method call ID
     * @throws IllegalArgumentException for a value outside the JSON data model
     * @throws NullPointerException for a null tuple component
     */
    public JmapInvocation(String name, Map<String, ?> arguments, String callId) {
        this.name = Objects.requireNonNull(name);
        this.arguments = JmapJson.freezeMap(arguments);
        this.callId = Objects.requireNonNull(callId);
    }

    /**
     * Constructs the Standard JMAP Core {@code ResultReference} (RFC 8620 §3.7)
     * for a top-level argument named with a leading {@code #}.
     * @param resultOf call ID of an earlier invocation
     * @param name required name of the first preceding response with the given call ID;
     *             a mismatch fails the reference even if a later implicit response has this name
     * @param path extended JSON Pointer into that response's arguments
     * @throws NullPointerException for a null reference component
     * @return immutable wire object containing {@code resultOf}, {@code name} and {@code path}
     */
    public static Map<String, String> resultReference(String resultOf, String name, String path) {
        return Map.of("resultOf", resultOf, "name", name, "path", path);
    }

    /**
     * Formats an ID-valued Standard JMAP Core creation reference (RFC 8620 §§3.3, 5.3).
     * @param creationId client-specified ID under which creation was requested
     * @throws NullPointerException for a null creation ID
     * @return wire reference beginning with {@code #}
     */
    public static String creationReference(String creationId) {
        return "#" + Objects.requireNonNull(creationId);
    }

    /**
     * Encodes the method name, arguments and call ID in protocol order.
     * @return three-element invocation tuple
     */
    List<Object> wire() {
        return List.of(name, arguments, callId);
    }
}
