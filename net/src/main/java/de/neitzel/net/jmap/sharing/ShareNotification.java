package de.neitzel.net.jmap.sharing;

import java.util.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;

/** A read-only Standard JMAP ShareNotification (urn:ietf:params:jmap:principals, RFC 9670 §3). */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
@Accessors(fluent = true)
public final class ShareNotification {
    /**
     * Reads the original immutable wire object, including extensions as received.
     * @return all returned fields and nested JSON values
     */
    @Getter
    private final Map<String, Object> fields;

    /**
     * Reads wire {@code id} from Standard ShareNotification (RFC 9670 §3).
     * @return notification ID within this account
     */
    public String id() {
        return (String) fields.get("id");
    }

    /**
     * Reads wire {@code created} from Standard ShareNotification (RFC 9670 §3).
     * @return wire UTCDate
     */
    public String created() {
        return (String) fields.get("created");
    }

    /**
     * Reads wire {@code objectType} from Standard ShareNotification (RFC 9670 §3).
     * @return shared JMAP object type
     */
    public String objectType() {
        return (String) fields.get("objectType");
    }

    /**
     * Reads wire {@code objectAccountId} from Standard ShareNotification (RFC 9670 §3).
     * @return account containing the affected object
     */
    public String objectAccountId() {
        return (String) fields.get("objectAccountId");
    }

    /**
     * Reads wire {@code objectId} from Standard ShareNotification (RFC 9670 §3).
     * @return affected shared object ID
     */
    public String objectId() {
        return (String) fields.get("objectId");
    }

    /**
     * Reads wire {@code name} from Standard ShareNotification (RFC 9670 §3).
     * @return name of that object when the change occurred
     */
    public String name() {
        return (String) fields.get("name");
    }

    /**
     * Reads wire {@code newRights}, retaining extension-defined right names (RFC 9670 §3).
     * @return immutable rights by name, or null when absent
     */
    public Map<String, Boolean> newRights() {
        return rights("newRights");
    }

    /**
     * Reads wire {@code oldRights}, retaining extension-defined right names (RFC 9670 §3).
     * @return immutable rights by name, or null when absent
     */
    public Map<String, Boolean> oldRights() {
        return rights("oldRights");
    }

    /**
     * Decodes an optional before- or after-change rights map.
     * @param field wire property to read
     * @return reported Boolean rights by name, or null when absent
     */
    private Map<String, Boolean> rights(String field) {
        if (fields.get(field) == null) return null;
        var result = new LinkedHashMap<String, Boolean>();
        ((Map<?, ?>) fields.get(field)).forEach((k, v) -> result.put((String) k, (Boolean) v));
        return Collections.unmodifiableMap(result);
    }
}
