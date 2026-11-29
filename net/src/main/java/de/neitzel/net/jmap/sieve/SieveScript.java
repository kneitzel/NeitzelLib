package de.neitzel.net.jmap.sieve;

import java.util.Objects;

/**
 * Standard JMAP SieveScript metadata (RFC 9661 §2.1).
 *
 * @param id wire script ID in this account
 * @param name nullable user-visible script name
 * @param blobId wire blob ID for downloading the script octets
 * @param isActive server-set flag indicating the script filters incoming messages
 */
public record SieveScript(String id, String name, String blobId, boolean isActive) {

    /**
     * Creates an immutable view of the server-set script metadata.
     *
     * @param id wire script ID in this account
     * @param name nullable user-visible script name
     * @param blobId wire blob ID for downloading the script octets
     * @param isActive server-set flag indicating the script filters incoming messages
     * @throws NullPointerException for a missing script or blob ID
     */
    public SieveScript {
        Objects.requireNonNull(id);
        Objects.requireNonNull(blobId);
    }

    /**
     * Reads the id component for Standard JMAP SieveScript (RFC 9661).
     *
     * @return wire script ID in this account
     */
    @Override
    public String id() {
        return id;
    }

    /**
     * Reads the name component for Standard JMAP SieveScript (RFC 9661).
     *
     * @return nullable user-visible script name
     */
    @Override
    public String name() {
        return name;
    }

    /**
     * Reads the blobId component for Standard JMAP SieveScript (RFC 9661).
     *
     * @return wire blob ID for downloading the script octets
     */
    @Override
    public String blobId() {
        return blobId;
    }

    /**
     * Reads the isActive component for Standard JMAP SieveScript (RFC 9661).
     *
     * @return server-set flag indicating the script filters incoming messages
     */
    @Override
    public boolean isActive() {
        return isActive;
    }
}
