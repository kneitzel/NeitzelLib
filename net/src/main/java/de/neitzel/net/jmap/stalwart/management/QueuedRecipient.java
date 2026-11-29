package de.neitzel.net.jmap.stalwart.management;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Typed read projection of Stalwart JMAP {@code x:QueuedRecipient} in the Stalwart 1.2.1 registry
 * ({@code urn:stalwart:jmap}, permission {@code sysQueuedMessageGet}).
 */
@Getter @Accessors(fluent = true)
public final class QueuedRecipient {
    /**
     * Stalwart {@code x:QueuedRecipient.queueName} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return delivery queue for this recipient, or null if absent
     */
    private final String queueName;

    /**
     * Stalwart {@code x:QueuedRecipient.retryDue} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return scheduled next delivery attempt for this recipient, or null if absent
     */
    private final Instant retryDue;

    /**
     * Stalwart {@code x:QueuedRecipient.retryCount} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return number of delivery attempts for this recipient, or null if absent
     */
    private final Long retryCount;

    /**
     * Stalwart {@code x:QueuedRecipient.status} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return typed recipient delivery outcome, or null if absent
     */
    private final DeliveryStatus status;

    /**
     * Decodes the selected registry properties without retaining unprojected data.
     * @param row immutable Stalwart JSON object from a verified Get page
     * @throws IOException if a projected value has an unexpected wire type
     */
    QueuedRecipient(Map<String, Object> row) throws IOException {
        queueName = Wire.text(row, "queueName");
        retryDue = Wire.date(row, "retryDue");
        retryCount = Wire.number(row, "retryCount");
        status = row.get("status") == null ? null : new DeliveryStatus(Wire.object(row.get("status"), "status"));
    }
}
