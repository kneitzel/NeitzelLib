package de.neitzel.net.jmap.contacts;

import java.util.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;

/** Account-bound Standard JMAP ContactCard, retaining addressBookIds and JSContact fields (RFC 9610 §3, RFC 9553). */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
@Accessors(fluent = true)
public final class ContactCard {
    /** Account or registry binding that supplied this projection. */
    final ContactBooks owner;
    /** Reads the complete immutable Standard ContactCard representation.
     * @return wire properties including JSContact extensions and unknown fields */
    @Getter
    private final Map<String, Object> fields;

    /** Reads wire ContactCard.id (Standard JMAP Contacts, RFC 9610 §3).
     * @return account-local card ID */
    public String id() {
        return (String) fields.get("id");
    }

    /** Checks wire addressBookIds (Standard JMAP Contacts, RFC 9610 §3).
     * @param id account-local address book ID
     * @return whether the server returned a membership for this book */
    public boolean belongsTo(String id) {
        return fields.get("addressBookIds") instanceof Map<?, ?> books
                && Boolean.TRUE.equals(books.get(id));
    }

    /** Reads the JSContact emails property with stable property IDs (RFC 9553 §2.3.1).
     * @return immutable email objects by JSContact property ID, retaining contexts and unknown fields
     * @throws IllegalStateException if the reported emails member is not a JSContact object
     */
    @SuppressWarnings("unchecked")
    public Map<String, Map<String, Object>> emails() {
        var entries = fields.get("emails");
        if (entries == null) return Map.of();
        if (!(entries instanceof Map<?, ?> values)
                || values.values().stream().anyMatch(v -> !(v instanceof Map)))
            throw new IllegalStateException("Invalid JSContact emails");
        return (Map<String, Map<String, Object>>) entries;
    }
}
