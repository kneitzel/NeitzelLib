package de.neitzel.net.jmap.contacts;

import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;

/** Account-bound Standard JMAP AddressBook with server-reported myRights (RFC 9610 §2). */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
@Accessors(fluent = true)
public final class AddressBook {
    /** Account or registry binding that supplied this projection. */
    final ContactBooks owner;
    /** Retains the full immutable Standard AddressBook representation (RFC 9610 §2).
     * @return wire fields including extensions */
    @Getter
    private final Map<String, Object> fields;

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
}
