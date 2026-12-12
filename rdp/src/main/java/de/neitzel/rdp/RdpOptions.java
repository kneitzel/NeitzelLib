package de.neitzel.rdp;

import java.time.Duration;
import java.util.Objects;

/**
 * Options for one desktop connection. The password source is called by the protocol
 * worker after TLS verifies the endpoint. Keep it available until authentication completes.
 *
 * @param host Windows identity for TLS and CredSSP, or empty for fingerprint-only NTLMv2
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
 * @param connectionAddress TCP host name or address when no local forward is selected
 * @param certificateApproval optional endpoint policy combining JVM trust and leaf fingerprints
 */
public record RdpOptions(String host, int port, String domain, String user, PasswordSource password,
                         Layout layout, int width, int height, Duration timeout, Authentication authentication,
                         int localForwardPort, String connectionAddress, CertificateApproval certificateApproval) {

    /** Validates the requested connection and desktop.
     * @param host Windows identity for TLS and CredSSP, or empty for fingerprint-only NTLMv2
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
     * @param connectionAddress TCP host name or address when no local forward is selected
     * @param certificateApproval optional endpoint policy combining JVM trust and leaf fingerprints
     */
    public RdpOptions {
        host = Objects.requireNonNull(host).strip();
        Objects.requireNonNull(authentication);
        if (host.isEmpty() && authentication == Authentication.KERBEROS) {
            throw new IllegalArgumentException("Kerberos requires the Windows name");
        }
        if (host.isEmpty() && certificateApproval == null) {
            throw new IllegalArgumentException("Fingerprint approval is required without a Windows name");
        }
        if (Objects.requireNonNull(user).isBlank()) {
            throw new IllegalArgumentException("A Windows user must be supplied");
        }
        if (Objects.requireNonNull(connectionAddress).isBlank()) {
            throw new IllegalArgumentException("A connection address must be supplied");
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
        if (timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("Connection timeout must be positive");
        }
    }

    /**
     * Configures an endpoint using the JVM trust store.
     * @param host Windows identity and default TCP address
     * @param port TCP port
     * @param domain Windows account domain
     * @param user Windows user name
     * @param password transient password source
     * @param layout keyboard layout
     * @param width requested desktop width
     * @param height requested desktop height
     * @param timeout time allowed to reach the first active desktop
     * @param authentication selected Windows authentication
     * @param localForwardPort local listener port, or zero for direct TCP
     */
    public RdpOptions(String host, int port, String domain, String user, PasswordSource password,
                      Layout layout, int width, int height, Duration timeout, Authentication authentication,
                      int localForwardPort) {
        this(host, port, domain, user, password, layout, width, height, timeout, authentication,
                localForwardPort, host, null);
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
                authentication, forwardedPort, connectionAddress, certificateApproval);
    }

    /**
     * Routes direct TCP independently of the expected Windows name.
     * @param address TCP host name or IP address
     * @return connection options using that address and keeping the Windows identity
     */
    public RdpOptions viaAddress(String address) {
        return new RdpOptions(host, port, domain, user, password, layout, width, height, timeout,
                authentication, 0, address, certificateApproval);
    }

    /**
     * Selects an endpoint policy that receives the leaf fingerprint and the JVM trust result.
     * The certificate must be within its validity period. A configured Windows name is
     * checked against the certificate.
     * @param approval policy for authorizing the TLS peer
     * @return connection options using the supplied policy
     */
    public RdpOptions withCertificateApproval(CertificateApproval approval) {
        return new RdpOptions(host, port, domain, user, password, layout, width, height, timeout,
                authentication, localForwardPort, connectionAddress, Objects.requireNonNull(approval));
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

    /** Authorizes an endpoint before the worker requests any Windows credential. */
    @FunctionalInterface
    public interface CertificateApproval {
        /**
         * Decides whether the TLS peer's leaf certificate is trusted after the handshake.
         * The protocol worker may be interrupted while this method waits for a decision.
         * @param fingerprint uppercase, colon-separated SHA-256 fingerprint of the DER certificate
         * @param trustedByJvm whether both the configured Windows name and the chain were validated.
         *                     Always false in fingerprint-only mode.
         * @param subject subject distinguished name presented by the TLS peer
         * @return whether the worker may proceed to CredSSP
         * @throws InterruptedException if the connection ends while awaiting approval
         */
        boolean approve(String fingerprint, boolean trustedByJvm, String subject) throws InterruptedException;
    }

    /** Keyboard layouts supported by the first client profile. */
    public enum Layout {
        /** United States English keyboard. */
        US,
        /** German keyboard. */
        GERMAN
    }
}
