package de.neitzel.net.jmap.stalwart.management;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Typed read projection of Stalwart JMAP {@code x:Task} in the Stalwart 1.2.1 registry
 * ({@code urn:stalwart:jmap}, permission {@code sysTaskGet}).
 */
@Getter @Accessors(fluent = true)
public final class Task {
    /**
     * Stalwart {@code x:Task.id} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskGet}).
     * @return opaque task ID
     */
    private final String id;

    /**
     * Stalwart {@code x:Task.@type} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskGet}).
     * @return task discriminator, including new variants
     */
    private final String type;

    /**
     * Stalwart {@code x:Task.domainId} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskGet}).
     * @return related domain ID, read from {@code accountDomainId} for DestroyAccount; null when absent
     */
    private final String domainId;

    /**
     * Stalwart {@code x:Task.accountId} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskGet}).
     * @return affected account ID for DestroyAccount, or null if absent
     */
    private final String accountId;

    /**
     * Stalwart {@code x:Task.accountName} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskGet}).
     * @return affected account name for DestroyAccount, or null if absent
     */
    private final String accountName;

    /**
     * Stalwart {@code x:Task.accountType} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskGet}).
     * @return affected account kind for DestroyAccount, or null if absent
     */
    private final String accountType;

    /**
     * Stalwart {@code x:Task.due} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskGet}).
     * @return server-scheduled task execution time, or null if absent
     */
    private final Instant due;

    /**
     * Stalwart {@code x:Task.status} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskGet}).
     * @return typed status including variant-specific timestamps and diagnostics, or null if absent
     */
    private final TaskStatus status;

    /**
     * Decodes the selected registry properties without retaining unprojected data.
     * @param row immutable Stalwart JSON object from a verified Get page
     * @throws IOException if a projected value has an unexpected wire type
     */
    Task(Map<String, Object> row) throws IOException {
        id = Wire.text(row, "id");
        type = Wire.text(row, "@type");
        domainId = Wire.text(row, "DestroyAccount".equals(type) ? "accountDomainId" : "domainId");
        accountId = Wire.text(row, "accountId");
        accountName = Wire.text(row, "accountName");
        accountType = Wire.text(row, "accountType");
        due = Wire.date(row, "due");
        status = row.get("status") == null ? null : new TaskStatus(Wire.object(row.get("status"), "status"));
    }
}
