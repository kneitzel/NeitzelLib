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

    /**
     * Returns effective wire {@code permissions} from Stalwart HTTP 1.2.1 GET /api/account.
     * @return the granted wire permissions
     */
    public Set<String> permissions() { return permissions; }

    /**
     * Returns wire {@code edition} from Stalwart HTTP 1.2.1 GET /api/account.
     * @return the edition identifier
     */
    public String edition() { return edition; }

    /**
     * Returns wire {@code locale} from Stalwart HTTP 1.2.1 GET /api/account.
     * @return the account locale
     */
    public String locale() { return locale; }
}
