package de.neitzel.net.jmap.core;

import java.io.IOException;

/**
 * Java transport outcome for a Standard JMAP Core write ({@code Type/set},
 * RFC 8620 §5.3) for which the client could not verify a complete response.
 * The caller should reread affected resources before deciding whether to retry.
 */
public final class JmapSetOutcomeUnknownException extends IOException {
    private static final long serialVersionUID = 1L;

    JmapSetOutcomeUnknownException() {
        super("JMAP write outcome unknown");
    }
}
