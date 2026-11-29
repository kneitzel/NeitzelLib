package de.neitzel.net.stalwart.http;

import de.neitzel.net.jmap.JmapSession;

import java.util.Optional;
import java.util.Set;

/**
 * Local preflight for Stalwart 1.2.1 administrative JMAP operations. Combines
 * account-level discovery with the actual OAuth grant and effective permissions
 * returned by GET /api/account. The server rechecks rights on each request.
 */
public enum StalwartAccessDecision {
    /** All supplied prerequisites for the administrative operation are satisfied. */
    AVAILABLE,
    /** The selected JMAP account does not advertise {@code urn:stalwart:jmap}. */
    MISSING_CAPABILITY,
    /** The known OAuth grant lacks Stalwart's full administration scope. */
    INSUFFICIENT_SCOPE,
    /** Stalwart GET /api/account omits the required wire permission. */
    MISSING_PERMISSION,
    /** RFC 8620 Session indicates all data in the selected account is read-only. */
    READ_ONLY_ACCOUNT,
    /** The digest obtained from Stalwart GET /api/schema has no qualified write contract. */
    UNKNOWN_SCHEMA;

    /** Stalwart 1.2.1 account capability for administrative JMAP method calls. */
    public static final String CAPABILITY = "urn:stalwart:jmap";

    /**
     * Evaluates a Stalwart 1.2.1 administrative read in order of known grant,
     * capability and effective permission. A restricted grant can suppress discovery. Unrecognized schema revisions permit reads.
     * @param account selected JMAP account from the Session resource
     * @param grantedScopes scopes advertised by the OAuth issuer, empty optional for an API key or unknown grant
     * @param info effective identity returned by Stalwart GET /api/account
     * @param permission exact wire permission required by the operation
     * @return the first unmet prerequisite or {@link #AVAILABLE}
     */
    public static StalwartAccessDecision forRead(JmapSession.Account account, Optional<Set<String>> grantedScopes,
                                                  StalwartAccountInfo info, String permission) {
        if (grantedScopes.isPresent() && !grantedScopes.get().contains(StalwartAccess.FULL_SCOPE)) {
            return INSUFFICIENT_SCOPE;
        }
        if (!account.capabilities().containsKey(CAPABILITY)) {
            return MISSING_CAPABILITY;
        }
        return info.permissions().contains(permission) ? AVAILABLE : MISSING_PERMISSION;
    }

    /**
     * Evaluates a Stalwart 1.2.1 administrative write, additionally requiring a
     * known schema revision for the typed wire model.
     * @param account selected JMAP account from the Session resource
     * @param grantedScopes scopes advertised by the OAuth issuer, empty optional for an API key or unknown grant
     * @param info effective identity returned by Stalwart GET /api/account
     * @param permission exact wire permission required by the write
     * @param schema current digest-verified response of Stalwart GET /api/schema
     * @return the first unmet prerequisite or {@link #AVAILABLE}
     */
    public static StalwartAccessDecision forWrite(JmapSession.Account account, Optional<Set<String>> grantedScopes,
                                                   StalwartAccountInfo info, String permission, StalwartSchema schema) {
        var decision = forRead(account, grantedScopes, info, permission);
        if (decision == AVAILABLE && account.readOnly()) {
            return READ_ONLY_ACCOUNT;
        }
        if (decision == AVAILABLE && !schema.qualifiedForWrites()) {
            return UNKNOWN_SCHEMA;
        }
        return decision;
    }
}
