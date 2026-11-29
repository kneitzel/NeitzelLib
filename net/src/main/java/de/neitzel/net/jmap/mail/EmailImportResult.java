package de.neitzel.net.jmap.mail;

import de.neitzel.net.jmap.JmapInvocation;

import java.util.Map;

/** Per-message Standard JMAP Email/import outcome (urn:ietf:params:jmap:mail, RFC 8621 §4.8). */
public final class EmailImportResult {
    /** Distinguishes server confirmation, explicit refusal and an inconclusive write response. */
    public enum Status {
        /** A response identified the created Email and its server-side representation. */
        CREATED,
        /** The server returned a method, object or request error. */
        REJECTED,
        /** Delivery of the request or acknowledgement cannot be established. */
        UNKNOWN
    }

    private final Status status;
    private final Map<String, Object> details;
    private final String state;

    /**
     * Takes an immutable snapshot of the correlated import response.
     * @param status outcome established from the response
     * @param details created object, error fields or empty map for an unknown outcome
     * @param state server's new Email state, or null when absent
     */
    EmailImportResult(Status status, Map<String, ?> details, String state) {
        this.status = status;
        this.details = new JmapInvocation("Email/import", details, "result").arguments();
        this.state = state;
    }

    /** Reads the outcome of the submitted import.
     * @return classified result of Standard Email/import */
    public Status status() {
        return status;
    }

    /** Reads Email.id from the created result (RFC 8621 §4.8).
     * @return created Email ID, null without confirmation */
    public String emailId() {
        return status == Status.CREATED ? (String) details.get("id") : null;
    }

    /** Reads the accepted Email.blobId, which can differ from the uploaded blob (RFC 8621 §4.8).
     * @return accepted MIME representation, null without confirmation */
    public String blobId() {
        return status == Status.CREATED ? (String) details.get("blobId") : null;
    }

    /** Reads the created Email.threadId (RFC 8621 §4.8).
     * @return collection-local thread ID, null without confirmation */
    public String threadId() {
        return status == Status.CREATED ? (String) details.get("threadId") : null;
    }

    /** Reads wire newState from the Email/import response (RFC 8621 §4.8).
     * @return Email collection state or null when unavailable */
    public String state() {
        return state;
    }

    /** Reads all original fields of an object-level or method-level rejection.
     * @return immutable error data including type and any existingId, empty for other outcomes */
    public Map<String, Object> error() {
        return status == Status.REJECTED ? details : Map.of();
    }
}
