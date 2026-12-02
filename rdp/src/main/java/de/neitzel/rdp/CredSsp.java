package de.neitzel.rdp;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.OptionalLong;

import org.ietf.jgss.GSSException;

import de.neitzel.rdp.RdpEvent.Reason;
import de.neitzel.rdp.SecureTransport.Mode;

/** CredSSP v5/v6 password delegation inside the verified TLS connection. */
final class CredSsp {

    /** DER version field for a client supporting CredSSP v6. */
    private static final byte[] VERSION = integer(0, 6);
    /** Client direction for the binding digest, including its terminating NUL. */
    private static final byte[] CLIENT_LABEL =
            "CredSSP Client-To-Server Binding Hash\0".getBytes(StandardCharsets.US_ASCII);
    /** Server direction for the binding digest, including its terminating NUL. */
    private static final byte[] SERVER_LABEL =
            "CredSSP Server-To-Client Binding Hash\0".getBytes(StandardCharsets.US_ASCII);
    /** Nonces bind the proof to an individual CredSSP exchange. */
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Utility class. */
    private CredSsp() {
    }

    /**
     * Authenticates with the configured Windows mechanism.
     * @param connection verified TLS transport
     * @param options Windows account and service host
     * @throws IOException for stream or peer failure
     * @throws GeneralSecurityException if authentication cannot be established
     */
    static void authenticate(SecureTransport.Connected connection, RdpOptions options)
            throws IOException, GeneralSecurityException {
        char[] password = options.password().acquire();
        try (Mechanism mechanism = switch (options.authentication()) {
            case KERBEROS -> KerberosContext.login(options, password);
            case NTLM_V2 -> new NtlmContext(options, password);
        }) {
            var input = new DataInputStream(connection.socket().getInputStream());
            exchange(input, connection.socket().getOutputStream(), connection.peer().getPublicKey().getEncoded(),
                    connection.mode(), options, password, mechanism);
        } catch (GSSException failure) {
            Reason reason = failure.getMajor() == GSSException.BAD_MECH
                    ? Reason.UNSUPPORTED_SECURITY : Reason.AUTHENTICATION;
            throw new RdpFailure(reason, OptionalLong.empty(), failure);
        } finally {
            Arrays.fill(password, '\0');
        }
    }

    /**
     * Drives the CredSSP exchange using the established trust and the supplied GSS mechanism.
     * @param input verified TLS input
     * @param output verified TLS output
     * @param peerKey DER-encoded SubjectPublicKeyInfo
     * @param mode selected RDP security mode
     * @param options Windows account
     * @param password transient password from the options
     * @param mechanism message protection and mechanism token exchange
     * @throws IOException for invalid peer messages or stream errors
     * @throws GeneralSecurityException if SHA-256 cannot be initialized
     * @throws GSSException if the mechanism fails
     */
    static void exchange(DataInputStream input, OutputStream output, byte[] peerKey, Mode mode,
                         RdpOptions options, char[] password, Mechanism mechanism)
            throws IOException, GeneralSecurityException, GSSException {
        byte[] incoming = new byte[0];
        for (int round = 0; round < 16; round++) {
            byte[] token = mechanism.step(incoming);
            if (mechanism.established()) {
                delegate(input, output, peerKey, mode, options, password, mechanism, token);
                return;
            }
            if (token == null || token.length == 0) {
                throw new RdpFailure(Reason.AUTHENTICATION, OptionalLong.empty(), null);
            }
            send(output, tokens(token));
            var reply = readReply(input);
            if (reply.token() == null || reply.proof() != null) {
                throw new RdpFailure(Reason.PROTOCOL, OptionalLong.empty(), null);
            }
            incoming = reply.token();
        }
        throw new RdpFailure(Reason.AUTHENTICATION, OptionalLong.empty(), null);
    }

    /**
     * Binds the context to the TLS peer, then delegates the password.
     * @param input verified TLS input
     * @param output verified TLS output
     * @param peerKey DER-encoded SubjectPublicKeyInfo
     * @param mode selected RDP security mode
     * @param options Windows account
     * @param password transient password
     * @param mechanism established message protection context
     * @param lastToken final outgoing mechanism token, if any
     * @throws IOException for invalid peer messages or stream errors
     * @throws GeneralSecurityException if SHA-256 cannot be initialized
     * @throws GSSException if message protection fails
     */
    private static void delegate(DataInputStream input, OutputStream output, byte[] peerKey, Mode mode,
                                 RdpOptions options, char[] password, Mechanism mechanism, byte[] lastToken)
            throws IOException, GeneralSecurityException, GSSException {
        byte[] nonce = new byte[32];
        RANDOM.nextBytes(nonce);
        var keyInfo = new Der(peerKey).nested(0x30);
        keyInfo.nested(0x30); // Algorithm identifier.
        byte[] bits = Der.read(keyInfo, 3);
        keyInfo.end();
        if (bits.length < 2 || bits[0] != 0) {
            throw new RdpFailure(Reason.CERTIFICATE, OptionalLong.empty(), null);
        }
        byte[] publicKey = Arrays.copyOfRange(bits, 1, bits.length);
        byte[] proof = mechanism.wrap(binding(CLIENT_LABEL, nonce, publicKey));
        send(output, tokens(lastToken), field(3, 4, proof), field(5, 4, nonce));
        var reply = readReply(input);
        if (reply.proof() == null || reply.token() != null || !MessageDigest.isEqual(
                binding(SERVER_LABEL, nonce, publicKey), mechanism.unwrap(reply.proof()))) {
            throw new RdpFailure(Reason.AUTHENTICATION, OptionalLong.empty(), null);
        }
        send(output, field(2, 4, wrapCredentials(options, password, mechanism)));
        if (mode == Mode.HYBRID_EX) {
            int result = Integer.reverseBytes(input.readInt());
            if (result != 0) {
                throw new RdpFailure(Reason.AUTHORIZATION, OptionalLong.of(Integer.toUnsignedLong(result)), null);
            }
        }
    }

    /**
     * Wraps password credentials and clears the intermediate plaintext copies.
     * @param options Windows account
     * @param password transient password
     * @param mechanism established message protection context
     * @return protected TSCredentials
     * @throws GSSException if the credentials cannot be sealed
     */
    private static byte[] wrapCredentials(RdpOptions options, char[] password, Mechanism mechanism)
            throws GSSException {
        var utf16 = new byte[Math.multiplyExact(password.length, 2)];
        for (int i = 0; i < password.length; i++) {
            utf16[2 * i] = (byte) password[i];
            utf16[2 * i + 1] = (byte) (password[i] >>> 8);
        }
        byte[] encodedPassword = Der.encode(4, utf16);
        byte[] passwordField = Der.encode(0xa2, encodedPassword);
        byte[] passwordCreds = Der.encode(0x30,
                field(0, 4, options.domain().getBytes(StandardCharsets.UTF_16LE)),
                field(1, 4, options.user().getBytes(StandardCharsets.UTF_16LE)), passwordField);
        byte[] credentialsOctets = Der.encode(4, passwordCreds);
        byte[] credentialsField = Der.encode(0xa1, credentialsOctets);
        byte[] credentials = Der.encode(0x30, integer(0, 1), credentialsField);
        try {
            return mechanism.wrap(credentials);
        } finally {
            for (byte[] copy : new byte[][] {
                utf16, encodedPassword, passwordField, passwordCreds, credentialsOctets, credentialsField, credentials
            }) {
                Arrays.fill(copy, (byte) 0);
            }
        }
    }

    /**
     * Reads a server TSRequest and checks fields legal for negotiation and binding.
     * @param input verified TLS input
     * @return token or peer proof carried by the request
     * @throws IOException if a field is invalid or the peer reports an error
     */
    private static Reply readReply(DataInputStream input) throws IOException {
        var fields = new Der(Der.read(input, 0x30));
        byte[] version = fields.field(0, 2);
        if (version.length == 0 || version[0] < 0
                || (version.length > 1 && version[0] == 0 && version[1] >= 0)) {
            throw new RdpFailure(Reason.PROTOCOL, OptionalLong.empty(), null);
        }
        if (version.length == 1 && version[0] < 5) {
            throw new RdpFailure(Reason.UNSUPPORTED_SECURITY, OptionalLong.empty(), null);
        }
        byte[] token = null;
        byte[] proof = null;
        for (int previous = 0; fields.available() > 0; ) {
            fields.mark(1);
            int field = fields.readUnsignedByte() - 0xa0;
            fields.reset();
            if (field <= previous) {
                throw new RdpFailure(Reason.PROTOCOL, OptionalLong.empty(), null);
            }
            previous = field;
            switch (field) {
                case 1 -> {
                    var wrapper = fields.nested(0xa1);
                    var list = wrapper.nested(0x30);
                    var entry = list.nested(0x30);
                    token = entry.field(0, 4);
                    entry.end();
                    list.end();
                    wrapper.end();
                }
                case 3 -> proof = fields.field(3, 4);
                case 4 -> throw new RdpFailure(Reason.AUTHENTICATION, OptionalLong.of(fields.integer(4)), null);
                default -> throw new RdpFailure(Reason.PROTOCOL, OptionalLong.empty(), null);
            }
        }
        return new Reply(token, proof);
    }

    /**
     * Encodes a mechanism token when one is present.
     * @param token mechanism output or null
     * @return encoded optional negoTokens field
     */
    private static byte[] tokens(byte[] token) {
        return token == null || token.length == 0 ? new byte[0]
                : field(1, 0x30, Der.encode(0x30, field(0, 4, token)));
    }

    /**
     * Sends one DER TSRequest including the version field.
     * @param output verified TLS output
     * @param fields encoded optional fields, in order
     * @throws IOException if the request cannot be sent
     */
    private static void send(OutputStream output, byte[]... fields) throws IOException {
        byte[][] contents = new byte[fields.length + 1][];
        contents[0] = VERSION;
        System.arraycopy(fields, 0, contents, 1, fields.length);
        output.write(Der.encode(0x30, contents));
        output.flush();
    }

    /**
     * Encodes a small positive integer in an explicit context tag.
     * @param number context field number
     * @param value small integer
     * @return encoded integer field
     */
    private static byte[] integer(int number, int value) {
        return field(number, 2, new byte[] {(byte) value});
    }

    /**
     * Encodes a DER value in an explicit context tag.
     * @param number context field number
     * @param tag inner element tag
     * @param bytes element value
     * @return encoded field
     */
    private static byte[] field(int number, int tag, byte[] bytes) {
        return Der.encode(0xa0 + number, Der.encode(tag, bytes));
    }

    /**
     * Computes the SHA-256 binding for one exchange direction.
     * @param label binding label with its NUL terminator
     * @param nonce client nonce
     * @param publicKey certificate subject public key bits
     * @return binding digest
     * @throws GeneralSecurityException if SHA-256 is unavailable
     */
    private static byte[] binding(byte[] label, byte[] nonce, byte[] publicKey) throws GeneralSecurityException {
        var digest = MessageDigest.getInstance("SHA-256");
        digest.update(label);
        digest.update(nonce);
        return digest.digest(publicKey);
    }

    /**
     * Server fields used by the client.
     * @param token mechanism token, if present
     * @param proof protected public-key binding, if present
     */
    private record Reply(byte[] token, byte[] proof) {
    }

    /** Mechanism operations used by CredSSP, implemented by the Kerberos and NTLMv2 contexts. */
    interface Mechanism extends AutoCloseable {
        /**
         * Advances the mechanism.
         * @param input peer token
         * @return outgoing token, if any
         * @throws GSSException on negotiation failure
         * @throws IOException if the authentication token cannot be processed
         */
        byte[] step(byte[] input) throws GSSException, IOException;

        /**
         * Releases owned credentials and mechanism state.
         * @throws RdpFailure if disposal fails
         */
        @Override
        default void close() throws RdpFailure {
        }

        /**
         * Reports whether the authentication context can protect the delegation messages.
         * @return whether the context can seal delegation messages
         */
        boolean established();

        /**
         * Seals a CredSSP payload.
         * @param plaintext payload to protect
         * @return protected token
         * @throws GSSException if confidentiality cannot be provided
         */
        byte[] wrap(byte[] plaintext) throws GSSException;

        /**
         * Verifies and unwraps a CredSSP payload.
         * @param token protected peer token
         * @return verified plaintext
         * @throws GSSException if the token fails verification
         */
        byte[] unwrap(byte[] token) throws GSSException;
    }
}
