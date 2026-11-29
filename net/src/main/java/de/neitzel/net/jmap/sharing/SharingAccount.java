package de.neitzel.net.jmap.sharing;

import de.neitzel.net.jmap.*;
import de.neitzel.net.jmap.core.*;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import lombok.Getter;
import lombok.experimental.Accessors;

/** Read-only Standard JMAP Principal and ShareNotification access for one selected account (RFC 9670 §§1.5, 2, 3). */
@Accessors(fluent = true)
public final class SharingAccount {
    /** Standard JMAP capability required for both object types (RFC 9670 §1.5.1). */
    public static final String CAPABILITY = "urn:ietf:params:jmap:principals";

    /** Principal ID of the current user.
     * -- GETTER --
     * Reads currentUserPrincipalId from this account's Standard JMAP principals capability.
     * @return principal ID of the authenticated user in this account, or null (RFC 9670 §1.5.1)
     */
    @Getter
    private final String currentUserPrincipalId;
    /** Reader bound to Principal objects in this account. */
    private final JmapReader principals;
    /** Reader bound to the sharing notification collection. */
    private final JmapReader notifications;
    /** Synchronization binding for ShareNotification changes.
     * -- GETTER --
     * Synchronizes Standard ShareNotification changes and queryChanges with account-bound checkpoints (RFC 9670 §§3.2, 3.5).
     * @return ID synchronizer; pass updated IDs to notifications for the actual record data
     */
    @Getter
    private final JmapDeltaSync notificationChanges;

    /**
     * Selects the account containing Principal and ShareNotification data; shared objects can belong to other accounts.
     * @param client authenticated transport
     * @param session discovered Session (RFC 8620 §2)
     * @param accountId explicit principal account ID, independent of any objectAccountId
     * @throws IllegalArgumentException when the selected account or Session lacks the principals capability
     */
    public SharingAccount(JmapClient client, JmapSession session, String accountId) {
        if (!session.capabilities().containsKey(CAPABILITY))
            throw new IllegalArgumentException("Session does not advertise " + CAPABILITY);
        principals = new JmapReader(client, session, accountId, CAPABILITY, "Principal");
        notifications = new JmapReader(client, session, accountId, CAPABILITY, "ShareNotification");
        notificationChanges = new JmapDeltaSync(client, session, accountId, CAPABILITY, "ShareNotification");
        currentUserPrincipalId =
                (String)
                        session.accounts()
                                .get(accountId)
                                .capabilities()
                                .get(CAPABILITY)
                                .get("currentUserPrincipalId");
    }

    /**
     * Resolves explicit Principal IDs using Standard Principal/get (RFC 9670 §2.1).
     * @param ids wire IDs within the selected principal account
     * @return typed data with missing IDs and method errors distinguished as returned by the server
     */
    public CompletableFuture<JmapRecords<Principal>> principals(List<String> ids) {
        return JmapRecords.project(principals.get(ids, null), Principal::new);
    }

    /**
     * Searches Standard JMAP Principal records (RFC 9670 §2.4).
     * @param query filter, sort and page size, for example filter type=group
     * @return cancellable scan of matching principal IDs
     */
    public JmapRead queryPrincipals(JmapQuery query) {
        return principals.query(query);
    }

    /**
     * Retrieves sharing changes using Standard ShareNotification/get (RFC 9670 §3.1).
     * @param ids notification IDs in the selected account
     * @return typed notifications plus original notFound and method error metadata
     */
    public CompletableFuture<JmapRecords<ShareNotification>> notifications(List<String> ids) {
        return JmapRecords.project(notifications.get(ids, null), ShareNotification::new);
    }

    /**
     * Scans Standard ShareNotification/query (RFC 9670 §3.4).
     * @param query filters, order and page size
     * @return cancellable scan of notification IDs
     */
    public JmapRead queryNotifications(JmapQuery query) {
        return notifications.query(query);
    }

}
