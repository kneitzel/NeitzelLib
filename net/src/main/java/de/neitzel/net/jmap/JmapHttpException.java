package de.neitzel.net.jmap;

import java.io.IOException;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Java transport failure for an unsuccessful HTTP response to a Standard JMAP
 * request or Session GET (RFC 8620 §§2–3). The HTTP status distinguishes a
 * rejected credential (401) from insufficient permission (403). The message
 * contains only the status.
 */
@Accessors(fluent = true)
public final class JmapHttpException extends IOException {
    /** Serialization version of this exception. */
    private static final long serialVersionUID = 1L;
    /** HTTP response status accompanying the failed request.
     * -- GETTER --
     * Returns the HTTP status received from the endpoint.
     * @return HTTP response status code
     */
    @Getter
    private final int status;

    /**
     * Records a failed JMAP HTTP status without retaining a response body.
     * @param status unsuccessful response status code
     */
    JmapHttpException(int status) {
        super("JMAP HTTP status " + status);
        this.status = status;
    }
}
