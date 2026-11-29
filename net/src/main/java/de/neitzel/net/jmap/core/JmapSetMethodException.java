package de.neitzel.net.jmap.core;

import java.io.IOException;

/** Method-level rejection of a Standard JMAP Core {@code Type/set} (RFC 8620 §§3.6.2, 5.3). */
public final class JmapSetMethodException extends IOException {
    private static final long serialVersionUID = 1L;
    /** Wire method error identifier. */
    private final String type;

    JmapSetMethodException(String type) {
        super("JMAP server rejected the set method");
        this.type = type;
    }

    /**
     * Reads Standard JMAP Core wire error {@code type} (RFC 8620 §3.6.2).
     * @return the error identifier sent by the server
     */
    public String type() { return type; }

    /**
     * Classifies a failed Standard JMAP Core {@code ifInState} precondition (RFC 8620 §5.3).
     * @return true for the wire error {@code stateMismatch}
     */
    public boolean isStateMismatch() { return "stateMismatch".equals(type); }
}
