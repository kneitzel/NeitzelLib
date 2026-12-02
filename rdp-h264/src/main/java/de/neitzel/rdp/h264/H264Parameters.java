package de.neitzel.rdp.h264;

import java.io.IOException;
import java.nio.ByteBuffer;

import de.neitzel.rdp.Avc420Decoder;

/** Checks parameter-set fields that determine decoder storage and supported picture structure. */
final class H264Parameters {
    /** Luma pixels that can be retained across the reference pictures of one stream. */
    private static final long MAX_REFERENCE_PIXELS = 64L * 1024 * 1024;

    /** Utility class. */
    private H264Parameters() {
    }

    /**
     * Parses an H.264 sequence parameter set and validates the supported coded format.
     * @param data SPS NAL payload without its NAL header
     * @return the bounded SPS identifier and coded geometry
     * @throws IOException if the sequence is outside the supported RDP profile
     */
    static Sequence sequence(ByteBuffer data) throws IOException {
        var bits = new Bits(data);
        int profile = bits.read(8);
        bits.read(16); // Constraint flags and level.
        int id = bits.ue(31);
        if (profile == 100) {
            if (bits.ue(3) != 1 || bits.ue(6) != 0 || bits.ue(6) != 0 || bits.read(1) != 0) {
                throw invalid("Unsupported H.264 sample format");
            }
            if (bits.read(1) != 0) {
                scalingMatrices(bits);
            }
        } else if (profile != 66 && profile != 77) {
            throw invalid("Unsupported H.264 profile");
        }
        int frameBits = bits.ue(12) + 4;
        int orderType = bits.ue(2);
        int orderBits = 0;
        boolean deltaAlwaysZero = false;
        if (orderType == 0) {
            orderBits = bits.ue(12) + 4;
        } else if (orderType == 1) {
            deltaAlwaysZero = bits.read(1) != 0;
            bits.se();
            bits.se();
            int referencesInCycle = bits.ue(255);
            for (int i = 0; i < referencesInCycle; i++) {
                bits.se();
            }
        }
        int refs = bits.ue(16);
        bits.read(1); // Gaps in frame numbers.
        int width = (bits.ue(2047) + 1) * 16;
        int height = (bits.ue(2047) + 1) * 16;
        long area = (long) width * height;
        if (bits.read(1) == 0 || area > Avc420Decoder.Picture.MAX_PIXELS
                || area * Math.max(refs, 1) > MAX_REFERENCE_PIXELS) {
            throw invalid("Unsupported H.264 picture or reference dimensions");
        }
        bits.read(1); // Direct 8×8 inference.
        if (bits.read(1) != 0) {
            if (bits.ue(width / 2) + bits.ue(width / 2) >= width / 2
                    || bits.ue(height / 2) + bits.ue(height / 2) >= height / 2) {
                throw invalid("Invalid H.264 frame cropping");
            }
        }
        if (bits.read(1) != 0) {
            videoUsability(bits);
        }
        return new Sequence(id, width, height, frameBits, orderType, orderBits, deltaAlwaysZero);
    }

    /**
     * Consumes the scaling lists declared by a sequence parameter set.
     * @param bits scaling-list flags and coefficient deltas
     * @throws IOException if a scaling list is truncated
     */
    private static void scalingMatrices(Bits bits) throws IOException {
        for (int list = 0; list < 8; list++) {
            if (bits.read(1) != 0) {
                int next = 8;
                int count = list < 6 ? 16 : 64;
                for (int i = 0; i < count && next != 0; i++) {
                    next = (next + bits.se()) & 255;
                }
            }
        }
    }

    /**
     * Bounds the decoder's optional buffering parameters.
     * @param bits beginning of the video usability information
     * @throws IOException for invalid buffering metadata
     */
    private static void videoUsability(Bits bits) throws IOException {
        if (bits.read(1) != 0 && bits.read(8) == 255) {
            bits.read(32); // Extended aspect ratio.
        }
        if (bits.read(1) != 0) {
            bits.read(1); // Overscan.
        }
        if (bits.read(1) != 0) {
            bits.read(4); // Video format and sample range.
            if (bits.read(1) != 0) {
                bits.read(24); // Colour description.
            }
        }
        if (bits.read(1) != 0) {
            bits.ue(5);
            bits.ue(5);
        }
        if (bits.read(1) != 0) {
            bits.read(32);
            bits.read(32);
            bits.read(1);
        }
        for (int i = 0; i < 2; i++) {
            if (bits.read(1) != 0) {
                int schedules = bits.ue(31) + 1;
                bits.read(8);
                for (int entry = 0; entry < schedules; entry++) {
                    bits.ue((1 << 30) - 1);
                    bits.ue((1 << 30) - 1);
                    bits.read(1);
                }
                bits.read(20);
            }
        }
    }

    /**
     * Parses the picture parameter set fields used by the RDP decoder.
     * @param data PPS NAL payload without its NAL header
     * @return PPS and referenced SPS identifiers
     * @throws IOException if the picture structure is unsupported
     */
    static Parameters picture(ByteBuffer data) throws IOException {
        var bits = new Bits(data);
        int id = bits.ue(255);
        int sequence = bits.ue(31);
        bits.read(1); // Entropy coding mode.
        boolean bottomOrder = bits.read(1) != 0;
        bits.ue(0); // Flexible macroblock ordering is outside the supported profile.
        bits.ue(31);
        bits.ue(31);
        bits.read(3);
        bits.se();
        bits.se();
        bits.se();
        bits.read(1);
        bits.read(1); // Constrained intra prediction handled by the slice decoder.
        return new Parameters(id, sequence, bottomOrder, bits.read(1) != 0);
    }

    /**
     * Reads the leading slice fields and leaves the bit reader positioned at the remaining header.
     * @param data slice NAL payload without its NAL header
     * @return slice start and referenced PPS
     * @throws IOException for a truncated slice header
     */
    static Slice slice(ByteBuffer data) throws IOException {
        var bits = new Bits(data);
        int address = bits.ue(Avc420Decoder.Picture.MAX_PIXELS / 256 - 1);
        int type = bits.ue(9) % 5;
        return new Slice(address, bits.ue(255), type, bits);
    }

    /**
     * Creates a decoding exception with a description of the unsupported or malformed data.
     * @param description local description of an invalid stream
     * @return checked decode failure
     */
    static IOException invalid(String description) {
        return new IOException(description);
    }

    /**
     * Stores the sequence settings needed to size pictures and interpret frame numbering.
     * @param id SPS identifier
     * @param width coded width
     * @param height coded height
     * @param frameBits number of bits in a frame index
     * @param orderType picture order count variant
     * @param orderBits number of bits in order-count type zero
     * @param deltaAlwaysZero whether type-one deltas are implicit
     */
    record Sequence(int id, int width, int height, int frameBits, int orderType, int orderBits,
                    boolean deltaAlwaysZero) {
    }

    /**
     * Stores the picture settings and their referenced sequence.
     * @param id PPS identifier
     * @param sequence referenced SPS identifier
     * @param bottomOrder whether an additional order-count delta is present
     * @param redundant whether a redundant picture count is present
     */
    record Parameters(int id, int sequence, boolean bottomOrder, boolean redundant) {
    }

    /**
     * Stores the leading slice header fields and a reader for the rest of the slice.
     * @param address address of the first macroblock
     * @param parameters referenced PPS identifier
     * @param type slice type modulo five
     * @param bits remaining slice header bits
     */
    record Slice(int address, int parameters, int type, Bits bits) {
        /**
         * Bounds the override used by the decoder to allocate reference tables.
         * @param sequence referenced sequence parameters
         * @param picture referenced picture parameters
         * @param idr whether the slice begins a decoder refresh
         * @return the coded frame number
         * @throws IOException if the slice has invalid bounds or truncated fields
         */
        int frameNumber(Sequence sequence, Parameters picture, boolean idr) throws IOException {
            int frame = bits.read(sequence.frameBits());
            if (idr) {
                bits.ue(65535);
            }
            if (sequence.orderType() == 0) {
                bits.read(sequence.orderBits());
                if (picture.bottomOrder()) {
                    bits.se();
                }
            } else if (sequence.orderType() == 1 && !sequence.deltaAlwaysZero()) {
                bits.se();
                if (picture.bottomOrder()) {
                    bits.se();
                }
            }
            if (picture.redundant()) {
                bits.ue(127);
            }
            if (type == 1) {
                bits.read(1); // Direct spatial prediction flag in a B slice.
            }
            if ((type == 0 || type == 1 || type == 3) && bits.read(1) != 0) {
                bits.ue(31);
                if (type == 1) {
                    bits.ue(31);
                }
            }
            return frame;
        }
    }

    /** MSB-first view of H.264 RBSP bytes with Annex B prevention bytes removed on read. */
    private static final class Bits {
        /** Input NAL payload. */
        private final ByteBuffer input;
        /** Number of consecutive zero bytes seen on the wire. */
        private int zeroBytes;
        /** Current unescaped byte. */
        private int octet;
        /** Unread bits in the current byte. */
        private int left;

        /**
         * Starts a bit reader at the current position of the input buffer.
         * @param input NAL payload
         */
        Bits(ByteBuffer input) {
            this.input = input.duplicate();
        }

        /**
         * Reads a fixed-width field from the bitstream.
         * @param count bits to read
         * @return unsigned value
         * @throws IOException if the field is incomplete
         */
        int read(int count) throws IOException {
            int value = 0;
            for (int i = 0; i < count; i++) {
                if (left == 0) {
                    if (!input.hasRemaining()) {
                        throw invalid("Truncated H.264 field");
                    }
                    int next = Byte.toUnsignedInt(input.get());
                    if (zeroBytes >= 2 && next == 3) {
                        if (!input.hasRemaining()) {
                            throw invalid("Truncated emulation-prevention sequence");
                        }
                        next = Byte.toUnsignedInt(input.get());
                        if (next > 3) {
                            throw invalid("Invalid emulation-prevention sequence");
                        }
                        zeroBytes = 0;
                    }
                    zeroBytes = next == 0 ? zeroBytes + 1 : 0;
                    octet = next;
                    left = 8;
                }
                value = (value << 1) | ((octet >>> --left) & 1);
            }
            return value;
        }

        /**
         * Reads an unsigned Exp-Golomb value within the caller's limit.
         * @param max largest supported unsigned Exp-Golomb value
         * @return decoded value
         * @throws IOException for invalid or truncated input
         */
        int ue(int max) throws IOException {
            int leading = 0;
            int bits = 32 - Integer.numberOfLeadingZeros(max + 1);
            while (read(1) == 0) {
                if (++leading >= bits) {
                    throw invalid("H.264 parameter exceeds its limit");
                }
            }
            int value = (1 << leading) - 1 + read(leading);
            if (value > max) {
                throw invalid("H.264 parameter exceeds its limit");
            }
            return value;
        }

        /**
         * Reads a signed Exp-Golomb value.
         * @return signed Exp-Golomb value
         * @throws IOException for invalid or truncated input
         */
        int se() throws IOException {
            int code = ue((1 << 30) - 1);
            return (code & 1) == 0 ? -code / 2 : (code + 1) / 2;
        }
    }
}
