package de.neitzel.net.jmap.stalwart.management;

import java.io.IOException;
import java.util.Map;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Default-domain projection of the Stalwart 1.2.1 {@code x:SystemSettings/get} singleton
 * ({@code urn:stalwart:jmap}, permission {@code sysSystemSettingsGet}).
 */
@Getter @Accessors(fluent = true)
public final class SystemSettings {
    /**
     * Stalwart {@code x:SystemSettings.defaultDomainId} identifies the domain for authentication
     * and reports (1.2.1 registry, {@code urn:stalwart:jmap}, {@code sysSystemSettingsGet}).
     * @return the configured {@code x:Domain} ID, or null if absent
     */
    private final String defaultDomainId;

    /**
     * Decodes the selected registry properties without retaining unprojected data.
     * @param row immutable Stalwart JSON object from a verified Get page
     * @throws IOException if a projected value has an unexpected wire type
     */
    SystemSettings(Map<String, Object> row) throws IOException {
        defaultDomainId = Wire.text(row, "defaultDomainId");
    }
}
