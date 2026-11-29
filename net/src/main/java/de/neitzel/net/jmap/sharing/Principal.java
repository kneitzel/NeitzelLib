package de.neitzel.net.jmap.sharing;

import java.util.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.experimental.Accessors;

/** A read-only Standard JMAP Principal (urn:ietf:params:jmap:principals, RFC 9670 §2). */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
@Accessors(fluent = true)
public final class Principal {
    /**
     * Reads the original immutable wire object, including extensions as received.
     * @return all returned fields and nested JSON values
     */
    @Getter
    private final Map<String, Object> fields;

    /**
     * Reads wire {@code id} from Standard Principal (RFC 9670 §2).
     * @return principal ID within this account
     */
    public String id() {
        return (String) fields.get("id");
    }

    /**
     * Reads wire {@code type} from Standard Principal (RFC 9670 §2).
     * @return principal type such as individual or group
     */
    public String type() {
        return (String) fields.get("type");
    }

    /**
     * Reads wire {@code name} from Standard Principal (RFC 9670 §2).
     * @return display name
     */
    public String name() {
        return (String) fields.get("name");
    }

    /**
     * Reads wire {@code email} from Standard Principal (RFC 9670 §2).
     * @return optional contact address or null
     */
    public String email() {
        return (String) fields.get("email");
    }

    /**
     * Reads wire {@code description} from Standard Principal (RFC 9670 §2).
     * @return optional descriptive text or null
     */
    public String description() {
        return (String) fields.get("description");
    }

    /**
     * Reads wire {@code timeZone} from Standard Principal (RFC 9670 §2).
     * @return optional IANA time zone name or null
     */
    public String timeZone() {
        return (String) fields.get("timeZone");
    }
}
