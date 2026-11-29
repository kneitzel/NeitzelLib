package de.neitzel.net.jmap;

import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.Map;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Standard JMAP Core request-level problem (RFC 8620 §3.6.1, RFC 7807).
 * The server rejected the envelope as a whole. The exception message contains
 * only the HTTP status. Problem properties are server data and may be sensitive.
 */
@Accessors(fluent = true)
public final class JmapRequestException extends IOException {
    /** Serialization version of this exception. */
    private static final long serialVersionUID = 1L;
    /** HTTP response status accompanying the failed request.
     * -- GETTER --
     * Reads the HTTP status accompanying the Standard JMAP Core problem (RFC 8620 §3.6.1).
     * @return HTTP transport status
     */
    @Getter
    private final int status;
    /** Wire problem type URI reference (RFC 7807 §3.1).
     * -- GETTER --
     * Reads Standard JMAP Core problem member {@code type} (RFC 8620 §3.6.1, RFC 7807 §3.1).
     * @return problem type URI reference, defaulting to {@code about:blank}
     */
    @Getter
    private final String type;
    /** Immutable copy of the wire problem document (RFC 8620 §3.6.1).
     * -- GETTER --
     * Reads the Standard JMAP Core problem document (RFC 8620 §3.6.1), including
     * server extensions such as {@code limit}.
     * @return immutable server-supplied problem fields; never log them indiscriminately
     */
    @Getter
    private final Map<String, Object> properties;

    /**
     * Captures the HTTP status and structured JMAP problem details.
     * @param status unsuccessful HTTP response status
     * @param type problem-details type URI
     * @param properties members of the problem-details response
     */
    private JmapRequestException(int status, String type, Map<String, Object> properties) {
        super("JMAP request rejected with HTTP status " + status);
        this.status = status;
        this.type = type;
        this.properties = properties;
    }

    /**
     * Classifies a failed response by its media type and problem document.
     * @param status unsuccessful HTTP response code
     * @param contentType response Content-Type header
     * @param text response body to classify
     * @return structured JMAP rejection or HTTP status failure
     */
    static IOException from(int status, String contentType, String text) {
        String media = contentType.split(";", 2)[0].strip();
        boolean problemMedia = "application/problem+json".equalsIgnoreCase(media);
        if (problemMedia || "application/json".equalsIgnoreCase(media)) {
            try {
                var object = JmapJson.CODEC.fromJson(text, JsonObject.class);
                String type = object.has("type") ? JmapJson.string(object.get("type")) : "about:blank";
                if (problemMedia || type.startsWith("urn:ietf:params:jmap:error:")) {
                    return new JmapRequestException(status, type, JmapJson.map(object, JmapJson::value));
                }
            } catch (RuntimeException malformed) {
                // The HTTP status still describes the failure when a proxy replaces the body.
            }
        }
        return new JmapHttpException(status);
    }
}
