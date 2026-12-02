package de.neitzel.rdp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.ietf.jgss.GSSException;

/** Connection-oriented NTLMv2 with extended session security, used only inside verified TLS. */
final class NtlmContext implements CredSsp.Mechanism {
    /** NTLMSSP message signature including its terminating zero. */
    private static final byte[] SIGNATURE = "NTLMSSP\0".getBytes(StandardCharsets.US_ASCII);
    /** Required Unicode, sign, seal, NTLM, extended session security and 128-bit flags. */
    private static final int REQUIRED = 0x20080231;
    /** Key exchange flag. */
    private static final int KEY_EXCHANGE = 0x40000000;
    /** Flag indicating an NTLM Version structure. */
    private static final int VERSION_FLAG = 0x02000000;
    /** NTLM revision 15 with zero product version fields. */
    private static final byte[] VERSION = {0, 0, 0, 0, 0, 0, 0, 15};
    /** Optional flags plus the mandatory signing and sealing profile. */
    private static final int OFFER = REQUIRED | KEY_EXCHANGE | VERSION_FLAG | 0x80808004;
    /** Entropy for the client challenge and exported session key. */
    private static final SecureRandom RANDOM = new SecureRandom();

    /** Account and destination. */
    private final RdpOptions options;
    /** Password borrowed from the CredSSP exchange. */
    private final char[] password;
    /** Raw NEGOTIATE_MESSAGE used in the authenticate MIC. */
    private byte[] negotiate;
    /** Client-to-server message protection. */
    private Protection outgoing;
    /** Server-to-client message protection. */
    private Protection incoming;

    /**
     * Configures one context.
     * @param options endpoint and Windows account
     * @param password transient password owned by CredSSP
     */
    NtlmContext(RdpOptions options, char[] password) {
        this.options = options;
        this.password = password;
    }

    /** {@inheritDoc} */
    @Override
    public byte[] step(byte[] input) throws IOException, GSSException {
        if (negotiate == null) {
            negotiate = packet(40, 1).putInt(OFFER).putLong(0).putLong(0).put(VERSION).array();
            return negotiate;
        }
        try {
            return answer(input);
        } catch (GeneralSecurityException error) {
            throw mechanismFailure(error);
        }
    }

    /**
     * Builds AUTHENTICATE_MESSAGE, computes its transcript MIC and derives protection state.
     * @param challenge raw CHALLENGE_MESSAGE
     * @return encoded NTLM response
     * @throws IOException if the challenge is malformed or selects incompatible flags
     * @throws GeneralSecurityException if a required JDK primitive is unavailable
     */
    private byte[] answer(byte[] challenge) throws IOException, GeneralSecurityException {
        if (challenge.length < 48 || !Arrays.equals(challenge, 0, 8, SIGNATURE, 0, 8)
                || littleEnd(challenge).getInt(8) != 2) {
            throw rejected(RdpEvent.Reason.PROTOCOL);
        }
        var input = littleEnd(challenge);
        int flags = input.getInt(20) & OFFER;
        if ((flags & REQUIRED) != REQUIRED) {
            throw rejected(RdpEvent.Reason.UNSUPPORTED_SECURITY);
        }
        byte[] serverChallenge = Arrays.copyOfRange(challenge, 24, 32);
        var fields = targetInfo(securityBuffer(input, 40));
        byte[] timestamp = fields.get(7);
        boolean hasTimestamp = timestamp != null;
        if (hasTimestamp && timestamp.length != 8) {
            throw rejected(RdpEvent.Reason.PROTOCOL);
        }
        if (timestamp == null) {
            long fileTime = (Instant.now().getEpochSecond() + 11644473600L) * 10000000;
            timestamp = littleEnd(new byte[8]).putLong(fileTime).array();
        }
        byte[] avFlags = fields.getOrDefault(6, new byte[4]);
        if (avFlags.length != 4) {
            throw rejected(RdpEvent.Reason.PROTOCOL);
        }
        fields.put(6, littleEnd(new byte[4]).putInt(littleEnd(avFlags).getInt() | 2).array());
        // MS-NLMP encodes an absent client-supplied target name as an empty AV pair.
        fields.put(9, unicode(options.host().isEmpty() ? "" : "TERMSRV/" + options.host()));
        byte[] clientChallenge = random(8);
        var blob = littleEnd(new byte[36 + targetLength(fields)]);
        blob.put((byte) 1).put((byte) 1).position(8);
        blob.put(timestamp).put(clientChallenge).putInt(0);
        fields.forEach((id, value) -> blob.putShort(id.shortValue()).putShort((short) value.length).put(value));
        blob.putInt(0).putInt(0);
        byte[] responseKey = responseKey();
        byte[] baseKey = null;
        byte[] sessionKey = null;
        try {
            byte[] proof = hmac(responseKey, serverChallenge, blob.array());
            byte[] nt = ByteBuffer.allocate(proof.length + blob.capacity()).put(proof).put(blob.array()).array();
            byte[] lm = hasTimestamp ? new byte[24] : ByteBuffer.allocate(24)
                    .put(hmac(responseKey, serverChallenge, clientChallenge)).put(clientChallenge).array();
            baseKey = hmac(responseKey, proof);
            boolean keyExchange = (flags & KEY_EXCHANGE) != 0;
            sessionKey = keyExchange ? random(16) : baseKey;
            byte[] encryptedKey = keyExchange ? rc4(baseKey).doFinal(sessionKey) : new byte[0];
            byte[][] components = {lm, nt, unicode(options.domain()), unicode(options.user()),
                    new byte[0], encryptedKey};
            int micOffset = (flags & VERSION_FLAG) != 0 ? 72 : 64;
            int headerLength = micOffset + 16;
            int offset = headerLength;
            int length = offset;
            for (byte[] part : components) {
                if (part.length > 65535) {
                    throw rejected(RdpEvent.Reason.PROTOCOL);
                }
                length += part.length;
            }
            var authenticate = packet(length, 3);
            for (byte[] part : components) {
                authenticate.putShort((short) part.length).putShort((short) part.length).putInt(offset);
                offset += part.length;
            }
            authenticate.putInt(flags);
            if ((flags & VERSION_FLAG) != 0) {
                authenticate.put(VERSION);
            }
            authenticate.position(headerLength);
            for (byte[] part : components) {
                authenticate.put(part);
            }
            byte[] mic = hmac(sessionKey, negotiate, challenge, authenticate.array());
            System.arraycopy(mic, 0, authenticate.array(), micOffset, mic.length);
            outgoing = new Protection(sessionKey, "client-to-server", keyExchange);
            incoming = new Protection(sessionKey, "server-to-client", keyExchange);
            return authenticate.array();
        } finally {
            clear(responseKey);
            clear(baseKey);
            clear(sessionKey);
        }
    }

    /**
     * Computes NTOWFv2 and clears intermediate password material.
     * @return key for the NTLMv2 password response
     * @throws GeneralSecurityException if HMAC cannot be initialized
     */
    private byte[] responseKey() throws GeneralSecurityException {
        var unicodePassword = littleEnd(new byte[Math.multiplyExact(password.length, 2)]);
        for (char character : password) {
            unicodePassword.putChar(character);
        }
        byte[] hash = Md4.digest(unicodePassword.array());
        try {
            return hmac(hash, unicode(options.user().toUpperCase(Locale.ROOT) + options.domain()));
        } finally {
            clear(hash);
            clear(unicodePassword.array());
        }
    }

    /**
     * Reads a bounded NTLM security buffer.
     * @param input enclosing packet
     * @param field field offset in the packet header
     * @return copied payload
     * @throws IOException for an out-of-range buffer
     */
    private static byte[] securityBuffer(ByteBuffer input, int field) throws IOException {
        int length = Short.toUnsignedInt(input.getShort(field));
        long offset = Integer.toUnsignedLong(input.getInt(field + 4));
        if (length == 0 || offset < 48 || offset + length > input.limit()) {
            throw rejected(RdpEvent.Reason.PROTOCOL);
        }
        return Arrays.copyOfRange(input.array(), (int) offset, (int) offset + length);
    }

    /**
     * Parses the target-info AV pairs with a required terminal pair.
     * @param encoded target-info bytes
     * @return fields in server order
     * @throws IOException if fields are missing, malformed or repeated
     */
    private static Map<Integer, byte[]> targetInfo(byte[] encoded) throws IOException {
        var input = littleEnd(encoded);
        var fields = new LinkedHashMap<Integer, byte[]>();
        while (input.remaining() >= 4) {
            int id = Short.toUnsignedInt(input.getShort());
            int length = Short.toUnsignedInt(input.getShort());
            if (id == 0 && length == 0 && !input.hasRemaining() && fields.containsKey(1) && fields.containsKey(2)) {
                return fields;
            }
            if (id == 0 || length > input.remaining() || fields.containsKey(id)) {
                break;
            }
            byte[] value = new byte[length];
            input.get(value);
            fields.put(id, value);
        }
        throw rejected(RdpEvent.Reason.PROTOCOL);
    }

    /**
     * Computes the encoded size of the NTLM target information pairs.
     * @param pairs encoded AV values
     * @return targets' encoded length without EOL
     */
    private static int targetLength(Map<Integer, byte[]> pairs) {
        return pairs.values().stream().mapToInt(field -> field.length + 4).sum();
    }

    /** {@inheritDoc} */
    @Override
    public boolean established() {
        return outgoing != null && incoming != null;
    }

    /** {@inheritDoc} */
    @Override
    public byte[] wrap(byte[] plaintext) throws GSSException {
        try {
            byte[] encrypted = outgoing.cipher.update(plaintext);
            byte[] signature = outgoing.signature(plaintext);
            return ByteBuffer.allocate(16 + encrypted.length).put(signature).put(encrypted).array();
        } catch (GeneralSecurityException error) {
            throw mechanismFailure(error);
        }
    }

    /** {@inheritDoc} */
    @Override
    public byte[] unwrap(byte[] token) throws GSSException {
        if (token.length <= 16) {
            throw new GSSException(GSSException.DEFECTIVE_TOKEN);
        }
        try {
            byte[] plaintext = incoming.cipher.update(token, 16, token.length - 16);
            if (!MessageDigest.isEqual(Arrays.copyOf(token, 16), incoming.signature(plaintext))) {
                clear(plaintext);
                throw new GSSException(GSSException.BAD_MIC);
            }
            return plaintext;
        } catch (GeneralSecurityException error) {
            throw mechanismFailure(error);
        }
    }

    /** Clears signing keys and drops the cipher state at the end of CredSSP. */
    @Override
    public void close() {
        if (outgoing != null) {
            clear(outgoing.signingKey);
            outgoing = null;
        }
        if (incoming != null) {
            clear(incoming.signingKey);
            incoming = null;
        }
    }

    /** Independent signing and RC4 state for one connection direction. */
    private static final class Protection {
        /** Directional signing key. */
        private final byte[] signingKey;
        /** Stateful sealing cipher. */
        private final Cipher cipher;
        /** Whether the negotiated key exchange also seals the checksum. */
        private final boolean sealChecksum;
        /** Directional message sequence. */
        private int sequence;

        /**
         * Derives connection-oriented keys.
         * @param key exported session key
         * @param direction direction name used in key derivation
         * @param sealChecksum whether to also seal the checksum
         * @throws GeneralSecurityException if cipher initialization fails
         */
        Protection(byte[] key, String direction, boolean sealChecksum) throws GeneralSecurityException {
            this.sealChecksum = sealChecksum;
            byte[] sealingKey = derive(key, direction, "sealing");
            try {
                cipher = rc4(sealingKey);
            } finally {
                clear(sealingKey);
            }
            signingKey = derive(key, direction, "signing");
        }

        /**
         * Computes a signature after processing the corresponding message through RC4.
         * @param plaintext message before encryption
         * @return extended-session-security signature
         * @throws GeneralSecurityException if HMAC fails
         */
        byte[] signature(byte[] plaintext) throws GeneralSecurityException {
            byte[] index = littleEnd(new byte[4]).putInt(sequence++).array();
            byte[] checksum = Arrays.copyOf(hmac(signingKey, index, plaintext), 8);
            if (sealChecksum) {
                checksum = cipher.update(checksum);
            }
            return littleEnd(new byte[16]).putInt(1).put(checksum).put(index).array();
        }
    }

    /**
     * Derives an NTLM session key for the specified direction and purpose.
     * @param key exported session key
     * @param direction protocol direction string
     * @param purpose signing or sealing
     * @return derived NTLM key
     * @throws GeneralSecurityException if MD5 is unavailable
     */
    private static byte[] derive(byte[] key, String direction, String purpose) throws GeneralSecurityException {
        var md5 = MessageDigest.getInstance("MD5");
        md5.update(key);
        return md5.digest(("session key to " + direction + " " + purpose + " key magic constant\0")
                .getBytes(StandardCharsets.US_ASCII));
    }

    /**
     * Computes the HMAC over the supplied byte segments in order.
     * @param key HMAC key
     * @param parts message chunks
     * @return NTLM HMAC-MD5
     * @throws GeneralSecurityException if the JDK rejects the operation
     */
    private static byte[] hmac(byte[] key, byte[]... parts) throws GeneralSecurityException {
        var mac = Mac.getInstance("HmacMD5");
        mac.init(new SecretKeySpec(key, "HmacMD5"));
        for (byte[] part : parts) {
            mac.update(part);
        }
        return mac.doFinal();
    }

    /**
     * Initializes the RC4 cipher for NTLM session protection.
     * @param key RC4 key
     * @return a fresh RC4 cipher, symmetric for wrapping and unwrapping
     * @throws GeneralSecurityException if RC4 cannot be initialized
     */
    private static Cipher rc4(byte[] key) throws GeneralSecurityException {
        var cipher = Cipher.getInstance("RC4");
        cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "RC4"));
        return cipher;
    }

    /**
     * Wraps bytes for reading little-endian NTLM fields.
     * @param bytes backing buffer
     * @return little-endian wrapper
     */
    private static ByteBuffer littleEnd(byte[] bytes) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Allocates an NTLM packet and writes its signature and message type.
     * @param size message length
     * @param type NTLM message type
     * @return buffer positioned after the fixed signature and message type
     */
    private static ByteBuffer packet(int size, int type) {
        return littleEnd(new byte[size]).put(SIGNATURE).putInt(type);
    }

    /**
     * Encodes an NTLM string as UTF-16LE.
     * @param text Windows Unicode string
     * @return UTF-16LE bytes
     */
    private static byte[] unicode(String text) {
        return text.getBytes(StandardCharsets.UTF_16LE);
    }

    /**
     * Generates the requested number of random bytes for NTLM.
     * @param length requested random byte count
     * @return independent random data
     */
    private static byte[] random(int length) {
        byte[] bytes = new byte[length];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    /**
     * Clears a temporary key, including partially initialized exchanges.
     * @param key bytes to wipe, if allocated
     */
    private static void clear(byte[] key) {
        if (key != null) {
            Arrays.fill(key, (byte) 0);
        }
    }

    /**
     * Creates the terminal failure for the specified NTLM rejection reason.
     * @param reason failure category
     * @return sanitized protocol failure
     */
    private static RdpFailure rejected(RdpEvent.Reason reason) {
        return new RdpFailure(reason, OptionalLong.empty(), null);
    }

    /**
     * Converts a cryptographic failure into an authentication mechanism error.
     * @param cause underlying crypto failure
     * @return mechanism failure
     */
    private static GSSException mechanismFailure(GeneralSecurityException cause) {
        var error = new GSSException(GSSException.UNAVAILABLE);
        error.initCause(cause);
        return error;
    }
}
