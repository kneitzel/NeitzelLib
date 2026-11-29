package de.neitzel.net.stalwart.http;

import java.util.Set;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Credentials issued by Stalwart 1.2.1 HTTP POST /auth/token for a native OAuth
 * client (RFC 6749 §§4.1.4, 5.1, 6). Instances intentionally inherit opaque
 * Object formatting. The caller owns any persistent credential storage.
 */
@Accessors(fluent = true)
public final class StalwartTokens {
    /**
     * Returns secret wire {@code access_token} from Stalwart OAuth POST /auth/token (RFC 6749 §5.1).
     * @return the secret access token
     */
    @Getter
    private final String accessToken;
    /**
     * Returns secret wire {@code refresh_token} from Stalwart OAuth POST /auth/token, or null if absent (RFC 6749 §5.1).
     * @return the secret refresh token if present
     */
    @Getter
    private final String refreshToken;
    /**
     * Returns granted scopes parsed from wire {@code scope}, Stalwart OAuth POST /auth/token (RFC 6749 §5.1).
     * @return an immutable set of scope identifiers
     */
    @Getter
    private final Set<String> scopes;
    /**
     * Returns lifetime in seconds from wire {@code expires_in}, Stalwart OAuth POST /auth/token (RFC 6749 §5.1).
     * @return the token lifetime in seconds
     */
    @Getter
    private final long expiresIn;

    /**
     * Retains the issued credentials, expiry and granted scopes.
     * @param accessToken issued bearer access token
     * @param refreshToken optional OAuth refresh credential
     * @param expiresIn token validity duration in seconds
     * @param scopes OAuth scopes granted to this credential
     */
    StalwartTokens(String accessToken, String refreshToken, long expiresIn, Set<String> scopes) {
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
        this.expiresIn = expiresIn;
        this.scopes = Set.copyOf(scopes);
    }
}
