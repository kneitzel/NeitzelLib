package de.neitzel.rdp;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.math.BigInteger;

/** The definite-length DER elements used by CredSSP. */
final class Der extends DataInputStream {

    /** Limit for a single CredSSP request, including a large Kerberos ticket. */
    private static final int MAX_ELEMENT = 1 << 20;

    /**
     * Reads elements from one already framed value.
     * @param bytes encoded value contents
     */
    Der(byte[] bytes) {
        super(new ByteArrayInputStream(bytes));
    }

    /**
     * Returns the contents of the next DER element.
     * @param source stream positioned at the element tag
     * @param tag expected tag byte
     * @return value contents
     * @throws IOException for invalid, overlong or truncated elements
     */
    static byte[] read(DataInputStream source, int tag) throws IOException {
        if (source.readUnsignedByte() != tag) {
            throw new IOException("Unexpected DER tag");
        }
        int length = source.readUnsignedByte();
        if (length >= 128) {
            int octets = length & 127;
            if (octets < 1 || octets > 3) {
                throw new IOException("Invalid DER length");
            }
            length = source.readUnsignedByte();
            if (length == 0) {
                throw new IOException("Non-minimal DER length");
            }
            for (int i = 1; i < octets; i++) {
                length = length * 256 + source.readUnsignedByte();
            }
            if (length < 128 || length > MAX_ELEMENT) {
                throw new IOException("Invalid DER length");
            }
        }
        byte[] value = source.readNBytes(length);
        if (value.length != length) {
            throw new EOFException("Truncated DER value");
        }
        return value;
    }

    /**
     * Reads a constructed field and creates a reader for its contents.
     * @param tag expected constructed tag
     * @return a reader bounded to this field
     * @throws IOException if the encoding is invalid
     */
    Der nested(int tag) throws IOException {
        return new Der(read(this, tag));
    }

    /**
     * Reads one primitive element inside an explicit context tag.
     * @param field field number
     * @param tag inner tag
     * @return inner value contents
     * @throws IOException if the field is missing or malformed
     */
    byte[] field(int field, int tag) throws IOException {
        var wrapper = nested(0xa0 + field);
        byte[] value = read(wrapper, tag);
        wrapper.end();
        return value;
    }

    /**
     * Reads a version or 32-bit Windows status integer.
     * @param field field number
     * @return the integer as its unsigned 32-bit representation
     * @throws IOException if the integer is invalid
     */
    long integer(int field) throws IOException {
        byte[] bytes = field(field, 2);
        if (bytes.length == 0 || bytes.length > 5 || (bytes.length == 5 && bytes[0] != 0)
                || (bytes.length > 1 && (bytes[0] == 0 && bytes[1] >= 0 || bytes[0] == -1 && bytes[1] < 0))) {
            throw new IOException("Invalid CredSSP integer");
        }
        return Integer.toUnsignedLong(new BigInteger(bytes).intValue());
    }

    /**
     * Checks that the current value has been consumed completely.
     * @throws IOException if unrecognized data remains
     */
    void end() throws IOException {
        if (available() != 0) {
            throw new IOException("Unexpected DER value content");
        }
    }

    /**
     * Encodes a DER value, concatenating any inner elements.
     * @param tag element tag
     * @param parts value contents
     * @return complete element encoding
     */
    static byte[] encode(int tag, byte[]... parts) {
        int length = 0;
        for (byte[] part : parts) {
            length = Math.addExact(length, part.length);
        }
        int octets = length < 128 ? 0 : (32 - Integer.numberOfLeadingZeros(length) + 7) / 8;
        byte[] result = new byte[Math.addExact(length, 2 + octets)];
        result[0] = (byte) tag;
        result[1] = octets == 0 ? (byte) length : (byte) (0x80 | octets);
        for (int i = 0; i < octets; i++) {
            result[2 + i] = (byte) (length >>> ((octets - i - 1) * 8));
        }
        int offset = 2 + octets;
        for (byte[] part : parts) {
            System.arraycopy(part, 0, result, offset, part.length);
            offset += part.length;
        }
        return result;
    }
}
