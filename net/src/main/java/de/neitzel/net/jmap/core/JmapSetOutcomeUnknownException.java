package de.neitzel.net.jmap.core;

import java.io.IOException;

/**
 * Java transport outcome for a Standard JMAP Core write ({@code Type/set},
 * RFC 8620 §5.3) for which the client could not verify a complete response.
 * The caller should reread affected resources before deciding whether to retry.
 */
public final class JmapSetOutcomeUnknownException extends IOException {
    /** Serialization version of this exception. */
    private static final long serialVersionUID = 1L;

    /** True for the Standard JMAP Core serverPartialFail wire error. */
    private final boolean partial;

    /** Marks a Set outcome as indeterminate so the caller can reconcile the affected state. */
    JmapSetOutcomeUnknownException() {
        this(false);
    }

    /**
     * Marks a Set outcome as indeterminate so the caller can reconcile the affected state.
     * @param partial whether available evidence requires a full resynchronization
     */
    JmapSetOutcomeUnknownException(boolean partial) {
        super(partial ? "JMAP serverPartialFail: full resynchronization required" : "JMAP write outcome unknown");
        this.partial = partial;
    }

    /**
     * Identifies the Standard JMAP Core wire method error {@code serverPartialFail}
     * (RFC 8620 §3.6.2). The client must resynchronize affected data.
     * @return true when the server explicitly reports possible partial changes
     */
    public boolean requiresFullResync() {
        return partial;
    }
}
