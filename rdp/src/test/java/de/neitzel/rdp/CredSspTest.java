package de.neitzel.rdp;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Exercises CredSSP ordering and payloads against a controlled peer. */
class CredSspTest {

    /** Creates a test instance for the CredSSP exchange fixtures. */
    CredSspTest() {
    }

    /** Public-key bits represented by the certificate fixture below. */
    private static final byte[] KEY = {23, 45, 67};

    /** Compact DER fixture carrying only the fields needed by the binding calculation. */
    private static final byte[] PEER_KEY = {48, 8, 48, 0, 3, 4, 0, 23, 45, 67};

    /** Initial request carries only version and the first GSS token. */
    private static final String INITIAL = "3010a003020106a10930073005a003040101";

    /**
     * Accepts authenticated transcripts with either post-CredSSP transport handoff.
     * @throws Exception if the fixture exchange fails
     */
    @Test
    void handsOffAfterBothNlaModes() throws Exception {
        exchange(SecureTransport.Mode.HYBRID, false, 0);
        exchange(SecureTransport.Mode.HYBRID_EX, false, 0);
    }

    /**
     * Rejects a server proof mismatch before delegating the password.
     * @throws Exception if the fixture cannot perform the binding exchange
     */
    @Test
    void neverDelegatesWhenBindingDiffers() throws Exception {
        exchange(SecureTransport.Mode.HYBRID_EX, true, 0);
    }

    /**
     * Preserves an early authorization failure after authentication.
     * @throws Exception if setting up the authorization-denial exchange fails
     */
    @Test
    void returnsEarlyAuthorizationDenial() throws Exception {
        exchange(SecureTransport.Mode.HYBRID_EX, false, 5);
    }

    /**
     * Rejects older versions and surfaces Windows authentication errors.
     * @throws Exception if the failure-reply fixture cannot be processed
     */
    @Test
    void preservesPeerFailureAndRefusesLegacyBinding() throws Exception {
        var old = failsOnReply("3005a003020104");
        assertEquals(RdpEvent.Reason.UNSUPPORTED_SECURITY, old.reason);
        var rejected = failsOnReply("300da003020106a4060204c000006d");
        assertEquals(RdpEvent.Reason.AUTHENTICATION, rejected.reason);
        assertEquals(0xc000006dL, rejected.serverCode.orElseThrow());
    }

    /** Rejects unbounded DER before allocating or decoding peer contents. */
    @Test
    void boundsIncomingDer() {
        for (String encoded : new String[] {"3080", "3083200000", "308100", "300201"}) {
            byte[] data = HexFormat.of().parseHex(encoded);
            assertThrows(IOException.class, () -> Der.read(new DataInputStream(new ByteArrayInputStream(data)), 48));
        }
    }

    /**
     * Runs the client and a peer that checks each phase before replying.
     * @param mode requested security mode
     * @param badProof whether the peer supplies a wrong binding digest
     * @param authorization HYBRID_EX reply code
     * @throws Exception if the transcript cannot run or a peer times out
     */
    private static void exchange(SecureTransport.Mode mode, boolean badProof, int authorization) throws Exception {
        try (var incoming = new PipedInputStream(16384);
             var toClient = new PipedOutputStream(incoming);
             var fromClient = new PipedInputStream(16384);
             var outgoing = new PipedOutputStream(fromClient)) {
            var clientInput = new DataInputStream(incoming);
            var client = new FutureTask<Void>(() -> {
                try (outgoing) {
                    if (badProof || authorization != 0) {
                        RdpFailure failure = assertThrows(RdpFailure.class, () -> CredSsp.exchange(clientInput,
                                outgoing, PEER_KEY, mode, options(), new char[] {'x'}, new FixtureMechanism()));
                        assertEquals(badProof ? RdpEvent.Reason.AUTHENTICATION : RdpEvent.Reason.AUTHORIZATION,
                                failure.reason);
                        if (!badProof) {
                            assertEquals(authorization, failure.serverCode.orElseThrow());
                        }
                    } else {
                        CredSsp.exchange(clientInput, outgoing, PEER_KEY, mode, options(),
                                new char[] {'x'}, new FixtureMechanism());
                        assertEquals(42, clientInput.readUnsignedByte());
                    }
                }
                return null;
            });
            var peer = new FutureTask<Void>(() -> {
                try (toClient) {
                    var input = new DataInputStream(fromClient);
                    assertArrayEquals(HexFormat.of().parseHex(INITIAL), input.readNBytes(18));
                    toClient.write(HexFormat.of().parseHex("3010a003020106a10930073005a003040102"));
                    toClient.flush();
                    var request = new Der(Der.read(input, 48));
                    assertEquals(6, request.integer(0));
                    var token = request.nested(0xa1).nested(48).nested(48);
                    assertArrayEquals(new byte[] {3}, token.field(0, 4));
                    byte[] proof = request.field(3, 4);
                    byte[] nonce = request.field(5, 4);
                    assertEquals(32, nonce.length);
                    request.end();
                    assertArrayEquals(hash("Client-To-Server", nonce), proof);
                    byte[] serverProof = hash("Server-To-Client", nonce);
                    if (badProof) {
                        serverProof[0] ^= 1;
                    }
                    toClient.write(Der.encode(48, HexFormat.of().parseHex("a003020106"),
                            Der.encode(0xa3, Der.encode(4, serverProof))));
                    toClient.flush();
                    if (badProof) {
                        assertEquals(-1, input.read());
                        return null;
                    }
                    var delegated = new Der(Der.read(input, 48));
                    assertEquals(6, delegated.integer(0));
                    assertArrayEquals(
                            HexFormat.of().parseHex("301da003020101a11604143012a00404024400a10404027500"
                                    + "a20404027800"),
                            delegated.field(2, 4));
                    delegated.end();
                    if (mode == SecureTransport.Mode.HYBRID_EX) {
                        toClient.write(new byte[] {(byte) authorization, 0, 0, 0});
                    }
                    if (authorization == 0) {
                        toClient.write(42);
                    }
                }
                return null;
            });
            Thread.startVirtualThread(client);
            Thread.startVirtualThread(peer);
            peer.get(3, TimeUnit.SECONDS);
            client.get(3, TimeUnit.SECONDS);
        }
    }

    /**
     * Runs a CredSSP exchange with the supplied failure reply and captures the resulting error.
     * @param hex encoded TSRequest reply
     * @return the failure reported by CredSSP
     */
    private static RdpFailure failsOnReply(String hex) {
        var input = new DataInputStream(new ByteArrayInputStream(HexFormat.of().parseHex(hex)));
        var output = new ByteArrayOutputStream();
        var failure = assertThrows(RdpFailure.class, () -> CredSsp.exchange(input, output, PEER_KEY,
                SecureTransport.Mode.HYBRID, options(), new char[] {'x'}, new FixtureMechanism()));
        assertEquals(INITIAL, HexFormat.of().formatHex(output.toByteArray()));
        return failure;
    }

    /**
     * Computes the fixture's directional channel-binding hash.
     * @param direction direction of the binding
     * @param nonce nonce produced by the client
     * @return expected SHA-256 proof
     * @throws Exception when SHA-256 cannot be initialized
     */
    private static byte[] hash(String direction, byte[] nonce) throws Exception {
        var sha = MessageDigest.getInstance("SHA-256");
        sha.update(("CredSSP " + direction + " Binding Hash\0").getBytes(StandardCharsets.US_ASCII));
        sha.update(nonce);
        return sha.digest(KEY);
    }

    /**
     * Creates the single-character account used by the delegation fixture.
     * @return an account with single-character fields for the credential assertion
     */
    private static RdpOptions options() {
        return new RdpOptions("localhost", 3389, "D", "u", () -> new char[] {'x'},
                RdpOptions.Layout.US, 1280, 720, Duration.ofSeconds(2));
    }

    /** Controlled two-step mechanism with identity protection for inspecting test payloads. */
    private static final class FixtureMechanism implements CredSsp.Mechanism {

        /** Creates a fixture that has not established its authentication context. */
        private FixtureMechanism() {
        }

        /** Whether the final outgoing token has been generated. */
        private boolean ready;

        /**
         * Advances the scripted token exchange and marks the context ready on the second step.
         * @param input incoming fixture token, or an empty array for the first step
         * @return the next outgoing fixture token
         */
        @Override
        public byte[] step(byte[] input) {
            if (input.length == 0) {
                return new byte[] {1};
            }
            assertArrayEquals(new byte[] {2}, input);
            ready = true;
            return new byte[] {3};
        }

        /**
         * Reports whether the fixture has emitted its final token.
         * @return whether the scripted authentication is established
         */
        @Override
        public boolean established() {
            return ready;
        }

        /**
         * Copies the outgoing fixture message for inspection by the test.
         * @param plaintext outgoing message
         * @return an independent copy of the message
         */
        @Override
        public byte[] wrap(byte[] plaintext) {
            return plaintext.clone();
        }

        /**
         * Copies the incoming fixture message for the test to inspect.
         * @param token incoming message
         * @return an independent copy of the message
         */
        @Override
        public byte[] unwrap(byte[] token) {
            return token.clone();
        }
    }
}
