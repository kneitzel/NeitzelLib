package de.neitzel.net.jmap;

import java.io.IOException;

/**
 * Java transport failure for an unsuccessful HTTP response to a Standard JMAP
 * request or Session GET (RFC 8620 §§2–3). The HTTP status distinguishes a
 * rejected credential (401) from insufficient permission (403). The message
 * contains only the status.
 */
public final class JmapHttpException extends IOException {
    private static final long serialVersionUID = 1L;
    /** HTTP response status accompanying the failed request. */
    private final int status;

    JmapHttpException(int status) {
        super("JMAP HTTP status " + status);
        this.status = status;
    }

    /**
     * Returns the HTTP status received from the endpoint.
     * @return HTTP response status code
     */
    public int status() {
        return status;
    }
}
