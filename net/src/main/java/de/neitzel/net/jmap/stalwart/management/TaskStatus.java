package de.neitzel.net.jmap.stalwart.management;

import java.io.IOException;
import java.time.Instant;
import java.util.Map;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Typed read projection of Stalwart JMAP {@code x:Task.status} in the Stalwart 1.2.1 registry
 * ({@code urn:stalwart:jmap}, permission {@code sysTaskGet}).
 */
@Getter @Accessors(fluent = true)
public final class TaskStatus {
    /**
     * Stalwart {@code x:Task.status.@type} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskGet}).
     * @return status discriminator such as Pending, Retry, Stalled or Failed
     */
    private final String type;

    /**
     * Stalwart {@code x:Task.status.createdAt} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskGet}).
     * @return time the task was created, or null if absent
     */
    private final Instant createdAt;

    /**
     * Stalwart {@code x:Task.status.due} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskGet}).
     * @return next scheduled attempt of a pending or retrying task, or null if absent
     */
    private final Instant due;

    /**
     * Stalwart {@code x:Task.status.firstFailedAt} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskGet}).
     * @return time of the first failed attempt, or null if absent
     */
    private final Instant firstFailedAt;

    /**
     * Stalwart {@code x:Task.status.failedAt} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskGet}).
     * @return time of terminal failure, or null if absent
     */
    private final Instant failedAt;

    /**
     * Stalwart {@code x:Task.status.attemptNumber} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskGet}).
     * @return number of previous failed attempts for Retry or Stalled, or null if absent
     */
    private final Long attemptNumber;

    /**
     * Stalwart {@code x:Task.status.failedAttemptNumber} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskGet}).
     * @return attempt count at terminal failure, or null if absent
     */
    private final Long failedAttemptNumber;

    /**
     * Stalwart {@code x:Task.status.failureReason} (1.2.1 registry, {@code urn:stalwart:jmap},
     * {@code sysTaskGet}).
     * @return server-provided reason on failure or retry, or null if absent
     */
    private final String failureReason;

    /**
     * Decodes the selected registry properties without retaining unprojected data.
     * @param row immutable Stalwart JSON object from a verified Get page
     * @throws IOException if a projected value has an unexpected wire type
     */
    TaskStatus(Map<String, Object> row) throws IOException {
        type = Wire.text(row, "@type");
        createdAt = Wire.date(row, "createdAt");
        due = Wire.date(row, "due");
        firstFailedAt = Wire.date(row, "firstFailedAt");
        failedAt = Wire.date(row, "failedAt");
        attemptNumber = Wire.number(row, "attemptNumber");
        failedAttemptNumber = Wire.number(row, "failedAttemptNumber");
        failureReason = Wire.text(row, "failureReason");
    }
}
