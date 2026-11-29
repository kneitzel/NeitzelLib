package de.neitzel.net.jmap.core;

import de.neitzel.net.jmap.JmapInvocation;

import java.net.URI;
import java.util.*;

/**
 * A restorable Java ID index for Standard JMAP Core Changes or QueryChanges
 * (RFC 8620 §§5.2, 5.6, urn:ietf:params:jmap:core). Commit the checkpoint
 * together with any local cache changes. IDs absent from a replacement index
 * can be evicted; refreshed or updated IDs can be fetched with a projected Get.
 * @param endpoint the Session apiUrl for the source server
 * @param username the authenticated Session identity
 * @param accountId the selected wire accountId
 * @param capability the advertised object capability
 * @param objectType the JMAP data type
 * @param query the immutable filter and sort defining the query, null for the collection
 * @param state the opaque state or queryState, null when the server does not support changes
 * @param ids ordered current object IDs
 * @param updated surviving created or updated IDs, query additions, or all IDs on full refresh
 * @param fullRefresh whether this checkpoint came from a full reconciliation
 * @param recognizedCapabilities extra data capabilities participating in wire using
 */
public record JmapDeltaCheckpoint(
        URI endpoint,
        String username,
        String accountId,
        String capability,
        String objectType,
        Map<String, Object> query,
        String state,
        List<String> ids,
        List<String> updated,
        boolean fullRefresh, Set<String> recognizedCapabilities) {
    /**
     * Builds an immutable snapshot for durable consumer storage.
     * @param endpoint the Session apiUrl for the source server
     * @param username the authenticated Session identity
     * @param accountId the selected wire accountId
     * @param capability the advertised object capability
     * @param objectType the JMAP data type
     * @param query the immutable filter and sort defining the query, null for the collection
     * @param state the opaque state or queryState, null when the server does not support changes
     * @param ids ordered current object IDs
     * @param updated surviving created or updated IDs, query additions, or all IDs on full refresh
     * @param fullRefresh whether this checkpoint came from a full reconciliation
     * @param recognizedCapabilities additional data capabilities in the wire request, null for a legacy checkpoint
     * @throws NullPointerException for missing mandatory scope or ID values
     * @throws IllegalArgumentException for duplicate IDs or invalid query values
     */
    public JmapDeltaCheckpoint {
        recognizedCapabilities = recognizedCapabilities == null ? Set.of() : Set.copyOf(recognizedCapabilities);
        Objects.requireNonNull(endpoint);
        Objects.requireNonNull(username);
        Objects.requireNonNull(accountId);
        Objects.requireNonNull(capability);
        Objects.requireNonNull(objectType);
        query = query == null ? null : new JmapInvocation("check", query, "check").arguments();
        ids = List.copyOf(ids);
        updated = List.copyOf(updated);
        if (new HashSet<>(ids).size() != ids.size())
            throw new IllegalArgumentException("Duplicate checkpoint IDs");
    }

    /**
     * Restores a Standard JMAP checkpoint created without additional data capabilities (RFC 8620 §§5.2, 5.6).
     * @param endpoint Session API URL
     * @param username authenticated identity
     * @param accountId selected account
     * @param capability object capability
     * @param objectType wire object type
     * @param query immutable query scope or null for the collection
     * @param state last accepted state
     * @param ids ordered index
     * @param updated surviving records to fetch
     * @param fullRefresh whether the full index was rebuilt
     */
    public JmapDeltaCheckpoint(URI endpoint, String username, String accountId, String capability, String objectType,
            Map<String,Object> query, String state, List<String> ids, List<String> updated, boolean fullRefresh) {
        this(endpoint, username, accountId, capability, objectType, query, state, ids, updated, fullRefresh, Set.of());
    }

    /**
     * Identifies extra capability URIs that affect the visibility of records, such as Quota.types (RFC 9425).
     * @return immutable set of additional data capabilities used to construct this index
     */
    public Set<String> recognizedCapabilities() { return recognizedCapabilities; }

    /**
     * Returns the Session apiUrl for the source server for this Standard JMAP Core checkpoint (RFC 8620 §§5.2, 5.6).
     * @return the Session apiUrl for the source server
     */
    public URI endpoint() {
        return endpoint;
    }

    /**
     * Returns the authenticated Session identity for this Standard JMAP Core checkpoint (RFC 8620 §§5.2, 5.6).
     * @return the authenticated Session identity
     */
    public String username() {
        return username;
    }

    /**
     * Returns the selected wire accountId for this Standard JMAP Core checkpoint (RFC 8620 §§5.2, 5.6).
     * @return the selected wire accountId
     */
    public String accountId() {
        return accountId;
    }

    /**
     * Returns the advertised object capability for this Standard JMAP Core checkpoint (RFC 8620 §§5.2, 5.6).
     * @return the advertised object capability
     */
    public String capability() {
        return capability;
    }

    /**
     * Returns the JMAP data type for this Standard JMAP Core checkpoint (RFC 8620 §§5.2, 5.6).
     * @return the JMAP data type
     */
    public String objectType() {
        return objectType;
    }

    /**
     * Returns the immutable filter and sort defining the query, null for the collection for this Standard JMAP Core checkpoint (RFC 8620 §§5.2, 5.6).
     * @return the immutable filter and sort defining the query, null for the collection
     */
    public Map<String, Object> query() {
        return query;
    }

    /**
     * Returns the opaque state or queryState, null when the server does not support changes for this Standard JMAP Core checkpoint (RFC 8620 §§5.2, 5.6).
     * @return the opaque state or queryState, null when the server does not support changes
     */
    public String state() {
        return state;
    }

    /**
     * Returns ordered current object IDs for this Standard JMAP Core checkpoint (RFC 8620 §§5.2, 5.6).
     * @return ordered current object IDs
     */
    public List<String> ids() {
        return ids;
    }

    /**
     * Returns surviving created or updated IDs, query additions, or all IDs on full refresh for this Standard JMAP Core checkpoint (RFC 8620 §§5.2, 5.6).
     * @return surviving created or updated IDs, query additions, or all IDs on full refresh
     */
    public List<String> updated() {
        return updated;
    }

    /**
     * Returns whether this checkpoint came from a full reconciliation for this Standard JMAP Core checkpoint (RFC 8620 §§5.2, 5.6).
     * @return whether this checkpoint came from a full reconciliation
     */
    public boolean fullRefresh() {
        return fullRefresh;
    }
}
