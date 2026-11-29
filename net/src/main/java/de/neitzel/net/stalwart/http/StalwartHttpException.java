package de.neitzel.net.stalwart.http;

import java.io.IOException;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Java representation of an unsuccessful Stalwart HTTP management or OAuth
 * response. Carries status and a recognized OAuth error name, omitting response
 * bodies that may contain credentials or private account information.
 */
@Accessors(fluent = true)
public final class StalwartHttpException extends IOException {
    /** Serialization version of this exception. */
    private static final long serialVersionUID = 1L;
    /** HTTP response status.
     * -- GETTER --
     * Returns HTTP response status from the Stalwart endpoint.
     * @return the numeric status code
     */
    @Getter
    private final int status;
    /** Recognized OAuth error code, or the empty string.
     * -- GETTER --
     * Returns recognized OAuth 2.0 wire {@code error} from POST /auth/token, or an empty string.
     * @return the OAuth error identifier if recognized
     */
    @Getter
    private final String oauthError;

    /**
     * Records HTTP status and the sanitized OAuth error code.
     * @param status unsuccessful administrative HTTP status
     * @param oauthError sanitized OAuth error code
     */
    StalwartHttpException(int status, String oauthError) {
        super("Stalwart HTTP " + status + (oauthError.isEmpty() ? "" : " (" + oauthError + ")"));
        this.status = status;
        this.oauthError = oauthError;
    }

    /**
     * Identifies a rejected authentication or grant, including expired refresh tokens.
     * @return true for HTTP 401 or OAuth {@code invalid_grant} from POST /auth/token
     */
    public boolean requiresSignIn() { return status == 401 || "invalid_grant".equals(oauthError); }
}
