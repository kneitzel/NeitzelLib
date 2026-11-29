package de.neitzel.net.jmap.contacts;

import java.util.Map;

/** Account-bound Standard JMAP AddressBook with server-reported myRights (RFC 9610 §2). */
public final class AddressBook {
    final ContactBooks owner;
    private final Map<String, Object> fields;

    AddressBook(ContactBooks owner, Map<String, Object> fields) {
        this.owner = owner;
        this.fields = fields;
    }

    /** Reads wire id (Standard JMAP Contacts, RFC 9610 §2).
     * @return account-local address book ID */
    public String id() {
        return (String) fields.get("id");
    }

    /** Reads wire name (Standard JMAP Contacts, RFC 9610 §2).
     * @return server-supplied address book name */
    public String name() {
        return (String) fields.get("name");
    }

    /** Checks this address book's myRights (Standard JMAP Contacts, RFC 9610 §2).
     * @param right wire name such as mayRead, mayWrite, mayDelete or mayShare
     * @return true only for an explicitly granted right */
    public boolean allows(String right) {
        return fields.get("myRights") instanceof Map<?, ?> rights
                && Boolean.TRUE.equals(rights.get(right));
    }

    /** Retains the full immutable Standard AddressBook representation (RFC 9610 §2).
     * @return wire fields including extensions */
    public Map<String, Object> fields() {
        return fields;
    }
}
