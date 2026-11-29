package de.neitzel.net.jmap.stalwart.directory;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** Reads Stalwart's JSON sets, embedded keyed object lists and typed foreign keys. */
final class DirectoryFields {
    private DirectoryFields() {}

    static DirectoryDomain domain(Map<String, Object> row, String activation) {
        return new DirectoryDomain(text(row, "id"), text(row, "name"), flag(row, activation), members(row, "aliases"),
                text(row, "description"), time(row, "createdAt"));
    }

    static DirectoryAccount account(Map<String, Object> row, String activation) {
        String id = text(row, "id");
        return new DirectoryAccount(id, text(row, "@type"), text(row, "name"), text(row, "emailAddress"),
                domainRef(row), text(row, "description"), time(row, "createdAt"), accounts(row, "memberGroupIds"),
                aliases(new DirectoryReference("x:Account", id), row, activation), text(row, "kind"),
                accounts(row, "delegateIds"));
    }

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

    static DkimSignature dkim(Map<String, Object> row) {
        return new DkimSignature(text(row, "id"), text(row, "@type"), domainRef(row), text(row, "selector"),
                text(row, "stage"), time(row, "createdAt"), time(row, "nextTransitionAt"));
    }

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

    private static Set<DirectoryReference> accounts(Map<?, ?> row, String name) {
        var members = members(row, name);
        if (members == null) return null;
        var refs = new LinkedHashSet<DirectoryReference>();
        for (String member : members) refs.add(new DirectoryReference("x:Account", member));
        return refs;
    }

    private static DirectoryReference domainRef(Map<?, ?> row) {
        String id = text(row, "domainId");
        return id == null ? null : new DirectoryReference("x:Domain", id);
    }

    private static Set<String> members(Map<?, ?> row, String key) {
        if (row.get(key) == null) return null;
        var members = new LinkedHashSet<String>();
        object(row.get(key), key).forEach((name, value) -> {
            if (!Boolean.TRUE.equals(value)) throw invalid(key);
            members.add((String) name);
        });
        return members;
    }

    private static Map<?, ?> object(Object value, String key) {
        if (value instanceof Map<?, ?> object) return object;
        throw invalid(key);
    }

    private static String text(Map<?, ?> row, String key) {
        Object value = row.get(key);
        if (value == null || value instanceof String) return (String) value;
        throw invalid(key);
    }

    private static Boolean flag(Map<?, ?> row, String key) {
        if (key == null) return null;
        Object value = row.get(key);
        if (value == null || value instanceof Boolean) return (Boolean) value;
        throw invalid(key);
    }

    private static Instant time(Map<?, ?> row, String key) {
        String value = text(row, key);
        if (value == null) return null;
        try { return Instant.parse(value); }
        catch (DateTimeParseException malformed) { throw invalid(key); }
    }

    private static IllegalArgumentException invalid(String key) {
        return new IllegalArgumentException("Invalid directory field: " + key);
    }
}
