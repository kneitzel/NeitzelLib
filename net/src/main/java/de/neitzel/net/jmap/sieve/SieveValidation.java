package de.neitzel.net.jmap.sieve;

import java.util.Objects;

/**
 * Standard JMAP SieveScript/validate response (RFC 9661 §2.6).
 *
 * @param status content validation or method-level outcome
 * @param type wire error type, null for valid content
 * @param description optional server diagnostic, potentially including the script line number
 */
public record SieveValidation(Status status, String type, String description) {

    /** Categories of Standard SieveScript/validate outcomes. */
    public enum Status {
        /** The server explicitly returned a null error for this blob. */
        VALID,
        /** The server returned an invalidSieve SetError for the content. */
        INVALID,
        /** The method was rejected before a content verdict. */
        REJECTED
    }

    /**
     * Preserves the distinction between a syntax diagnostic and method rejection.
     *
     * @param status content validation or method-level outcome
     * @param type wire error type, null for valid content
     * @param description optional server diagnostic, potentially including the script line number
     * @throws IllegalArgumentException for contradicting status and wire error type
     * @throws NullPointerException if status is missing
     */
    public SieveValidation {
        Objects.requireNonNull(status);
        if ((status == Status.VALID) != (type == null)
                || (status == Status.INVALID && !"invalidSieve".equals(type)))
            throw new IllegalArgumentException("Inconsistent Sieve validation outcome");
    }

    /**
     * Reads the status component for Standard JMAP SieveScript (RFC 9661).
     *
     * @return content validation or method-level outcome
     */
    @Override
    public Status status() {
        return status;
    }

    /**
     * Reads the type component for Standard JMAP SieveScript (RFC 9661).
     *
     * @return wire error type, null for valid content
     */
    @Override
    public String type() {
        return type;
    }

    /**
     * Reads the description component for Standard JMAP SieveScript (RFC 9661).
     *
     * @return optional server diagnostic, potentially including the script line number
     */
    @Override
    public String description() {
        return description;
    }
}
