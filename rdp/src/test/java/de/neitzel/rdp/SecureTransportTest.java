package de.neitzel.rdp;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.Certificate;
import java.security.cert.CertificateFactory;
import java.security.spec.PKCS8EncodedKeySpec;
import java.time.Duration;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.UnaryOperator;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests ordinary wire negotiation and JSSE endpoint verification on loopback. */
class SecureTransportTest {

    /** Creates a test instance for transport negotiation and cancellation. */
    SecureTransportTest() {
    }

    /** Expected bytes of the direct X.224 request. */
    private static final String REQUEST = "030000130ee00000000000010008000b000000";

    /**
     * Verifies boundaries when the first two messages are delivered together.
     * @throws IOException if reading the negotiation fixture fails
     */
    @Test
    void leavesFollowingBytesOnTheStream() throws IOException {
        var input = input("030000130ed000000000000200080002000000746c73");
        assertEquals(SecureTransport.Mode.HYBRID, SecureTransport.readConfirm(input));
        assertEquals("tls", new String(input.readAllBytes(), StandardCharsets.US_ASCII));
        assertEquals(SecureTransport.Mode.HYBRID_EX,
                SecureTransport.readConfirm(input("030000130ed000000000000200080008000000")));
    }

    /** Rejects malformed, truncated and incompatible replies. */
    @Test
    void validatesReplyBeforeTls() {
        assertThrows(EOFException.class, () -> SecureTransport.readConfirm(input("030000130e")));
        assertEquals(RdpEvent.Reason.PROTOCOL, negotiationFailure("0300ffff").reason);
        assertEquals(RdpEvent.Reason.PROTOCOL,
                negotiationFailure("030000130ed000000000000200090002000000").reason);
        assertEquals(RdpEvent.Reason.UNSUPPORTED_SECURITY, negotiationFailure("0300000b06d00000000000").reason);
        assertEquals(RdpEvent.Reason.UNSUPPORTED_SECURITY,
                negotiationFailure("030000130ed000000000000200080001000000").reason);
        assertEquals(5, negotiationFailure("030000130ed000000000000300080005000000").serverCode.orElseThrow());
    }

    /**
     * A private CA and the matching DNS name permit either negotiated NLA mode.
     * @throws Exception if setting up or running the TLS exchange fails
     */
    @Test
    void establishesTlsWithTrustedNameAndFragmentedNegotiation() throws Exception {
        checkTls("localhost", "peer.pem", clientTrust(true), SecureTransport.Mode.HYBRID, null);
        checkTls("localhost", "peer.pem", clientTrust(true), SecureTransport.Mode.HYBRID_EX, null);
    }

    /**
     * An unrelated trust store, an IP name and an expired leaf each fail endpoint verification.
     * @throws Exception if setting up or running a certificate case fails
     */
    @Tag("RDP-01")
    @Test
    void rejectsUntrustedWrongNameAndExpiredCertificates() throws Exception {
        checkTls("localhost", "peer.pem", clientTrust(false),
                SecureTransport.Mode.HYBRID, RdpEvent.Reason.CERTIFICATE);
        checkTls("127.0.0.1", "peer.pem", clientTrust(true),
                SecureTransport.Mode.HYBRID, RdpEvent.Reason.CERTIFICATE);
        checkTls("localhost", "expired.pem", clientTrust(true),
                SecureTransport.Mode.HYBRID, RdpEvent.Reason.CERTIFICATE);
    }

    /**
     * Verifies TLS against the Windows identity while TCP goes to the local forward.
     * @throws Exception if the loopback transport or certificate fixture fails
     */
    @Test
    void authenticatesTheWindowsNameThroughALocalPort() throws Exception {
        checkTls("localhost", "peer.pem", clientTrust(true), SecureTransport.Mode.HYBRID_EX, null, true);
        checkTls("127.0.0.1", "peer.pem", clientTrust(true), SecureTransport.Mode.HYBRID_EX,
                RdpEvent.Reason.CERTIFICATE, true);
    }

    /**
     * Checks an independent TCP address and approves the fingerprint of the peer that completed TLS.
     * @throws Exception if the loopback transport or certificate fixture fails
     */
    @Test
    void approvesTheLeafFingerprintWhileKeepingTheWindowsName() throws Exception {
        String fingerprint = HexFormat.ofDelimiter(":").withUpperCase().formatHex(
                MessageDigest.getInstance("SHA-256").digest(certificate("peer.pem").getEncoded()));
        var approvals = new java.util.concurrent.atomic.AtomicInteger();
        checkTls("localhost", "peer.pem", null, SecureTransport.Mode.HYBRID_EX, null, false,
                options -> options.viaAddress("127.0.0.1").withCertificateApproval((presented, trustedByJvm, subject) -> {
                    assertEquals(fingerprint, presented);
                    assertFalse(trustedByJvm);
                    approvals.incrementAndGet();
                    return true;
                }), false);
        assertEquals(1, approvals.get());
    }

    /**
     * Reports trusted CA certificates to the application policy before sign-in.
     * @throws Exception if the loopback transport or certificate fixture fails
     */
    @Test
    void reportsWhenTheJvmTrustsThePeer() throws Exception {
        var approvals = new java.util.concurrent.atomic.AtomicInteger();
        checkTls("localhost", "peer.pem", clientTrust(true), SecureTransport.Mode.HYBRID_EX, null, false,
                options -> options.viaAddress("127.0.0.1").withCertificateApproval((fingerprint, trustedByJvm, subject) -> {
                    assertTrue(trustedByJvm);
                    approvals.incrementAndGet();
                    return true;
                }), false);
        assertEquals(1, approvals.get());
    }

    /**
     * An unnamed endpoint must approve its fingerprint even if the CA is already trusted.
     * @throws Exception if the loopback transport or certificate fixture fails
     */
    @Test
    void requiresFingerprintApprovalWithoutWindowsName() throws Exception {
        String fingerprint = HexFormat.ofDelimiter(":").withUpperCase().formatHex(
                MessageDigest.getInstance("SHA-256").digest(certificate("peer.pem").getEncoded()));
        var approvals = new java.util.concurrent.atomic.AtomicInteger();
        checkTls("127.0.0.1", "peer.pem", clientTrust(true), SecureTransport.Mode.HYBRID_EX, null, false,
                options -> unnamed(options, RdpOptions.Authentication.NTLM_V2, (presented, trustedByJvm, subject) -> {
                    assertEquals(fingerprint, presented);
                    assertFalse(trustedByJvm);
                    assertTrue(subject.contains("CN=localhost"));
                    approvals.incrementAndGet();
                    return true;
                }), false);
        assertEquals(1, approvals.get());
        checkTls("127.0.0.1", "peer.pem", null, SecureTransport.Mode.HYBRID,
                RdpEvent.Reason.CERTIFICATE, false, options -> unnamed(options,
                        RdpOptions.Authentication.NTLM_V2, (presented, trusted, subject) -> false), true);
    }

    /** Kerberos and connections without an approval policy require an expected Windows name. */
    @Test
    void rejectsUnnamedKerberosAndUncheckedNtlm() {
        var options = options("127.0.0.1", 3389, Duration.ofSeconds(2));
        assertThrows(IllegalArgumentException.class, () -> unnamed(options, RdpOptions.Authentication.KERBEROS,
                (fingerprint, trusted, subject) -> true));
        assertThrows(IllegalArgumentException.class, () -> unnamed(options, RdpOptions.Authentication.NTLM_V2, null));
    }

    /**
     * Copies the fixture with a TCP endpoint independent of the Windows identity.
     * @param options original endpoint settings
     * @param authentication authentication mechanism to validate
     * @param approval fingerprint policy supplied to the session
     * @return fingerprint-only options
     */
    private static RdpOptions unnamed(RdpOptions options, RdpOptions.Authentication authentication,
                                      RdpOptions.CertificateApproval approval) {
        return new RdpOptions("", options.port(), options.domain(), options.user(), options.password(),
                options.layout(), options.width(), options.height(), options.timeout(), authentication,
                0, "127.0.0.1", approval);
    }

    /**
     * Checks that rejected, wrong-name and expired certificates stop authentication before credentials.
     * @throws Exception if the loopback transport or certificate fixture fails
     */
    @Test
    void stopsBeforeCredSspIfTheCertificateCannotBeApproved() throws Exception {
        var mode = SecureTransport.Mode.HYBRID;
        var rejected = RdpEvent.Reason.CERTIFICATE;
        checkTls("localhost", "peer.pem", null, mode, rejected, false,
                options -> options.viaAddress("127.0.0.1")
                        .withCertificateApproval((fingerprint, trusted, subject) -> false), true);
        RdpOptions.CertificateApproval mustNotAsk = (fingerprint, trusted, subject) -> {
            throw new AssertionError("Invalid certificates must fail before asking the operator");
        };
        checkTls("127.0.0.1", "peer.pem", null, mode, rejected, false,
                options -> options.withCertificateApproval(mustNotAsk), true);
        checkTls("localhost", "expired.pem", null, mode, rejected, false,
                options -> options.viaAddress("127.0.0.1").withCertificateApproval(mustNotAsk), true);
        checkTls("localhost", "expired.pem", null, mode, rejected, false,
                options -> unnamed(options, RdpOptions.Authentication.NTLM_V2, mustNotAsk), true);
    }

    /**
     * Cancels the session during negotiation and during a TLS read.
     * @throws Exception if the stalled transport fixture cannot run
     */
    @Test
    void abortsNegotiationAndTlsViaSession() throws Exception {
        checkStalled(false, false);
        checkStalled(true, false);
        checkStalled(true, true);
    }

    /**
     * A cancellation at the connecting stage closes the socket even before connect starts.
     * @throws Exception if the loopback fixture cannot be created or the wait is interrupted
     */
    @Test
    void abortsBeforeTcpConnect() throws Exception {
        var received = new LinkedBlockingQueue<RdpEvent>();
        var ready = new CountDownLatch(1);
        var proceed = new CountDownLatch(1);
        try (var listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var session = SessionConnection.start(
                     options("localhost", listener.getLocalPort(), Duration.ofSeconds(5)),
                     new TransportDriver(), event -> {
                         if (event instanceof RdpEvent.Progress) {
                             ready.countDown();
                             try {
                                 proceed.await();
                             } catch (InterruptedException stopped) {
                                 Thread.currentThread().interrupt();
                             }
                         }
                         received.add(event);
                     })) {
            assertTrue(ready.await(2, TimeUnit.SECONDS));
            session.close();
            proceed.countDown();
            received.poll(2, TimeUnit.SECONDS);
            var outcome = (RdpEvent.Ended) received.poll(2, TimeUnit.SECONDS);
            assertEquals(RdpEvent.Stage.CONNECTING, outcome.stage());
            assertEquals(RdpEvent.Reason.CANCELLED, outcome.reason());
            listener.setSoTimeout(100);
            assertThrows(java.net.SocketTimeoutException.class, listener::accept);
        } finally {
            proceed.countDown();
        }
    }

    /**
     * Asserts expected validation and protected data transfer on a loopback connection.
     * @param host name the client validates
     * @param certificate test leaf to present
     * @param trust trust managers for this case
     * @param mode mode returned by the peer
     * @param failure expected failure or null on success
     * @throws Exception if the fixture or transport cannot run
     */
    private static void checkTls(String host, String certificate, TrustManager[] trust,
                                 SecureTransport.Mode mode, RdpEvent.Reason failure) throws Exception {
        checkTls(host, certificate, trust, mode, failure, false);
    }

    /**
     * Tests a TLS peer on loopback with an optional independent logical Windows port.
     * @param host name the client validates
     * @param certificate test leaf to present
     * @param trust trust managers for this case
     * @param mode mode returned by the peer
     * @param failure expected failure or null on success
     * @param forward whether to use the listener as a forwarded port
     * @throws Exception if the fixture or transport cannot run
     */
    private static void checkTls(String host, String certificate, TrustManager[] trust,
                                 SecureTransport.Mode mode, RdpEvent.Reason failure, boolean forward) throws Exception {
        checkTls(host, certificate, trust, mode, failure, forward, UnaryOperator.identity(), false);
    }

    /**
     * Exercises the transport with optional fingerprint approval and the actual sign-in entry point.
     * @param host name the client validates
     * @param certificate test leaf to present
     * @param trust explicit trust managers for regular TLS cases
     * @param mode mode returned by the peer
     * @param failure expected failure or null on success
     * @param forward whether to use the listener as a forwarded port
     * @param configure additional route and certificate settings
     * @param authenticate whether to run the sign-in entry point on the failure path
     * @throws Exception if the fixture or transport cannot run
     */
    private static void checkTls(String host, String certificate, TrustManager[] trust,
                                 SecureTransport.Mode mode, RdpEvent.Reason failure, boolean forward,
                                 UnaryOperator<RdpOptions> configure, boolean authenticate) throws Exception {
        var tls = serverContext(certificate);
        try (var listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
             var transport = new SecureTransport()) {
            var server = new FutureTask<Void>(() -> {
                try (var raw = listener.accept()) {
                    raw.setSoTimeout(2000);
                    assertArrayEquals(HexFormat.of().parseHex(REQUEST), raw.getInputStream().readNBytes(19));
                    byte[] reply = confirm(mode);
                    raw.getOutputStream().write(reply, 0, 3);
                    Thread.sleep(Duration.ofMillis(10));
                    raw.getOutputStream().write(reply, 3, reply.length - 3);
                    try (var secure = (SSLSocket) tls.getSocketFactory().createSocket(
                            raw, "localhost", listener.getLocalPort(), true)) {
                        secure.setUseClientMode(false);
                        secure.startHandshake();
                        secure.getOutputStream().write(42);
                    } catch (SSLException | SocketException error) {
                        if (failure == null) {
                            throw error;
                        }
                    }
                }
                return null;
            });
            Thread.startVirtualThread(server);
            int port = listener.getLocalPort();
            var options = configure.apply(forward ? options(host, 3389, Duration.ofSeconds(2)).viaLocalPort(port)
                    : options(host, port, Duration.ofSeconds(2)));
            if (failure == null) {
                var connected = transport.connect(options, ignored -> { }, trust);
                assertEquals(mode, connected.mode());
                assertEquals(42, connected.socket().getInputStream().read());
            } else {
                var error = assertThrows(RdpFailure.class, () -> {
                    if (authenticate) {
                        transport.authenticate(options, stage -> {
                            if (stage == RdpEvent.Stage.AUTHENTICATING) {
                                throw new AssertionError("Certificate rejection must precede CredSSP");
                            }
                        });
                    } else {
                        transport.connect(options, ignored -> { }, trust);
                    }
                });
                assertEquals(failure, error.reason);
            }
            server.get(3, TimeUnit.SECONDS);
        }
    }

    /**
     * Runs a peer that stops replying at a selected stage.
     * @param tls whether it sends the negotiation reply before stalling
     * @param deadline whether the session deadline, rather than explicit close, aborts the connection
     * @throws Exception if the fixture or transport cannot run
     */
    private static void checkStalled(boolean tls, boolean deadline) throws Exception {
        var events = new LinkedBlockingQueue<RdpEvent>();
        var ready = new CountDownLatch(1);
        try (var listener = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            var server = new FutureTask<Void>(() -> {
                try (var peer = listener.accept()) {
                    peer.setSoTimeout(4000);
                    assertArrayEquals(HexFormat.of().parseHex(REQUEST), peer.getInputStream().readNBytes(19));
                    if (tls) {
                        peer.getOutputStream().write(confirm(SecureTransport.Mode.HYBRID));
                        assertTrue(peer.getInputStream().read() >= 0);
                    }
                    ready.countDown();
                    peer.getInputStream().transferTo(java.io.OutputStream.nullOutputStream());
                }
                return null;
            });
            Thread.startVirtualThread(server);
            var driver = new TransportDriver();
            try (var session = SessionConnection.start(
                    options("localhost", listener.getLocalPort(), Duration.ofMillis(deadline ? 1000 : 5000)),
                    driver, events::add)) {
                assertTrue(ready.await(2, TimeUnit.SECONDS));
                if (!deadline) {
                    session.close();
                }
                RdpEvent event;
                do {
                    event = events.poll(2, TimeUnit.SECONDS);
                } while (event instanceof RdpEvent.Progress);
                var outcome = (RdpEvent.Ended) event;
                assertEquals(deadline ? RdpEvent.Reason.TIMEOUT : RdpEvent.Reason.CANCELLED, outcome.reason());
                assertEquals(tls ? RdpEvent.Stage.TLS : RdpEvent.Stage.NEGOTIATING_SECURITY, outcome.stage());
            }
            server.get(4, TimeUnit.SECONDS);
        }
    }

    /**
     * Captures the transport failure raised by the supplied negotiation reply.
     * @param encoded reply in hexadecimal
     * @return negotiation failure for the fixture reply
     */
    private static RdpFailure negotiationFailure(String encoded) {
        return assertThrows(RdpFailure.class,
                () -> SecureTransport.readConfirm(input(encoded)));
    }

    /**
     * Wraps a hexadecimal negotiation reply as an input stream.
     * @param encoded binary fixture in hexadecimal
     * @return input over the decoded bytes
     */
    private static DataInputStream input(String encoded) {
        return new DataInputStream(new ByteArrayInputStream(HexFormat.of().parseHex(encoded)));
    }

    /**
     * Builds a connection confirmation for the selected security mode.
     * @param mode selected NLA mode
     * @return serialized Connection Confirm
     */
    private static byte[] confirm(SecureTransport.Mode mode) {
        return HexFormat.of().parseHex("030000130ed0000000000002000800"
                + (mode == SecureTransport.Mode.HYBRID ? "02" : "08") + "000000");
    }

    /**
     * Creates connection options for a loopback test endpoint.
     * @param host requested host
     * @param port peer port
     * @param deadline connection timeout
     * @return options whose credential supplier must remain unused
     */
    private static RdpOptions options(String host, int port, Duration deadline) {
        return new RdpOptions(host, port, "EXAMPLE", "test", () -> {
            throw new AssertionError("TLS must not acquire credentials");
        }, RdpOptions.Layout.US, 1280, 720, deadline);
    }

    /**
     * Creates the client's test trust managers with or without the fixture CA.
     * @param trustFixtureCa whether to include the fixture CA
     * @return JSSE trust managers for the fixture
     * @throws Exception if the trust store cannot be loaded
     */
    private static TrustManager[] clientTrust(boolean trustFixtureCa) throws Exception {
        if (!trustFixtureCa) {
            return null;
        }
        var storage = KeyStore.getInstance("PKCS12");
        storage.load(null);
        storage.setCertificateEntry("CA", certificate("ca.pem"));
        var factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        factory.init(storage);
        return factory.getTrustManagers();
    }

    /**
     * Builds the TLS context for the fixture server's selected leaf certificate.
     * @param leaf certificate to present
     * @return server SSL context for loopback
     * @throws Exception if fixture keys cannot be loaded
     */
    private static SSLContext serverContext(String leaf) throws Exception {
        String key = new String(resource("peer.key"), StandardCharsets.US_ASCII);
        byte[] der = Base64.getMimeDecoder().decode(key.replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", ""));
        var privateKey = KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(der));
        var storage = KeyStore.getInstance("PKCS12");
        storage.load(null);
        var password = new char[0];
        storage.setKeyEntry("peer", privateKey, password,
                new Certificate[] {certificate(leaf), certificate("ca.pem")});
        var factory = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        factory.init(storage, password);
        var context = SSLContext.getInstance("TLS");
        context.init(factory.getKeyManagers(), null, null);
        return context;
    }

    /**
     * Reads the named X.509 certificate fixture.
     * @param name test certificate filename
     * @return the parsed certificate
     * @throws Exception if the fixture cannot be read or parsed
     */
    private static Certificate certificate(String name) throws Exception {
        return CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(resource(name)));
    }

    /**
     * Loads a TLS fixture from the classpath.
     * @param name TLS fixture name
     * @return fixture content
     * @throws IOException if the fixture cannot be read
     */
    private static byte[] resource(String name) throws IOException {
        try (var stream = Objects.requireNonNull(SecureTransportTest.class.getResourceAsStream("/tls/" + name))) {
            return stream.readAllBytes();
        }
    }

    /** Runs the negotiated transport through the production session's cancellation path. */
    private static final class TransportDriver implements SessionConnection.Driver {

        /** Creates a driver that owns a new transport. */
        private TransportDriver() {
        }

        /** Transport aborted by the session. */
        private final SecureTransport transport = new SecureTransport();

        /**
         * Runs transport negotiation and forwards progress to the session.
         * @param options connection and timeout settings
         * @param connection session receiving transport progress
         * @throws IOException if the negotiation or transport fails
         */
        @Override
        public void run(RdpOptions options, SessionConnection connection) throws IOException {
            try {
                transport.connect(options, stage -> connection.publish(new RdpEvent.Progress(stage)), null);
            } catch (java.security.GeneralSecurityException error) {
                throw new IllegalStateException(error);
            }
        }

        /**
         * Fails the fixture if input arrives before activation.
         * @param input unexpected input event
         */
        @Override
        public void write(RdpInput input) {
            throw new AssertionError("Input before activation");
        }

        /** Closes the transport to interrupt the pending negotiation. */
        @Override
        public void abort() {
            try {
                transport.close();
            } catch (IOException error) {
                throw new java.io.UncheckedIOException(error);
            }
        }
    }
}
