package de.neitzel.net.stalwart.http;

import java.util.Set;

/**
 * Credentials issued by Stalwart 1.2.1 HTTP POST /auth/token for a native OAuth
 * client (RFC 6749 §§4.1.4, 5.1, 6). Instances intentionally inherit opaque
 * Object formatting. The caller owns any persistent credential storage.
 */
public final class StalwartTokens {
    private final String accessToken;
    private final String refreshToken;
    private final Set<String> scopes;
    private final long expiresIn;

    StalwartTokens(String accessToken, String refreshToken, long expiresIn, Set<String> scopes) {
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
        this.expiresIn = expiresIn;
        this.scopes = Set.copyOf(scopes);
    }

    /**
     * Returns secret wire {@code access_token} from Stalwart OAuth POST /auth/token (RFC 6749 §5.1).
     * @return the secret access token
     */
    public String accessToken() { return accessToken; }

    /**
     * Returns secret wire {@code refresh_token} from Stalwart OAuth POST /auth/token, or null if absent (RFC 6749 §5.1).
     * @return the secret refresh token if present
     */
    public String refreshToken() { return refreshToken; }

    /**
     * Returns lifetime in seconds from wire {@code expires_in}, Stalwart OAuth POST /auth/token (RFC 6749 §5.1).
     * @return the token lifetime in seconds
     */
    public long expiresIn() { return expiresIn; }

    /**
     * Returns granted scopes parsed from wire {@code scope}, Stalwart OAuth POST /auth/token (RFC 6749 §5.1).
     * @return an immutable set of scope identifiers
     */
    public Set<String> scopes() { return scopes; }
}
