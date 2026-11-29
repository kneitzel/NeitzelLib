package de.neitzel.net.jmap.stalwart.directory;

import java.util.Objects;

/**
 * Stalwart 1.2.1 {@code x:Domain/get}, capability {@code urn:stalwart:jmap}, permission
 * {@code sysDomainGet}. Holds the server-generated DNS publication proposal. Reading the
 * proposal does not query public DNS or modify a zone.
 * @param id server-assigned domain ID
 * @param name primary domain name, null when absent
 * @param zoneFile public zone-file text, null when absent and empty when explicitly returned empty
 * @see <a href="https://github.com/stalwartlabs/stalwart/blob/v1.2.1/resources/schema/schema_oss.json.gz">Stalwart 1.2.1 x:Domain/DomainZone schema</a>
 */
public record DomainZone(String id, String name, String zoneFile) {
    /**
     * Creates the Stalwart domain projection.
     * @param id registry ID
     * @param name primary DNS name, possibly absent
     * @param zoneFile generated proposal, possibly absent
     * @throws NullPointerException if the registry ID is null
     */
    public DomainZone { Objects.requireNonNull(id); }

    /**
     * Reads Stalwart {@code x:Domain.id}.
     * @return registry ID
     */
    @Override public String id() { return id; }

    /**
     * Reads Stalwart {@code x:Domain.name}.
     * @return primary DNS name or null
     */
    @Override public String name() { return name; }

    /**
     * Reads Stalwart {@code x:Domain.dnsZoneFile}; this field is generated on demand.
     * @return unmodified public DNS proposal or null when absent
     */
    @Override public String zoneFile() { return zoneFile; }
}
