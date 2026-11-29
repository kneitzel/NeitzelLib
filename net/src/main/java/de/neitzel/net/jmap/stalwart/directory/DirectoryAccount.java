package de.neitzel.net.jmap.stalwart.directory;

import java.time.Instant;
import java.util.Set;
import java.util.Map;
import java.util.Objects;

/**
 * Stalwart JMAP 1.2.1 {@code x:Account} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet}. Models a User, Group, Resource or future account variant.
 * An omitted or null field remains null. An empty collection represents a confirmed empty
 * server field. Present collections are immutable.
 * @param id wire {@code id}, account object ID
 * @param variant wire {@code @type}, wire discriminator, including unknown variants
 * @param name wire {@code name}, local account name
 * @param emailAddress wire {@code emailAddress}, primary email address reported by the server
 * @param domain wire {@code domainId}, primary domain reference
 * @param description wire {@code description}, optional description
 * @param createdAt wire {@code createdAt}, creation time
 * @param groups wire {@code memberGroupIds}, group account references on a User
 * @param aliases wire {@code aliases}, embedded aliases by their original storage key
 * @param kind wire {@code kind}, Resource kind, such as room or equipment
 * @param delegates wire {@code delegateIds}, delegate user account references on a Resource
 * @see <a href="https://github.com/stalwartlabs/stalwart/blob/v1.2.1/resources/schema/schema.json.gz">Stalwart 1.2.1 registry schema</a>
 */
public record DirectoryAccount(
        String id,
        String variant,
        String name,
        String emailAddress,
        DirectoryReference domain,
        String description,
        Instant createdAt,
        Set<DirectoryReference> groups,
        Map<String, EmailAlias> aliases,
        String kind,
        Set<DirectoryReference> delegates) {
    /**
     * Constructs an immutable read projection of {@code x:Account}.
     * @param id account object ID
     * @param variant wire discriminator, including unknown variants
     * @param name local account name
     * @param emailAddress primary email address reported by the server
     * @param domain primary domain reference
     * @param description optional description
     * @param createdAt creation time
     * @param groups group account references on a User
     * @param aliases embedded aliases by their original storage key
     * @param kind Resource kind, such as room or equipment
     * @param delegates delegate user account references on a Resource
     * @throws NullPointerException if an identity, collection key or collection value is null
     */
    public DirectoryAccount {
        Objects.requireNonNull(id);
        groups = groups == null ? null : Set.copyOf(groups);
        aliases = aliases == null ? null : Map.copyOf(aliases);
        delegates = delegates == null ? null : Set.copyOf(delegates);
    }

    /**
     * Reads wire {@code id} of Stalwart JMAP 1.2.1 {@code x:Account} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet}.
     * @return account object ID
     */
    public String id() { return id; }

    /**
     * Reads wire {@code @type} of Stalwart JMAP 1.2.1 {@code x:Account} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet}.
     * @return wire discriminator, including unknown variants
     */
    public String variant() { return variant; }

    /**
     * Reads wire {@code name} of Stalwart JMAP 1.2.1 {@code x:Account} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet}.
     * @return local account name
     */
    public String name() { return name; }

    /**
     * Reads wire {@code emailAddress} of Stalwart JMAP 1.2.1 {@code x:Account} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet}.
     * @return primary email address reported by the server
     */
    public String emailAddress() { return emailAddress; }

    /**
     * Reads wire {@code domainId} of Stalwart JMAP 1.2.1 {@code x:Account} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet}.
     * @return primary domain reference
     */
    public DirectoryReference domain() { return domain; }

    /**
     * Reads wire {@code description} of Stalwart JMAP 1.2.1 {@code x:Account} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet}.
     * @return optional description
     */
    public String description() { return description; }

    /**
     * Reads wire {@code createdAt} of Stalwart JMAP 1.2.1 {@code x:Account} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet}.
     * @return creation time
     */
    public Instant createdAt() { return createdAt; }

    /**
     * Reads wire {@code memberGroupIds} of Stalwart JMAP 1.2.1 {@code x:Account} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet}.
     * @return group account references on a User, null if this field was unavailable or omitted
     */
    public Set<DirectoryReference> groups() { return groups; }

    /**
     * Reads wire {@code aliases} of Stalwart JMAP 1.2.1 {@code x:Account} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet}.
     * @return embedded aliases by their original storage key, null if this field was unavailable or omitted
     */
    public Map<String, EmailAlias> aliases() { return aliases; }

    /**
     * Reads wire {@code kind} of Stalwart JMAP 1.2.1 {@code x:Account} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet}.
     * @return Resource kind, such as room or equipment
     */
    public String kind() { return kind; }

    /**
     * Reads wire {@code delegateIds} of Stalwart JMAP 1.2.1 {@code x:Account} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet}.
     * @return delegate user account references on a Resource, null if this field was unavailable or omitted
     */
    public Set<DirectoryReference> delegates() { return delegates; }

    /**
     * Formats a Java diagnostic using the registry identity.
     * @return type and object identity without directory fields
     */
    @Override
    public String toString() { return "DirectoryAccount[" + id + "]"; }
}
