package de.neitzel.net.jmap.stalwart.management;

import de.neitzel.net.jmap.JmapClient;
import de.neitzel.net.jmap.JmapSession;
import de.neitzel.net.jmap.core.JmapQuery;
import de.neitzel.net.jmap.core.JmapReadResult;
import de.neitzel.net.jmap.core.JmapReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Independent Stalwart JMAP 1.2.1 management reads under {@code urn:stalwart:jmap}, using
 * the account advertised by the Session. See the
 * <a href="https://github.com/stalwartlabs/stalwart/tree/v1.2.1/resources/schema">versioned Stalwart schema</a>.
 */
public final class StalwartManagement {
    /** Reader bound to the system settings singleton. */
    private final JmapReader settings;
    /** Reader bound to registry task objects. */
    private final JmapReader tasks;
    /** Reader bound to the server's delivery queue. */
    private final JmapReader queue;

    /**
     * Binds independent Stalwart management reads to an authenticated account.
     * @param client profile transport retained by the caller
     * @param session discovered Session advertising {@code urn:stalwart:jmap}
     * @param accountId selected wire management account ID
     * @throws IllegalArgumentException if the account or Stalwart capability is unavailable
     * @throws NullPointerException if any argument is null
     */
    public StalwartManagement(JmapClient client, JmapSession session, String accountId) {
        queue = new JmapReader(client, session, accountId, "urn:stalwart:jmap", "x:QueuedMessage");
        tasks = new JmapReader(client, session, accountId, "urn:stalwart:jmap", "x:Task");
        settings = new JmapReader(client, session, accountId, "urn:stalwart:jmap", "x:SystemSettings");
    }

    /**
     * Reads {@code x:SystemSettings/get} for ID {@code singleton} with permission
     * {@code sysSystemSettingsGet} (Stalwart 1.2.1 registry, {@code urn:stalwart:jmap}).
     * @return cancellable singleton read with an independent method-error outcome
     * @throws IllegalArgumentException if the Session publishes an invalid Get limit
     */
    public ManagementRead<SystemSettings> settings() {
        return get(settings, List.of("singleton"), List.of("id", "defaultDomainId"), SystemSettings::new);
    }

    /**
     * Scans {@code x:Task/query} (Stalwart 1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskQuery}). Filter on {@code @type} to select AcmeRenewal, DkimManagement,
     * DnsManagement or DestroyAccount for domain administration.
     * @param query bounded page size and optional server filter and sort
     * @return cancellable scan of task IDs
     * @throws NullPointerException for a null query
     */
    public ManagementRead<String> queryTasks(JmapQuery query) {
        return new ManagementRead<>(tasks.query(query), JmapReadResult::ids);
    }

    /**
     * Reads projected {@code x:Task/get} objects with the domain and status fields supplied
     * by their particular variant (Stalwart 1.2.1 registry, {@code urn:stalwart:jmap}, {@code sysTaskGet}).
     * @param ids requested task IDs
     * @return cancellable read of typed tasks and any missing IDs
     * @throws NullPointerException for a null list or ID
     * @throws IllegalArgumentException if the Session publishes an invalid Get limit
     */
    public ManagementRead<Task> tasks(List<String> ids) {
        return get(tasks, ids, List.of("id", "@type", "domainId", "accountDomainId", "accountId",
                "accountName", "accountType", "due", "status"), Task::new);
    }

    /**
     * Scans {@code x:QueuedMessage/query} (Stalwart 1.2.1 registry, {@code urn:stalwart:jmap},
     * permission {@code sysQueuedMessageQuery}). Each scan runs independently of Task and Settings.
     * @param query bounded page size and optional server filter and sort
     * @return cancellable scan of queued message IDs
     * @throws NullPointerException for a null query
     */
    public ManagementRead<String> queryQueue(JmapQuery query) {
        return new ManagementRead<>(queue.query(query), JmapReadResult::ids);
    }

    /**
     * Reads {@code x:QueuedMessage/get} metadata and per-recipient outcomes (Stalwart 1.2.1 registry,
     * {@code urn:stalwart:jmap}, permission {@code sysQueuedMessageGet}). The projection omits message bodies.
     * @param ids requested message IDs
     * @return cancellable read of typed messages and any missing IDs
     * @throws NullPointerException for a null list or ID
     * @throws IllegalArgumentException if the Session publishes an invalid Get limit
     */
    public ManagementRead<QueuedMessage> queue(List<String> ids) {
        return get(queue, ids, List.of("id", "createdAt", "returnPath", "nextRetry", "size", "recipients"), QueuedMessage::new);
    }

    /**
     * Decodes one validated row of a projected Get page.
     * @param <T> projected registry object type
     */
    private interface Row<T> {
        /**
         * Creates a protocol-specific projection.
         * @param object raw projected Get row
         * @return typed object
         * @throws IOException if a field has an invalid wire type
         */
        T decode(Map<String, Object> object) throws IOException;
    }

    /**
     * Applies the common Standard JMAP reader and the Stalwart row decoder.
     * @param <T> projected object type
     * @param reader account-scoped JMAP reader
     * @param ids requested object identifiers
     * @param properties allowed wire fields
     * @param decode entity-specific projection
     * @return independently cancellable read
     */
    private static <T> ManagementRead<T> get(JmapReader reader, List<String> ids, List<String> properties, Row<T> decode) {
        return new ManagementRead<>(reader.get(ids, properties), page -> {
            var result = new ArrayList<T>();
            for (var row : page.objects().values()) result.add(decode.decode(row));
            return result;
        });
    }
}
