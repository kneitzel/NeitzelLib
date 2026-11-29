package de.neitzel.net.jmap.quota;

import de.neitzel.net.jmap.JmapClient;
import de.neitzel.net.jmap.JmapSession;
import de.neitzel.net.jmap.core.*;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import lombok.Getter;
import lombok.experimental.Accessors;

/** Standard JMAP Quota/get and Quota/query for one account (RFC 9425 §§4.2, 4.4). */
@Accessors(fluent = true)
public final class QuotaAccount {
    /** Standard Quota capability URI published by the Session and selected account (RFC 9425 §2.1). */
    public static final String CAPABILITY = "urn:ietf:params:jmap:quota";

    /** Core reader bound to this account and type. */
    private final JmapReader reader;
    /** Delta reader bound to this account's quota objects.
     * -- GETTER --
     * Supplies Standard Quota/changes and Quota/queryChanges with the same recognized
     * data types as Get (RFC 9425 §§4.3, 4.5). Synchronizes object or ordered query IDs.
     * @return account-bound checkpoint/reconciliation client
     */
    @Getter
    private final JmapDeltaSync synchronization;

    /**
     * Selects an account and the data capabilities whose objects should be visible in quotas.
     * The server filters Quota.types using the requested capabilities under RFC 9425 §4.1.
     * @param client authenticated transport
     * @param session discovered Standard JMAP Session
     * @param accountId selected wire accountId
     * @param recognized additional account capability URIs for the data types understood by the caller
     * @throws IllegalArgumentException if the account or any requested capability is unavailable
     */
    public QuotaAccount(
            JmapClient client, JmapSession session, String accountId, List<String> recognized) {
        if (!session.capabilities().containsKey(CAPABILITY)
                || !session.capabilities().keySet().containsAll(recognized))
            throw new IllegalArgumentException("Quota or recognized data capability not advertised by the Session");
        synchronization = new JmapDeltaSync(client, session, accountId, CAPABILITY, "Quota", recognized);
        reader = new JmapReader(client, session, accountId, CAPABILITY, "Quota", recognized);
    }

    /**
     * Reads typed Standard JMAP Quota records; explicit IDs respect the Session's Get limits (RFC 9425 §4.2).
     * @param ids wire quota IDs, null for all visible resources
     * @return cancellable future with typed records and original Get outcome
     */
    public CompletableFuture<QuotaResult> get(List<String> ids) {
        var read = ids == null ? reader.getAll(null) : reader.get(ids, null);
        var future = read.result().thenApply(QuotaResult::new).toCompletableFuture();
        future.whenComplete(
                (v, e) -> {
                    if (future.isCancelled()) read.cancel();
                });
        return future;
    }

    /**
     * Scans Standard Quota/query (RFC 9425 §4.4) with filter keys name, scope,
     * resourceType and type. Standard sort keys include name and used.
     * @param query caller-selected filters, sorting and page size
     * @return cancellable operation producing wire quota IDs
     */
    public JmapRead query(JmapQuery query) {
        return reader.query(query);
    }

}
