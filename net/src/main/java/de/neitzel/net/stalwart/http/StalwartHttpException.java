package de.neitzel.net.stalwart.http;

import java.io.IOException;

/**
 * Java representation of an unsuccessful Stalwart HTTP management or OAuth
 * response. Carries status and a recognized OAuth error name, omitting response
 * bodies that may contain credentials or private account information.
 */
public final class StalwartHttpException extends IOException {
    private static final long serialVersionUID = 1L;
    /** HTTP response status. */
    private final int status;
    /** Recognized OAuth error code, or the empty string. */
    private final String oauthError;

    StalwartHttpException(int status, String oauthError) {
        super("Stalwart HTTP " + status + (oauthError.isEmpty() ? "" : " (" + oauthError + ")"));
        this.status = status;
        this.oauthError = oauthError;
    }

    /**
     * Returns HTTP response status from the Stalwart endpoint.
     * @return the numeric status code
     */
    public int status() { return status; }

    /**
     * Identifies a rejected authentication or grant, including expired refresh tokens.
     * @return true for HTTP 401 or OAuth {@code invalid_grant} from POST /auth/token
     */
    public boolean requiresSignIn() { return status == 401 || "invalid_grant".equals(oauthError); }

    /**
     * Returns recognized OAuth 2.0 wire {@code error} from POST /auth/token, or an empty string.
     * @return the OAuth error identifier if recognized
     */
    public String oauthError() { return oauthError; }
}
