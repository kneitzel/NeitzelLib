package de.neitzel.net.jmap.stalwart.directory;

import java.util.Set;
import java.util.Map;
import java.util.Objects;

/**
 * Stalwart JMAP 1.2.1 {@code x:MailingList} under {@code urn:stalwart:jmap}, requiring {@code sysMailingListGet}. Models a mailing list and its literal recipient addresses.
 * An omitted or null field remains null. An empty collection represents a confirmed empty
 * server field. Present collections are immutable.
 * @param id wire {@code id}, list object ID
 * @param name wire {@code name}, list name
 * @param emailAddress wire {@code emailAddress}, primary list address
 * @param domain wire {@code domainId}, primary domain reference
 * @param description wire {@code description}, optional description
 * @param recipients wire {@code recipients}, literal recipient addresses
 * @param aliases wire {@code aliases}, embedded aliases by their original storage key
 * @see <a href="https://github.com/stalwartlabs/stalwart/blob/v1.2.1/resources/schema/schema.json.gz">Stalwart 1.2.1 registry schema</a>
 */
public record MailingList(
        String id,
        String name,
        String emailAddress,
        DirectoryReference domain,
        String description,
        Set<String> recipients,
        Map<String, EmailAlias> aliases) {
    /**
     * Constructs an immutable read projection of {@code x:MailingList}.
     * @param id list object ID
     * @param name list name
     * @param emailAddress primary list address
     * @param domain primary domain reference
     * @param description optional description
     * @param recipients literal recipient addresses
     * @param aliases embedded aliases by their original storage key
     * @throws NullPointerException if an identity, collection key or collection value is null
     */
    public MailingList {
        Objects.requireNonNull(id);
        recipients = recipients == null ? null : Set.copyOf(recipients);
        aliases = aliases == null ? null : Map.copyOf(aliases);
    }

    /**
     * Reads wire {@code id} of Stalwart JMAP 1.2.1 {@code x:MailingList} under {@code urn:stalwart:jmap}, requiring {@code sysMailingListGet}.
     * @return list object ID
     */
    public String id() { return id; }

    /**
     * Reads wire {@code name} of Stalwart JMAP 1.2.1 {@code x:MailingList} under {@code urn:stalwart:jmap}, requiring {@code sysMailingListGet}.
     * @return list name
     */
    public String name() { return name; }

    /**
     * Reads wire {@code emailAddress} of Stalwart JMAP 1.2.1 {@code x:MailingList} under {@code urn:stalwart:jmap}, requiring {@code sysMailingListGet}.
     * @return primary list address
     */
    public String emailAddress() { return emailAddress; }

    /**
     * Reads wire {@code domainId} of Stalwart JMAP 1.2.1 {@code x:MailingList} under {@code urn:stalwart:jmap}, requiring {@code sysMailingListGet}.
     * @return primary domain reference
     */
    public DirectoryReference domain() { return domain; }

    /**
     * Reads wire {@code description} of Stalwart JMAP 1.2.1 {@code x:MailingList} under {@code urn:stalwart:jmap}, requiring {@code sysMailingListGet}.
     * @return optional description
     */
    public String description() { return description; }

    /**
     * Reads wire {@code recipients} of Stalwart JMAP 1.2.1 {@code x:MailingList} under {@code urn:stalwart:jmap}, requiring {@code sysMailingListGet}.
     * @return literal recipient addresses, null if this field was unavailable or omitted
     */
    public Set<String> recipients() { return recipients; }

    /**
     * Reads wire {@code aliases} of Stalwart JMAP 1.2.1 {@code x:MailingList} under {@code urn:stalwart:jmap}, requiring {@code sysMailingListGet}.
     * @return embedded aliases by their original storage key, null if this field was unavailable or omitted
     */
    public Map<String, EmailAlias> aliases() { return aliases; }

    /**
     * Formats a Java diagnostic using the registry identity.
     * @return type and object identity without directory fields
     */
    @Override
    public String toString() { return "MailingList[" + id + "]"; }
}
