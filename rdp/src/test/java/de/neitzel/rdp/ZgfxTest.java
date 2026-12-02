package de.neitzel.rdp;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HexFormat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Verifies bulk decoder output and limits with independently specified wire vectors. */
class ZgfxTest {

    /** Creates a test instance for ZGFX decoding. */
    ZgfxTest() {
    }

    /**
     * Decodes the ten-byte overlapping match example in MS-RDPEGFX §3.1.9.1.2.5.
     * @throws RdpFailure if the compressed overlap fixture cannot be decoded
     */
    @Test
    void decodesMicrosoftOverlapExample() throws RdpFailure {
        assertArrayEquals("IIIIIIIIII".getBytes(java.nio.charset.StandardCharsets.US_ASCII),
                bytes(new Zgfx().decode(hex("e02424c4388007"))));
        assertArrayEquals(hex("00010203ff0405060708090a0b3a3b3c3d3e3f40800c383966"),
                bytes(new Zgfx().decode(compressed("11000 11001 110100 110101 110110 1101110 1101111 "
                        + "1110000 1110001 1110010 1110011 1110100 1110101 1110110 1110111 1111000 1111001 "
                        + "1111010 1111011 1111100 1111101 11111100 11111101 11111110 11111111"))));
    }

    /**
     * Raw and unencoded bytes form valid history for matches from later segments and messages.
     * @throws RdpFailure if the segment sequence cannot be decoded
     */
    @Test
    void sharesHistoryAcrossSegmentsAndMessages() throws RdpFailure {
        var decoder = new Zgfx();
        byte[] raw = hex("04aabbcc");
        byte[] encoded = compressed("10001 00011 0");
        byte[] match = Arrays.copyOfRange(encoded, 1, encoded.length);
        var multipart = ByteBuffer.allocate(7 + 4 + raw.length + 4 + match.length).order(ByteOrder.LITTLE_ENDIAN);
        multipart.put((byte) 0xe1).putShort((short) 2).putInt(6)
                .putInt(raw.length).put(raw).putInt(match.length).put(match);
        assertArrayEquals(hex("aabbccaabbcc"), bytes(decoder.decode(multipart.array())));
        assertArrayEquals(hex("aabbcc"), bytes(decoder.decode(compressed("10001 00011 0"))));

        assertArrayEquals(hex("123456123456"), bytes(new Zgfx().decode(compressed(
                "10001 00000 000000000000011 0000000 00010010 00110100 01010110 10001 00011 0"))));
    }

    /**
     * A wrap retains exactly 2,500,000 bytes, including bytes copied from raw segments.
     * @throws RdpFailure if the valid history updates cannot be decoded
     */
    @Test
    void boundsTheCircularHistory() throws RdpFailure {
        var decoder = new Zgfx();
        byte[] raw = new byte[65537];
        raw[0] = (byte) 0xe0;
        raw[1] = 4;
        raw[55867] = 0x11;
        raw[55868] = 0x22;
        raw[55869] = 0x33;
        decoder.decode(raw);
        Arrays.fill(raw, 2, raw.length, (byte) 0);
        for (int i = 1; i < 39; i++) {
            decoder.decode(raw);
        }
        assertArrayEquals(hex("112233"),
                bytes(decoder.decode(compressed("10111101 000010100111100000000 0"))));
        assertThrows(RdpFailure.class,
                () -> decoder.decode(compressed("10111101 000010100111100000001 0")));
    }

    /** Rejects bad descriptors, incorrect aggregate sizes, invalid tokens and segment expansion. */
    @Test
    void rejectsMalformedFramingAndHistory() {
        for (String wire : new String[] {"", "c0", "e0", "e006", "e02401", "e0240008",
                "e1000000000000", "e1010000000000010000000400", "e10100010000000100000004",
                "e10100ffffffff0100000004", "e1010003000000030000000401"}) {
            assertEquals(RdpEvent.Reason.PROTOCOL,
                    assertThrows(RdpFailure.class, () -> new Zgfx().decode(hex(wire)), wire).reason);
        }
        for (String bits : new String[] {"10001 00001 0", "0 00000000", "10000", "10001 0000",
                "10001 00000 000000000000010 0000000 00010010",
                "11000 10001 00001 111111111111110 111111111111111"}) {
            assertThrows(RdpFailure.class, () -> new Zgfx().decode(compressed(bits)), bits);
        }
    }

    /**
     * Packs the displayed bit sequence without deriving any tokens from the decoder table.
     * @param pattern bits, with spaces between fields
     * @return one compressed segment with its header and padding count
     */
    private static byte[] compressed(String pattern) {
        String bits = pattern.replace(" ", "");
        var wire = new byte[3 + (bits.length() + 7) / 8];
        wire[0] = (byte) 0xe0;
        wire[1] = 0x24;
        for (int i = 0; i < bits.length(); i++) {
            wire[2 + i / 8] |= (byte) ((bits.charAt(i) - '0') << (7 - i % 8));
        }
        wire[wire.length - 1] = (byte) ((8 - bits.length() % 8) % 8);
        return wire;
    }

    /**
     * Copies the remaining bytes from the decoded graphics buffer.
     * @param buffer decoded output view
     * @return its exact bytes
     */
    private static byte[] bytes(ByteBuffer buffer) {
        byte[] result = new byte[buffer.remaining()];
        buffer.get(result);
        return result;
    }

    /**
     * Decodes the hexadecimal ZGFX fixture.
     * @param literal fixture bytes in hexadecimal
     * @return decoded fixture
     */
    private static byte[] hex(String literal) {
        return HexFormat.of().parseHex(literal);
    }
}
