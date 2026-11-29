package de.neitzel.net.stalwart.http;

import java.util.Objects;
import java.util.Set;

/**
 * Authenticated account introspection from Stalwart HTTP GET /api/account
 * (1.2.1, any edition). The endpoint is available independently of JMAP capabilities.
 *
 * @param permissions wire {@code permissions}, effective permission identifiers
 * @param edition wire {@code edition}, the server's edition identifier
 * @param locale wire {@code locale}, the account's locale
 */
public record StalwartAccountInfo(Set<String> permissions, String edition, String locale) {
    /**
     * Copies the permission set into an immutable snapshot.
     * @param permissions effective Stalwart permissions
     * @param edition server edition
     * @param locale account locale
     */
    public StalwartAccountInfo {
        permissions = Set.copyOf(permissions);
        Objects.requireNonNull(edition);
        Objects.requireNonNull(locale);
    }

    /** @return effective wire {@code permissions} from Stalwart HTTP 1.2.1 GET /api/account */
    public Set<String> permissions() { return permissions; }

    /** @return wire {@code edition} from Stalwart HTTP 1.2.1 GET /api/account */
    public String edition() { return edition; }

    /** @return wire {@code locale} from Stalwart HTTP 1.2.1 GET /api/account */
    public String locale() { return locale; }
}
