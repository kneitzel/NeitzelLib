package de.neitzel.net.jmap.stalwart.directory;

import java.time.Instant;
import java.util.Set;
import java.util.Objects;

/**
 * Stalwart JMAP 1.2.1 {@code x:Domain} under {@code urn:stalwart:jmap}, requiring {@code sysDomainGet}. Models an administrative domain and its alternate DNS names.
 * Absent scalar fields remain null. Collection fields are immutable.
 * @param id wire {@code id}, domain object ID
 * @param name wire {@code name}, primary domain name
 * @param enabled wire {@code enable}, activation flag (legacy 0.16.27 uses isEnabled)
 * @param aliases wire {@code aliases}, alternate DNS names on this domain
 * @param description wire {@code description}, optional description
 * @param createdAt wire {@code createdAt}, creation time
 * @see <a href="https://github.com/stalwartlabs/stalwart/blob/v1.2.1/resources/schema/schema.json.gz">Stalwart 1.2.1 registry schema</a>
 */
public record DirectoryDomain(
        String id,
        String name,
        Boolean enabled,
        Set<String> aliases,
        String description,
        Instant createdAt) {
    /**
     * Constructs an immutable read projection of {@code x:Domain}.
     * @param id domain object ID
     * @param name primary domain name
     * @param enabled activation flag (legacy 0.16.27 uses isEnabled)
     * @param aliases alternate DNS names on this domain
     * @param description optional description
     * @param createdAt creation time
     * @throws NullPointerException if an identity, collection, collection key or collection value is null
     */
    public DirectoryDomain {
        Objects.requireNonNull(id);
        aliases = Set.copyOf(aliases);
    }

    /**
     * Reads wire {@code id} of Stalwart JMAP 1.2.1 {@code x:Domain} under {@code urn:stalwart:jmap}, requiring {@code sysDomainGet}.
     * @return domain object ID
     */
    public String id() { return id; }

    /**
     * Reads wire {@code name} of Stalwart JMAP 1.2.1 {@code x:Domain} under {@code urn:stalwart:jmap}, requiring {@code sysDomainGet}.
     * @return primary domain name
     */
    public String name() { return name; }

    /**
     * Reads wire {@code enable} of Stalwart JMAP 1.2.1 {@code x:Domain} under {@code urn:stalwart:jmap}, requiring {@code sysDomainGet}.
     * @return activation flag (legacy 0.16.27 uses isEnabled)
     */
    public Boolean enabled() { return enabled; }

    /**
     * Reads wire {@code aliases} of Stalwart JMAP 1.2.1 {@code x:Domain} under {@code urn:stalwart:jmap}, requiring {@code sysDomainGet}.
     * @return alternate DNS names on this domain
     */
    public Set<String> aliases() { return aliases; }

    /**
     * Reads wire {@code description} of Stalwart JMAP 1.2.1 {@code x:Domain} under {@code urn:stalwart:jmap}, requiring {@code sysDomainGet}.
     * @return optional description
     */
    public String description() { return description; }

    /**
     * Reads wire {@code createdAt} of Stalwart JMAP 1.2.1 {@code x:Domain} under {@code urn:stalwart:jmap}, requiring {@code sysDomainGet}.
     * @return creation time
     */
    public Instant createdAt() { return createdAt; }

    /**
     * Formats a Java diagnostic using the registry identity.
     * @return type and object identity without directory fields
     */
    @Override
    public String toString() { return "DirectoryDomain[" + id + "]"; }
}
