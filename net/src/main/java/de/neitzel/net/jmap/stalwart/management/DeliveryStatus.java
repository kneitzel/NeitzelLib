package de.neitzel.net.jmap.stalwart.management;

import java.io.IOException;
import java.util.Map;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Typed read projection of Stalwart JMAP {@code x:QueuedRecipient.status} in the Stalwart 1.2.1 registry
 * ({@code urn:stalwart:jmap}, permission {@code sysQueuedMessageGet}).
 */
@Getter @Accessors(fluent = true)
public final class DeliveryStatus {
    /**
     * Stalwart {@code x:QueuedRecipient.status.@type} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return delivery state such as Scheduled, Completed, TemporaryFailure or PermanentFailure
     */
    private final String type;

    /**
     * Stalwart {@code x:QueuedRecipient.status.errorType} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return registry error category of a failed delivery, or null if absent
     */
    private final String errorType;

    /**
     * Stalwart {@code x:QueuedRecipient.status.errorCommand} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return SMTP command that triggered the error, or null if absent
     */
    private final String errorCommand;

    /**
     * Stalwart {@code x:QueuedRecipient.status.errorMessage} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return error diagnostic for this recipient, or null if absent
     */
    private final String errorMessage;

    /**
     * Stalwart {@code x:QueuedRecipient.status.responseCode} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return SMTP reply code, or null if absent
     */
    private final Long responseCode;

    /**
     * Stalwart {@code x:QueuedRecipient.status.responseEnhanced} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return SMTP enhanced status code, or null if absent
     */
    private final String responseEnhanced;

    /**
     * Stalwart {@code x:QueuedRecipient.status.responseHostname} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return responding remote host, or null if absent
     */
    private final String responseHostname;

    /**
     * Stalwart {@code x:QueuedRecipient.status.responseMessage} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysQueuedMessageGet}).
     * @return SMTP server reply for this recipient, or null if absent
     */
    private final String responseMessage;

    /**
     * Decodes the selected registry properties without retaining unprojected data.
     * @param row immutable Stalwart JSON object from a verified Get page
     * @throws IOException if a projected value has an unexpected wire type
     */
    DeliveryStatus(Map<String, Object> row) throws IOException {
        type = Wire.text(row, "@type");
        errorType = Wire.text(row, "errorType");
        errorCommand = Wire.text(row, "errorCommand");
        errorMessage = Wire.text(row, "errorMessage");
        responseCode = Wire.number(row, "responseCode");
        responseEnhanced = Wire.text(row, "responseEnhanced");
        responseHostname = Wire.text(row, "responseHostname");
        responseMessage = Wire.text(row, "responseMessage");
    }
}
