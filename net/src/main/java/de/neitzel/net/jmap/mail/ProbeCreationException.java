package de.neitzel.net.jmap.mail;

import java.io.IOException;
import java.util.Map;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Object-level Standard JMAP Mail Email/set rejection in wire notCreated (RFC 8620 §5.3, RFC 8621
 * §4.6).
 */
@Accessors(fluent = true)
public final class ProbeCreationException extends IOException {
    /** Serialization version of this exception. */
    private static final long serialVersionUID = 1L;
    /** Immutable wire SetError associated with the rejected creation ID.
     * -- GETTER --
     * Returns the original wire SetError from Email/set (Standard JMAP Mail, {@code
     * urn:ietf:params:jmap:mail}, RFC 8620 §5.3). Additional server fields can contain sensitive
     * diagnostics.
     *
     * @return immutable error properties
     */
    @Getter
    private final Map<String, Object> details;

    /**
     * Preserves the server's definitive rejection details for the draft creation.
     * @param details server-reported error details
     */
    ProbeCreationException(Map<String, Object> details) {
        super("Server declined creation of the probe Email");
        this.details = details;
    }

    /**
     * Returns wire SetError.type from Email/set notCreated (Standard JMAP Mail, {@code
     * urn:ietf:params:jmap:mail}, RFC 8621 §4.6).
     *
     * @return server rejection identifier
     */
    public String type() {
        return (String) details.get("type");
    }
}
