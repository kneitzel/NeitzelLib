package de.neitzel.rdp;

import java.time.Duration;
import java.util.Objects;

/**
 * Options for one desktop connection. The password source is called by the protocol
 * worker after TLS verifies the endpoint. Keep it available until authentication completes.
 *
 * @param host Windows identity for TLS and CredSSP, also used for direct TCP
 * @param port Windows-side TCP port, normally 3389
 * @param domain Windows account domain
 * @param user Windows user name
 * @param password source transferring ownership of a fresh password array to the caller
 * @param layout requested keyboard layout
 * @param width requested desktop width
 * @param height requested desktop height
 * @param timeout time allowed to reach the first active desktop
 * @param authentication explicitly selected Windows authentication mechanism
 * @param localForwardPort optional IPv4 loopback TCP port, or zero for direct TCP
 */
public record RdpOptions(String host, int port, String domain, String user, PasswordSource password,
                         Layout layout, int width, int height, Duration timeout, Authentication authentication,
                         int localForwardPort) {

    /** Validates the requested connection and desktop. */
    public RdpOptions {
        if (Objects.requireNonNull(host).isBlank() || Objects.requireNonNull(user).isBlank()) {
            throw new IllegalArgumentException("Host and user must be supplied");
        }
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Port must be between 1 and 65535");
        }
        if (localForwardPort < 0 || localForwardPort > 65535) {
            throw new IllegalArgumentException("Local forward port must be between 0 and 65535");
        }
        new RdpEvent.Desktop(width, height);
        Objects.requireNonNull(domain);
        Objects.requireNonNull(password);
        Objects.requireNonNull(layout);
        Objects.requireNonNull(timeout);
        Objects.requireNonNull(authentication);
        if (timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("Connection timeout must be positive");
        }
    }

    /**
     * Configures direct TCP with the selected Windows authentication.
     * @param host endpoint and service DNS name
     * @param port Windows TCP port
     * @param domain Windows domain
     * @param user Windows user name
     * @param password transient password source
     * @param layout keyboard layout
     * @param width requested desktop width
     * @param height requested desktop height
     * @param timeout time allowed to reach the first active desktop
     * @param authentication selected Windows authentication
     */
    public RdpOptions(String host, int port, String domain, String user, PasswordSource password,
                      Layout layout, int width, int height, Duration timeout, Authentication authentication) {
        this(host, port, domain, user, password, layout, width, height, timeout, authentication, 0);
    }

    /**
     * Routes TCP through an existing listener on 127.0.0.1 and keeps the configured Windows
     * identity for TLS and CredSSP. The caller owns the listener for the life of the session.
     * @param forwardedPort local TCP port
     * @return the same connection options with a loopback route
     * @throws IllegalArgumentException if the port is out of range
     */
    public RdpOptions viaLocalPort(int forwardedPort) {
        if (forwardedPort <= 0) {
            throw new IllegalArgumentException("Local forward port must be between 1 and 65535");
        }
        return new RdpOptions(host, port, domain, user, password, layout, width, height, timeout,
                authentication, forwardedPort);
    }

    /**
     * Uses Kerberos for an existing domain-account caller.
     * @param host endpoint and service DNS name
     * @param port TCP port
     * @param domain Windows domain
     * @param user Windows user name
     * @param password transient password source
     * @param layout keyboard layout
     * @param width requested desktop width
     * @param height requested desktop height
     * @param timeout time allowed to reach the first active desktop
     */
    public RdpOptions(String host, int port, String domain, String user, PasswordSource password,
                      Layout layout, int width, int height, Duration timeout) {
        this(host, port, domain, user, password, layout, width, height, timeout, Authentication.KERBEROS);
    }

    /** Available mechanisms inside CredSSP. The session uses the one selected by the caller. */
    public enum Authentication {
        /** Domain credentials using the JDK's Kerberos mechanism. */
        KERBEROS,
        /** Windows local or domain credentials using connection-oriented NTLMv2. */
        NTLM_V2
    }

    /**
     * Supplies diagnostics with the password source and user identity omitted.
     * @return diagnostics with the password source and user identity omitted
     */
    @Override
    public String toString() {
        return "RdpOptions[host=" + host + ", port=" + port + ", layout=" + layout
                + ", desktop=" + width + "x" + height + ", timeout=" + timeout + "]";
    }

    /** Supplies a transient password. The worker clears the returned array after use. */
    @FunctionalInterface
    public interface PasswordSource {
        /**
         * Supplies a fresh mutable array owned by the RDP worker.
         * @return a fresh mutable array owned by the RDP worker
         */
        char[] acquire();
    }

    /** Keyboard layouts supported by the first client profile. */
    public enum Layout {
        /** United States English keyboard. */
        US,
        /** German keyboard. */
        GERMAN
    }
}
