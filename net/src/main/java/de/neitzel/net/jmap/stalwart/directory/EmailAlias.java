package de.neitzel.net.jmap.stalwart.directory;

import java.util.Objects;

/**
 * Stalwart JMAP 1.2.1 {@code x:EmailAlias} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet} or {@code sysMailingListGet}. Models an embedded address alias in its owning account or mailing list.
 * Absent scalar fields remain null. Collection fields are immutable.
 * @param owner wire {@code aliases}, reference to the enclosing owner
 * @param key wire {@code aliases}, original object-list storage key under the owner
 * @param name wire {@code name}, local alias name
 * @param domain wire {@code domainId}, target domain of this alias
 * @param enabled wire {@code enable}, activation flag (schema 0.16.27 uses enabled)
 * @param description wire {@code description}, optional alias description
 * @see <a href="https://github.com/stalwartlabs/stalwart/blob/v1.2.1/resources/schema/schema.json.gz">Stalwart 1.2.1 registry schema</a>
 */
public record EmailAlias(
        DirectoryReference owner,
        String key,
        String name,
        DirectoryReference domain,
        Boolean enabled,
        String description) {
    /**
     * Constructs an immutable read projection of {@code x:EmailAlias}.
     * @param owner reference to the enclosing owner
     * @param key original object-list storage key under the owner
     * @param name local alias name
     * @param domain target domain of this alias
     * @param enabled activation flag (schema 0.16.27 uses enabled)
     * @param description optional alias description
     * @throws NullPointerException if an identity, collection, collection key or collection value is null
     */
    public EmailAlias {
        Objects.requireNonNull(owner);
        Objects.requireNonNull(key);
    }

    /**
     * Reads the enclosing owner’s wire {@code aliases} object-list in Stalwart JMAP 1.2.1 under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet} or {@code sysMailingListGet}.
     * @return reference to the enclosing owner
     */
    public DirectoryReference owner() { return owner; }

    /**
     * Reads the enclosing owner’s wire {@code aliases} object-list in Stalwart JMAP 1.2.1 under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet} or {@code sysMailingListGet}.
     * @return original object-list storage key under the owner
     */
    public String key() { return key; }

    /**
     * Reads wire {@code name} of Stalwart JMAP 1.2.1 {@code x:EmailAlias} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet} or {@code sysMailingListGet}.
     * @return local alias name
     */
    public String name() { return name; }

    /**
     * Reads wire {@code domainId} of Stalwart JMAP 1.2.1 {@code x:EmailAlias} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet} or {@code sysMailingListGet}.
     * @return target domain of this alias
     */
    public DirectoryReference domain() { return domain; }

    /**
     * Reads wire {@code enable} of Stalwart JMAP 1.2.1 {@code x:EmailAlias} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet} or {@code sysMailingListGet}.
     * @return activation flag (schema 0.16.27 uses enabled)
     */
    public Boolean enabled() { return enabled; }

    /**
     * Reads wire {@code description} of Stalwart JMAP 1.2.1 {@code x:EmailAlias} under {@code urn:stalwart:jmap}, requiring {@code sysAccountGet} or {@code sysMailingListGet}.
     * @return optional alias description
     */
    public String description() { return description; }

    /**
     * Formats a Java diagnostic using the registry identity.
     * @return type and object identity without directory fields
     */
    @Override
    public String toString() { return "EmailAlias[" + owner + "/" + key + "]"; }
}
