package de.neitzel.net.jmap.sieve;

import de.neitzel.net.jmap.core.JmapSetResult;

import java.util.Objects;

/**
 * Standard JMAP activation evidence from SieveScript/set and an independent Get (RFC 9661
 * §§2.3–2.4).
 *
 * @param reply classification of the Set response independently of the later Get
 * @param acknowledgement object-wise SetResponse including implicit updates, null if unavailable
 * @param rejectionType method error type or HTTP status for a definite rejection, otherwise null
 * @param readback subsequent complete Get, null when the actual state could not be determined
 */
public record SieveActivation(
        Reply reply, JmapSetResult acknowledgement, String rejectionType, SieveScripts readback) {

    /** Evidence available for the Standard JMAP SieveScript/set dispatch. */
    public enum Reply {
        /**
         * The server returned a correlated SetResponse; a nonexistent activation ID may be ignored.
         */
        ACKNOWLEDGED,
        /** The server explicitly rejected the request. */
        REJECTED,
        /** The server may have changed state without providing a conclusive response. */
        UNKNOWN
    }

    /**
     * Combines the dispatch evidence and independent readback.
     *
     * @param reply classification of the Set response independently of the later Get
     * @param acknowledgement object-wise SetResponse including implicit updates, null if
     *     unavailable
     * @param rejectionType method error type or HTTP status for a definite rejection, otherwise
     *     null
     * @param readback subsequent complete Get, null when the actual state could not be determined
     * @throws IllegalArgumentException for contradictory acknowledgement or rejection evidence
     * @throws NullPointerException for a missing reply classification
     */
    public SieveActivation {
        Objects.requireNonNull(reply);
        if ((reply == Reply.ACKNOWLEDGED) != (acknowledgement != null)
                || (reply == Reply.REJECTED) != (rejectionType != null))
            throw new IllegalArgumentException("Inconsistent Sieve activation evidence");
    }

    /**
     * Reads the reply component for Standard JMAP SieveScript (RFC 9661).
     *
     * @return classification of the Set response independently of the later Get
     */
    @Override
    public Reply reply() {
        return reply;
    }

    /**
     * Reads the acknowledgement component for Standard JMAP SieveScript (RFC 9661).
     *
     * @return object-wise SetResponse including implicit updates, null if unavailable
     */
    @Override
    public JmapSetResult acknowledgement() {
        return acknowledgement;
    }

    /**
     * Reads the rejectionType component for Standard JMAP SieveScript (RFC 9661).
     *
     * @return method error type or HTTP status for a definite rejection, otherwise null
     */
    @Override
    public String rejectionType() {
        return rejectionType;
    }

    /**
     * Reads the readback component for Standard JMAP SieveScript (RFC 9661).
     *
     * @return subsequent complete Get, null when the actual state could not be determined
     */
    @Override
    public SieveScripts readback() {
        return readback;
    }
}
