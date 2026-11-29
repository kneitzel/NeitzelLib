package de.neitzel.net.jmap;

import java.util.Objects;

/**
 * Metadata for a binary transfer under Standard JMAP Core
 * ({@code urn:ietf:params:jmap:core}, RFC 8620 §§6.1–6.2).
 * @param accountId account in which the blob was accessed
 * @param blobId opaque account-scoped blob identifier
 * @param type media type of this transfer
 * @param size transferred length in octets
 */
public record JmapBlob(String accountId, String blobId, String type, long size) {
    /**
     * Constructs immutable metadata for the completed Standard JMAP transfer.
     * @param accountId wire {@code accountId}, selected account
     * @param blobId wire {@code blobId}, binary data identifier
     * @param type wire {@code type}, media type
     * @param size wire {@code size}, length in octets
     * @throws IllegalArgumentException if an identifier or type is blank, or size is negative
     * @throws NullPointerException if a string is null
     */
    public JmapBlob {
        if (Objects.requireNonNull(accountId).isBlank() || Objects.requireNonNull(blobId).isBlank()
                || Objects.requireNonNull(type).isBlank() || size < 0) {
            throw new IllegalArgumentException("Invalid JMAP blob metadata");
        }
    }

    /**
     * Reads Standard JMAP Core wire field {@code accountId} (RFC 8620 §6.1).
     * @return the account that owns this reference
     */
    public String accountId() { return accountId; }

    /**
     * Reads Standard JMAP Core wire field {@code blobId} (RFC 8620 §6.1).
     * @return the immutable binary object's identifier
     */
    public String blobId() { return blobId; }

    /**
     * Reads Standard JMAP Core wire field {@code type} or the download Content-Type (RFC 8620 §6).
     * @return the media type for this transfer
     */
    public String type() { return type; }

    /**
     * Reads Standard JMAP Core wire field {@code size} or the received octet count (RFC 8620 §6).
     * @return actual transfer size in octets
     */
    public long size() { return size; }
}
