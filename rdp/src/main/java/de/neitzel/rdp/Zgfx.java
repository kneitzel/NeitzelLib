package de.neitzel.rdp;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.OptionalLong;

/** Reassembles RDP 8 bulk data and retains its LZ77 history for one graphics channel. */
final class Zgfx {

    /** Creates a decoder with an empty compression history. */
    Zgfx() {
    }

    /** Maximum decoded bytes in a segment specified by MS-RDPEGFX. */
    private static final int SEGMENT_LIMIT = 65535;
    /** Maximum encoded segment size including the header and trailer. */
    private static final int ENCODED_LIMIT = SEGMENT_LIMIT + 1002;
    /** Local allocation limit for a complete graphics message. */
    private static final int MESSAGE_LIMIT = 32 * 1024 * 1024;
    /** Static Huffman table from MS-RDPEGFX §3.1.9.1.2.4, indexed by eight lookahead bits. */
    private static final Token[] TOKENS = tokens();
    /** Circular buffer of recently decoded bytes, including raw data. */
    private final byte[] history = new byte[2_500_000];
    /** Next history position to write. */
    private int cursor;
    /** Number of valid bytes in the circular buffer. */
    private int available;

    /**
     * Decodes one complete RDP_SEGMENTED_DATA. A failure ends this decoder's channel.
     * @param message one DVC message
     * @return the decoded bytes in little-endian order
     * @throws RdpFailure if framing, tokens or history references are invalid
     */
    ByteBuffer decode(byte[] message) throws RdpFailure {
        var wire = ByteBuffer.wrap(message).order(ByteOrder.LITTLE_ENDIAN);
        try {
            return switch (Byte.toUnsignedInt(wire.get())) {
                case 0xe0 -> single(wire);
                case 0xe1 -> multipart(wire);
                default -> throw invalid();
            };
        } catch (BufferUnderflowException failure) {
            throw invalid();
        }
    }

    /**
     * Decodes a message with an implicit segment length.
     * @param segment the bytes after the single-segment descriptor
     * @return decoded message
     * @throws RdpFailure for invalid segment data
     */
    private ByteBuffer single(ByteBuffer segment) throws RdpFailure {
        if (!segment.hasRemaining() || segment.remaining() > ENCODED_LIMIT) {
            throw invalid();
        }
        int size = (segment.get(segment.position()) & 0x20) == 0 ? segment.remaining() - 1 : SEGMENT_LIMIT;
        var output = ByteBuffer.allocate(Math.min(size, SEGMENT_LIMIT)).order(ByteOrder.LITTLE_ENDIAN);
        decodeSegment(segment, output);
        return output.flip();
    }

    /**
     * Decodes explicitly sized segments into one bounded message.
     * @param wire count, decoded length and segment array
     * @return decoded message
     * @throws RdpFailure if lengths or segment data are invalid
     */
    private ByteBuffer multipart(ByteBuffer wire) throws RdpFailure {
        int count = Short.toUnsignedInt(wire.getShort());
        int total = wire.getInt();
        if (count == 0 || count > wire.remaining() / 5 || total < 0 || total > MESSAGE_LIMIT
                || total > count * (long) SEGMENT_LIMIT) {
            throw invalid();
        }
        var output = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
        for (int i = 0; i < count; i++) {
            int size = wire.getInt();
            if (size < 1 || size > ENCODED_LIMIT || size > wire.remaining()) {
                throw invalid();
            }
            var segment = wire.slice(wire.position(), size);
            wire.position(wire.position() + size);
            var decoded = output.slice(output.position(), Math.min(SEGMENT_LIMIT, output.remaining()));
            decodeSegment(segment, decoded);
            output.position(output.position() + decoded.position());
        }
        if (wire.hasRemaining() || output.hasRemaining()) {
            throw invalid();
        }
        return output.flip();
    }

    /**
     * Decodes one raw or Huffman-encoded segment.
     * @param segment compression header and segment data
     * @param output space reserved for this segment
     * @throws RdpFailure for invalid data or an output overrun
     */
    private void decodeSegment(ByteBuffer segment, ByteBuffer output) throws RdpFailure {
        int header = Byte.toUnsignedInt(segment.get());
        if ((header & 0x0f) != 4) {
            throw invalid();
        }
        if ((header & 0x20) == 0) {
            writeRaw(segment, segment.remaining(), output);
            return;
        }
        var bits = new Bits(segment.slice());
        while (bits.remaining() > 0) {
            Token token = TOKENS[bits.lookahead()];
            if (token == null) {
                throw invalid();
            }
            bits.skip(token.prefixLength());
            int value = token.base() + bits.read(token.valueBits());
            if (!token.match()) {
                if (!output.hasRemaining() || (token.prefixLength() == 1 && hasShortCode(value))) {
                    throw invalid();
                }
                write((byte) value, output);
            } else if (value == 0) {
                int count = bits.read(15);
                writeRaw(bits.alignedBytes(count), count, output);
            } else {
                copyMatch(value, matchLength(bits), output);
            }
        }
    }

    /**
     * Copies a match from valid history, including self-overlapping matches.
     * @param distance number of bytes back from the current cursor
     * @param count decoded bytes
     * @param output output buffer for this segment
     * @throws RdpFailure if a match points outside valid history or exceeds the segment
     */
    private void copyMatch(int distance, int count, ByteBuffer output) throws RdpFailure {
        if (distance > available || count > output.remaining()) {
            throw invalid();
        }
        int source = cursor - distance;
        if (source < 0) {
            source += history.length;
        }
        for (int i = 0; i < count; i++) {
            write(history[source], output);
            if (++source == history.length) {
                source = 0;
            }
        }
    }

    /**
     * Copies raw bytes into both output and history.
     * @param input raw bytes
     * @param count bytes to copy, at most one segment
     * @param output output buffer for this segment
     * @throws RdpFailure if the bytes exceed the available output
     */
    private void writeRaw(ByteBuffer input, int count, ByteBuffer output) throws RdpFailure {
        if (count > output.remaining()) {
            throw invalid();
        }
        int front = Math.min(count, history.length - cursor);
        input.get(history, cursor, front);
        output.put(history, cursor, front);
        int wrapped = count - front;
        input.get(history, 0, wrapped);
        output.put(history, 0, wrapped);
        advance(count);
    }

    /**
     * Emits one literal or matched byte.
     * @param value decoded byte
     * @param output output buffer for this segment
     */
    private void write(byte value, ByteBuffer output) {
        output.put(value);
        history[cursor] = value;
        advance(1);
    }

    /**
     * Advances the circular history after recording bytes.
     * @param count number of newly written bytes
     */
    private void advance(int count) {
        cursor += count;
        if (cursor >= history.length) {
            cursor -= history.length;
        }
        available = Math.min(history.length, available + count);
    }

    /**
     * Decodes the unary length prefix and its additional value bits.
     * @param bits compressed bit stream
     * @return match length
     * @throws RdpFailure if the length is truncated or exceeds the format limit
     */
    private static int matchLength(Bits bits) throws RdpFailure {
        if (bits.read(1) == 0) {
            return 3;
        }
        int lengthBits = 2;
        while (bits.read(1) != 0) {
            if (++lengthBits > 15) {
                throw invalid();
            }
        }
        return (1 << lengthBits) + bits.read(lengthBits);
    }

    /**
     * Tests whether a literal fits the ZGFX short-code form.
     * @param value literal decoded using the general literal prefix
     * @return whether the wire format reserves that encoding in favor of a shorter one
     */
    private static boolean hasShortCode(int value) {
        return value <= 0x0c || (value >= 0x38 && value <= 0x40)
                || value == 0x66 || value == 0x80 || value == 0xff;
    }

    /**
     * Creates the protocol failure reported for malformed graphics data.
     * @return an explicit malformed graphics protocol result
     */
    static RdpFailure invalid() {
        return new RdpFailure(RdpEvent.Reason.PROTOCOL, OptionalLong.empty(), null);
    }

    /**
     * Builds the ZGFX prefix-code lookup table.
     * @return the static prefix lookup for literals, matches and unencoded runs
     */
    private static Token[] tokens() {
        var table = new Token[256];
        add(table, "0", 8, 0, false);
        add(table, "10001", 5, 0, true);
        add(table, "10010", 7, 32, true);
        add(table, "10011", 9, 160, true);
        add(table, "10100", 10, 672, true);
        add(table, "10101", 12, 1696, true);
        add(table, "101100", 14, 5792, true);
        add(table, "101101", 15, 22176, true);
        add(table, "1011100", 18, 54944, true);
        add(table, "1011101", 20, 317088, true);
        add(table, "10111100", 20, 1365664, true);
        add(table, "10111101", 21, 2414240, true);
        add(table, "11000", 0, 0, false);
        add(table, "11001", 0, 1, false);
        add(table, "110100", 0, 2, false);
        add(table, "110101", 0, 3, false);
        add(table, "110110", 0, 0xff, false);
        add(table, "1101110", 0, 4, false);
        add(table, "1101111", 0, 5, false);
        for (int literal = 6; literal <= 0x0b; literal++) {
            add(table, Integer.toBinaryString(112 + literal - 6), 0, literal, false);
        }
        for (int literal = 0x3a; literal <= 0x40; literal++) {
            add(table, Integer.toBinaryString(118 + literal - 0x3a), 0, literal, false);
        }
        add(table, "1111101", 0, 0x80, false);
        add(table, "11111100", 0, 0x0c, false);
        add(table, "11111101", 0, 0x38, false);
        add(table, "11111110", 0, 0x39, false);
        add(table, "11111111", 0, 0x66, false);
        return table;
    }

    /**
     * Fills entries whose leading bits identify the same token.
     * @param table lookup indexed by an eight-bit window
     * @param prefix bit pattern in wire order
     * @param extra count of value bits after the prefix
     * @param base decoded value before its additional bits
     * @param match whether the value denotes a history distance
     */
    private static void add(Token[] table, String prefix, int extra, int base, boolean match) {
        int span = 1 << (8 - prefix.length());
        int first = Integer.parseInt(prefix, 2) * span;
        java.util.Arrays.fill(table, first, first + span, new Token(prefix.length(), extra, base, match));
    }

    /**
     * One static Huffman symbol.
     * @param prefixLength number of prefix bits
     * @param valueBits additional bits
     * @param base base literal or distance
     * @param match whether this is a distance or raw-run marker
     */
    private record Token(int prefixLength, int valueBits, int base, boolean match) {
    }

    /** MSB-first cursor that excludes the trailer and the unused final bits. */
    private static final class Bits {
        /** Compressed segment bytes, starting at index zero. */
        private final ByteBuffer input;
        /** Bit position just beyond the encoded stream. */
        private final int end;
        /** Next bit to decode. */
        private int position;

        /**
         * Creates a reader over the segment's valid bits, excluding the indicated padding.
         * @param input bit stream and one-byte padding count
         * @throws RdpFailure if the trailer is missing or invalid
         */
        private Bits(ByteBuffer input) throws RdpFailure {
            if (!input.hasRemaining()) {
                throw invalid();
            }
            this.input = input;
            int padding = Byte.toUnsignedInt(input.get(input.limit() - 1));
            end = (input.limit() - 1) * 8 - padding;
            if (padding > 7 || end < 0) {
                throw invalid();
            }
        }

        /**
         * Reports how many payload bits remain.
         * @return number of encoded bits left
         */
        private int remaining() {
            return end - position;
        }

        /**
         * Peeks at the next bits without advancing the segment reader.
         * @return up to eight upcoming bits, with zeros appended for the final token lookup
         */
        private int lookahead() {
            int count = Math.min(8, remaining());
            return value(position, count) << (8 - count);
        }

        /**
         * Reads and consumes a fixed-width bit field.
         * @param count number of bits to consume
         * @return unsigned value in wire order
         * @throws RdpFailure for a truncated field
         */
        private int read(int count) throws RdpFailure {
            int start = position;
            skip(count);
            return value(start, count);
        }

        /**
         * Advances the segment reader by the specified bit count.
         * @param count number of encoded bits to advance
         * @throws RdpFailure if there are too few bits
         */
        private void skip(int count) throws RdpFailure {
            if (count > remaining()) {
                throw invalid();
            }
            position += count;
        }

        /**
         * Reads a byte-aligned range from the compressed segment.
         * @param count byte count of the unencoded run
         * @return a byte-aligned view of the run
         * @throws RdpFailure if padding or data are truncated
         */
        private ByteBuffer alignedBytes(int count) throws RdpFailure {
            skip((8 - position % 8) % 8);
            int first = position / 8;
            skip(count * 8);
            return input.slice(first, count);
        }

        /**
         * Reads a previously bounded field without moving the cursor.
         * @param from starting bit
         * @param count field size in bits
         * @return value of the field
         */
        private int value(int from, int count) {
            int result = 0;
            while (count > 0) {
                int bitsInByte = 8 - from % 8;
                int take = Math.min(count, bitsInByte);
                int octet = Byte.toUnsignedInt(input.get(from / 8));
                result = (result << take) | ((octet >>> (bitsInByte - take)) & ((1 << take) - 1));
                from += take;
                count -= take;
            }
            return result;
        }
    }
}
