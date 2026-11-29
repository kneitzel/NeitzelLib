package de.neitzel.net.jmap.stalwart.management;

import de.neitzel.net.jmap.stalwart.directory.DirectoryReference;

import java.util.List;
import java.util.Objects;

/**
 * Outcome for a single Stalwart 1.2.1 {@code urn:stalwart:jmap} registry write.
 * Registry /set may omit RFC 8620 revision fields. Reconcile an uncertain
 * result by reading the same object from the original profile.
 * @param status the classified outcome of this single registry write
 * @param id the affected wire ID, including the server-assigned ID on creation, or null when unavailable
 * @param code the wire error type or local refusal reason, or null on success
 * @param links ordered wire linkedObjects with canonical JMAP type and reported ID, including inaccessible targets
 */
public record RegistryWriteResult(
        Status status, String id, String code, List<DirectoryReference> links) {
    /**
     * Copies ordered Stalwart 1.2.1 linked object references.
     * @param status the classified outcome of this single registry write
     * @param id the affected wire ID, including the server-assigned ID on creation, or null when unavailable
     * @param code the wire error type or local refusal reason, or null on success
     * @param links ordered wire linkedObjects with canonical JMAP type and reported ID, including inaccessible targets
     * @throws NullPointerException for a null status, link list or link
     */
    public RegistryWriteResult {
        Objects.requireNonNull(status);
        links = List.copyOf(links);
    }

    /**
     * Returns the classified outcome of this single registry write for Stalwart 1.2.1 registry /set.
     * @return the classified outcome of this single registry write
     */
    public Status status() {
        return status;
    }

    /**
     * Returns the affected wire ID, including the server-assigned ID on creation, or null when unavailable for Stalwart 1.2.1 registry /set.
     * @return the affected wire ID, including the server-assigned ID on creation, or null when unavailable
     */
    public String id() {
        return id;
    }

    /**
     * Returns the wire error type or local refusal reason, or null on success for Stalwart 1.2.1 registry /set.
     * @return the wire error type or local refusal reason, or null on success
     */
    public String code() {
        return code;
    }

    /**
     * Returns ordered wire linkedObjects with canonical JMAP type and reported ID, including inaccessible targets for Stalwart 1.2.1 registry /set.
     * @return ordered wire linkedObjects with canonical JMAP type and reported ID, including inaccessible targets
     */
    public List<DirectoryReference> links() {
        return links;
    }

    /** Java classification of the Stalwart 1.2.1 registry operation. */
    public enum Status {
        /** The server acknowledged the requested change. */
        APPLIED,
        /** A client capability, permission or field-contract gate prevented transmission. */
        REFUSED,
        /** A server method, HTTP or object error rejected the requested change. */
        REJECTED,
        /** Server-side application is inconclusive; reread before taking further action. */
        UNKNOWN
    }
}
