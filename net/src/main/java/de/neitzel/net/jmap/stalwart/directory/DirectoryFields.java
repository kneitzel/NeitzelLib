package de.neitzel.net.jmap.stalwart.directory;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Reads Stalwart's JSON sets, embedded keyed object lists and typed foreign keys. */
final class DirectoryFields {
    /** Keeps this collection of static operations uninstantiable. */
    private DirectoryFields() {}

    /**
     * Decodes the registry domain's names, activation and relationships.
     * @param row wire record being decoded
     * @param activation activation property selected from the registry schema
     * @return typed domain
     */
    static DirectoryDomain domain(Map<String, Object> row, String activation) {
        return new DirectoryDomain(text(row, "id"), text(row, "name"), flag(row, activation), members(row, "aliases"),
                text(row, "description"), time(row, "createdAt"));
    }

    /**
     * Decodes the registry account and its typed directory links.
     * @param row wire record being decoded
     * @param activation activation property selected from the registry schema
     * @return typed account
     */
    static DirectoryAccount account(Map<String, Object> row, String activation) {
        String id = text(row, "id");
        return new DirectoryAccount(id, text(row, "@type"), text(row, "name"), text(row, "emailAddress"),
                domainRef(row), text(row, "description"), time(row, "createdAt"), accounts(row, "memberGroupIds"),
                aliases(new DirectoryReference("x:Account", id), row, activation), text(row, "kind"),
                accounts(row, "delegateIds"));
    }

    /**
     * Decodes a mailing list, its recipients and its linked objects.
     * @param row wire record being decoded
     * @param activation activation property selected from the registry schema
     * @return typed mailing list
     */
    static MailingList list(Map<String, Object> row, String activation) {
        String id = text(row, "id");
        return new MailingList(id, text(row, "name"), text(row, "emailAddress"), domainRef(row),
                text(row, "description"), members(row, "recipients"),
                aliases(new DirectoryReference("x:MailingList", id), row, activation));
    }

    /** Reads only the three public fields of the Stalwart 1.2.1 domain zone view.
     * @param row projected registry object
     * @return generated DNS proposal bound to its owning domain
     */
    static DomainZone zone(Map<String, Object> row) {
        return new DomainZone(text(row, "id"), text(row, "name"), text(row, "dnsZoneFile"));
    }

    /**
     * Projects a DKIM signature's public metadata and rotation state.
     * @param row wire record being decoded
     * @return typed signing record
     */
    static DkimSignature dkim(Map<String, Object> row) {
        return new DkimSignature(text(row, "id"), text(row, "@type"), domainRef(row), text(row, "selector"),
                text(row, "stage"), time(row, "createdAt"), time(row, "nextTransitionAt"));
    }

    /**
     * Decodes aliases while preserving their original storage keys and owner.
     * @param owner binding that supplied this object
     * @param row wire record being decoded
     * @param activation activation property selected from the registry schema
     * @return aliases by key, or null for an omitted collection
     */
    private static Map<String, EmailAlias> aliases(DirectoryReference owner, Map<String, Object> row, String activation) {
        if (row.get("aliases") == null) return null;
        var result = new LinkedHashMap<String, EmailAlias>();
        var aliases = object(row.get("aliases"), "aliases");
        for (var entry : aliases.entrySet()) {
            String key = (String) entry.getKey();
            if (!(entry.getValue() instanceof Map<?, ?> alias)) throw invalid("aliases");
            result.put(key, new EmailAlias(owner, key, text(alias, "name"), domainRef(alias), flag(alias, activation),
                    text(alias, "description")));
        }
        return result;
    }

    /**
     * Converts a membership set into account references.
     * @param row wire record being decoded
     * @param name membership property containing the linked account IDs
     * @return referenced accounts, or null when omitted
     */
    private static Set<DirectoryReference> accounts(Map<?, ?> row, String name) {
        var members = members(row, name);
        if (members == null) return null;
        var refs = new LinkedHashSet<DirectoryReference>();
        for (String member : members) refs.add(new DirectoryReference("x:Account", member));
        return refs;
    }

    /**
     * Converts the domainId property into a typed relationship.
     * @param row wire record being decoded
     * @return domain reference or null
     */
    private static DirectoryReference domainRef(Map<?, ?> row) {
        String id = text(row, "domainId");
        return id == null ? null : new DirectoryReference("x:Domain", id);
    }

    /**
     * Checks that each member key maps to true.
     * @param row wire record being decoded
     * @param key selected wire property or object key
     * @return member keys, or null for an omitted collection
     */
    private static Set<String> members(Map<?, ?> row, String key) {
        if (row.get(key) == null) return null;
        var members = new LinkedHashSet<String>();
        object(row.get(key), key).forEach((name, value) -> {
            if (!Boolean.TRUE.equals(value)) throw invalid(key);
            members.add((String) name);
        });
        return members;
    }

    /**
     * Requires an object for a present registry property.
     * @param value wire value to inspect
     * @param key selected wire property or object key
     * @return decoded property map
     */
    private static Map<?, ?> object(Object value, String key) {
        if (value instanceof Map<?, ?> object) return object;
        throw invalid(key);
    }

    /**
     * Checks the type of an optional string property.
     * @param row wire record being decoded
     * @param key selected wire property or object key
     * @return string value or null
     */
    private static String text(Map<?, ?> row, String key) {
        Object value = row.get(key);
        if (value == null || value instanceof String) return (String) value;
        throw invalid(key);
    }

    /**
     * Checks the type of an optional activation property.
     * @param row wire record being decoded
     * @param key selected wire property or object key
     * @return flag or null if the field is unavailable
     */
    private static Boolean flag(Map<?, ?> row, String key) {
        if (key == null) return null;
        Object value = row.get(key);
        if (value == null || value instanceof Boolean) return (Boolean) value;
        throw invalid(key);
    }

    /**
     * Parses an optional registry timestamp.
     * @param row wire record being decoded
     * @param key selected wire property or object key
     * @return instant or null when omitted
     */
    private static Instant time(Map<?, ?> row, String key) {
        String value = text(row, key);
        if (value == null) return null;
        try { return Instant.parse(value); }
        catch (DateTimeParseException malformed) { throw invalid(key); }
    }

    /**
     * Builds a field-specific diagnostic without including the server value.
     * @param key selected wire property or object key
     * @return malformed-property failure
     */
    private static IllegalArgumentException invalid(String key) {
        return new IllegalArgumentException("Invalid directory field: " + key);
    }
}
