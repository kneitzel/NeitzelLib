package de.neitzel.net.jmap.stalwart.management;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Typed read projection of Stalwart JMAP {@code x:QueuedMessage} in the Stalwart 1.2.1 registry
 * ({@code urn:stalwart:jmap}, permission {@code sysQueuedMessageGet}).
 */
@Getter @Accessors(fluent = true)
public final class QueuedMessage {
    /**
     * Stalwart {@code x:QueuedMessage.id} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return opaque queued message ID
     */
    private final String id;

    /**
     * Stalwart {@code x:QueuedMessage.returnPath} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return SMTP envelope sender including the empty reverse path, or null if absent
     */
    private final String returnPath;

    /**
     * Stalwart {@code x:QueuedMessage.createdAt} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return queue insertion time, or null if absent
     */
    private final Instant createdAt;

    /**
     * Stalwart {@code x:QueuedMessage.nextRetry} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return next scheduled message-level delivery attempt, or null if absent
     */
    private final Instant nextRetry;

    /**
     * Stalwart {@code x:QueuedMessage.size} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return message size in octets, or null if absent
     */
    private final Long size;

    /**
     * Stalwart {@code x:QueuedMessage.recipients} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return immutable per-recipient evidence keyed by envelope address, or null if absent
     */
    private final Map<String, QueuedRecipient> recipients;

    /**
     * Decodes the selected registry properties without retaining unprojected data.
     * @param row immutable Stalwart JSON object from a verified Get page
     * @throws IOException if a projected value has an unexpected wire type
     */
    QueuedMessage(Map<String, Object> row) throws IOException {
        id = Wire.text(row, "id");
        returnPath = Wire.text(row, "returnPath");
        createdAt = Wire.date(row, "createdAt");
        nextRetry = Wire.date(row, "nextRetry");
        size = Wire.number(row, "size");
        recipients = decodeRecipients(row.get("recipients"));
    }

    /**
     * Preserves recipient addresses as distinct dictionary keys while projecting their delivery evidence.
     * @param value raw recipients dictionary or null
     * @return immutable address-indexed recipients or null if absent
     * @throws IOException if an entry does not match the registry type
     */
    private static Map<String, QueuedRecipient> decodeRecipients(Object value) throws IOException {
        if (value == null) return null;
        var result = new java.util.LinkedHashMap<String, QueuedRecipient>();
        for (var entry : Wire.object(value, "recipients").entrySet()) {
            result.put(entry.getKey(), new QueuedRecipient(Wire.object(entry.getValue(), "recipients")));
        }
        return java.util.Collections.unmodifiableMap(result);
    }
}
