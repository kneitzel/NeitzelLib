package de.neitzel.rdp;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.security.cert.CertificateException;
import java.security.cert.X509Certificate;
import java.util.HexFormat;
import java.util.OptionalLong;
import java.util.function.Consumer;

import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

import de.neitzel.rdp.RdpEvent.Reason;
import de.neitzel.rdp.RdpEvent.Stage;

/** Opens a direct RDP connection through X.224 negotiation and a fresh TLS handshake. */
final class SecureTransport implements AutoCloseable {

    /** Creates an unattached transport. */
    SecureTransport() {
    }

    /** TPKT and X.224 Connection Request with SSL, HYBRID and HYBRID_EX offered. */
    private static final byte[] REQUEST = {
        3, 0, 0, 19, 14, (byte) 0xe0, 0, 0, 0, 0, 0, 1, 0, 8, 0, 11, 0, 0, 0
    };

    /**
     * Records the usual chain validation result for the fingerprint policy. SunJSSE applies
     * the socket's endpoint identification and algorithm constraints around this manager.
     */
    private static final class FingerprintHandshake implements X509TrustManager {
        /** Standard X.509 validator. */
        private final X509TrustManager standard;
        /** Whether the standard validator trusted the chain presented in this handshake. */
        private boolean trustedByJvm;

        /**
         * Finds a standard X.509 validator for this handshake.
         * @param trust explicit trust managers, or null to use JVM defaults
         * @throws GeneralSecurityException if no X.509 trust manager is available
         */
        FingerprintHandshake(TrustManager[] trust) throws GeneralSecurityException {
            if (trust == null) {
                var factory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
                factory.init((KeyStore) null);
                trust = factory.getTrustManagers();
            }
            for (TrustManager candidate : trust) {
                if (candidate instanceof X509TrustManager x509) {
                    standard = x509;
                    return;
                }
            }
            throw new GeneralSecurityException("No X.509 trust manager");
        }

        /** {@inheritDoc} */
        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            throw new CertificateException("Client certificates are not accepted");
        }

        /** {@inheritDoc} */
        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) throws CertificateException {
            if (chain == null || chain.length == 0) {
                throw new CertificateException("Missing server certificate");
            }
            chain[0].checkValidity();
            try {
                standard.checkServerTrusted(chain, authType);
                trustedByJvm = true;
            } catch (CertificateException untrusted) {
                trustedByJvm = false;
            }
        }

        /** {@inheritDoc} */
        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }

    /** Raw socket. Keeping it allows cancellation even during TLS. */
    private final Socket raw = new Socket();

    /**
     * Negotiates NLA and validates the endpoint over the same socket.
     * @param options requested endpoint
     * @param stage reports progress before each potentially blocking operation
     * @param trust explicit trust managers, or null for JSSE defaults
     * @return the TLS stream, peer certificate and selected NLA mode
     * @throws IOException if the stream fails or the reply is malformed
     * @throws GeneralSecurityException if JSSE cannot be initialized
     */
    Connected connect(RdpOptions options, Consumer<Stage> stage, TrustManager[] trust)
            throws IOException, GeneralSecurityException {
        var destination = options.localForwardPort() == 0
                ? new InetSocketAddress(options.connectionAddress(), options.port())
                : new InetSocketAddress("127.0.0.1", options.localForwardPort());
        raw.connect(destination);
        stage.accept(Stage.NEGOTIATING_SECURITY);
        raw.getOutputStream().write(REQUEST);
        Mode mode = readConfirm(new DataInputStream(raw.getInputStream()));
        stage.accept(Stage.TLS);
        var approval = options.certificateApproval();
        var fingerprintHandshake = approval == null ? null : new FingerprintHandshake(trust);
        SSLContext context = approval == null ? SSLContext.getInstance("TLS") : SSLContext.getInstance("TLS", "SunJSSE");
        context.init(null, fingerprintHandshake == null ? trust : new TrustManager[] {fingerprintHandshake}, null);
        boolean named = !options.host().isEmpty();
        String tlsHost = named ? options.host() : destination.getHostString();
        var socket = (SSLSocket) context.getSocketFactory().createSocket(raw, tlsHost, options.port(), true);
        try {
            var parameters = socket.getSSLParameters();
            if (named) {
                parameters.setEndpointIdentificationAlgorithm("HTTPS");
            }
            socket.setSSLParameters(parameters);
            socket.startHandshake();
            var peer = (X509Certificate) socket.getSession().getPeerCertificates()[0];
            if (fingerprintHandshake != null) {
                approvePeer(approval, peer, named && fingerprintHandshake.trustedByJvm);
            }
            return new Connected(socket, peer, mode);
        } catch (SSLException failure) {
            if (causedByCertificate(failure)) {
                throw new RdpFailure(Reason.CERTIFICATE, OptionalLong.empty(), failure);
            }
            throw failure;
        }
    }

    /**
     * Requires approval of the peer that completed TLS before allowing CredSSP to begin.
     * @param approval client policy for trusting a fingerprint
     * @param peer leaf certificate from the completed handshake
     * @param trustedByJvm whether the configured name and certificate chain passed validation
     * @throws GeneralSecurityException if the certificate cannot be encoded or hashed
     * @throws IOException if approval is declined or interrupted
     */
    private static void approvePeer(RdpOptions.CertificateApproval approval, X509Certificate peer, boolean trustedByJvm)
            throws GeneralSecurityException, IOException {
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(peer.getEncoded());
        String fingerprint = HexFormat.ofDelimiter(":").withUpperCase().formatHex(digest);
        try {
            if (!approval.approve(fingerprint, trustedByJvm, peer.getSubjectX500Principal().getName())) {
                throw new RdpFailure(Reason.CERTIFICATE, OptionalLong.empty(), null);
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new InterruptedIOException("Certificate approval interrupted");
        }
    }

    /**
     * Opens the secure stream and authenticates before handing it to MCS.
     * @param options endpoint and Windows credentials
     * @param stage reports milestones on the caller's protocol worker
     * @return the authenticated stream and original security selection
     * @throws IOException if the stream or authentication exchange fails
     * @throws GeneralSecurityException if the JDK cannot configure security
     */
    Connected authenticate(RdpOptions options, Consumer<Stage> stage) throws IOException, GeneralSecurityException {
        Connected connection = connect(options, stage, null);
        stage.accept(Stage.AUTHENTICATING);
        if (raw.isClosed() || Thread.currentThread().isInterrupted()) {
            throw new java.net.SocketException("RDP authentication cancelled");
        }
        CredSsp.authenticate(connection, options);
        stage.accept(Stage.AUTHENTICATED);
        return connection;
    }

    /**
     * Reads exactly one bounded TPKT Connection Confirm, leaving subsequent bytes in the stream.
     * @param input unbuffered socket input
     * @return the selected NLA mode
     * @throws IOException for truncation, invalid framing or unsupported negotiation
     */
    static Mode readConfirm(DataInputStream input) throws IOException {
        int version = input.readUnsignedByte();
        int reserved = input.readUnsignedByte();
        int length = input.readUnsignedShort();
        if (version != 3 || reserved != 0 || (length != 11 && length != 19)) {
            throw new RdpFailure(Reason.PROTOCOL, OptionalLong.empty(), null);
        }
        byte[] body = input.readNBytes(length - 4);
        if (body.length != length - 4) {
            throw new EOFException("Incomplete X.224 Connection Confirm");
        }
        if (Byte.toUnsignedInt(body[0]) != body.length - 1 || Byte.toUnsignedInt(body[1]) != 0xd0
                || body[2] != 0 || body[3] != 0 || body[6] != 0) {
            throw new RdpFailure(Reason.PROTOCOL, OptionalLong.empty(), null);
        }
        if (length == 11) {
            throw new RdpFailure(Reason.UNSUPPORTED_SECURITY, OptionalLong.empty(), null);
        }
        ByteBuffer data = ByteBuffer.wrap(body, 7, 8).order(ByteOrder.LITTLE_ENDIAN);
        int type = Byte.toUnsignedInt(data.get());
        data.get(); // Server flags are independent of the selected NLA mode.
        if (data.getShort() != 8 || (type != 2 && type != 3)) {
            throw new RdpFailure(Reason.PROTOCOL, OptionalLong.empty(), null);
        }
        long value = Integer.toUnsignedLong(data.getInt());
        if (type == 3) {
            throw new RdpFailure(Reason.UNSUPPORTED_SECURITY, OptionalLong.of(value), null);
        }
        return switch ((int) value) {
            case 2 -> Mode.HYBRID;
            case 8 -> Mode.HYBRID_EX;
            default -> throw new RdpFailure(Reason.UNSUPPORTED_SECURITY, OptionalLong.empty(), null);
        };
    }

    /**
     * Checks the JSSE cause chain for certificate and hostname validation errors.
     * @param failure TLS exception
     * @return whether the installed trust manager rejected the certificate
     */
    private static boolean causedByCertificate(SSLException failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof java.security.cert.CertificateException
                    || cause instanceof java.security.cert.CertPathValidatorException) {
                return true;
            }
        }
        return false;
    }

    /**
     * Closes the connection, interrupting a pending connect, read or handshake.
     * @throws IOException if closing the socket fails
     */
    @Override
    public void close() throws IOException {
        raw.close();
    }

    /** NLA modes supported by the direct connection profile. */
    enum Mode {
        /** CredSSP followed by MCS. */
        HYBRID,
        /** CredSSP followed by the early authorization result. */
        HYBRID_EX
    }

    /**
     * A verified TLS transport ready for CredSSP.
     * @param socket layered TLS socket owned by this transport
     * @param peer remote certificate used for the CredSSP binding
     * @param mode mode selected in the X.224 reply
     */
    record Connected(SSLSocket socket, X509Certificate peer, Mode mode) {
    }

}
