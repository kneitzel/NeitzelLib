package de.neitzel.rdp;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** Decodes classic little-endian 16/24-bit RDP pixels. */
final class BitmapDecoder {
    /** Bounds image allocations even if the server advertises a larger desktop. */
    static final int MAX_PIXELS = 16 * 1024 * 1024;

    /** Utility class. */
    private BitmapDecoder() {
    }

    /**
     * Decodes the compressed or padded bitmap to native color words in bottom-up order.
     * @param data wire rectangle payload, without its compression header
     * @param width source width
     * @param height source height
     * @param bytes bytes per source pixel
     * @param compressed whether to use the interleaved RLE decoder
     * @return decoded bitmap in source order
     * @throws RdpFailure if dimensions, runs or encoded data are inconsistent
     */
    static int[] decode(ByteBuffer data, int width, int height, int bytes, boolean compressed) throws RdpFailure {
        long count = (long) width * height;
        if (width < 1 || height < 1 || count > MAX_PIXELS || (bytes != 2 && bytes != 3)) {
            throw invalid();
        }
        int[] pixels = new int[(int) count];
        if (compressed) {
            rle(data, pixels, width, bytes);
        } else {
            int stride = (width * bytes + 3) & ~3;
            if ((long) stride * height != data.remaining()) {
                throw invalid();
            }
            for (int row = 0; row < height; row++) {
                for (int x = 0; x < width; x++) {
                    pixels[row * width + x] = pixel(data, bytes);
                }
                data.position(data.position() + stride - width * bytes);
            }
        }
        return pixels;
    }

    /**
     * Expands the regular, lite, mega and special RLE orders.
     * @param data compressed input
     * @param pixels bounded bottom-up destination
     * @param width pixels per scanline
     * @param bytes bytes per wire color word
     * @throws RdpFailure for an invalid order or pixel count
     */
    private static void rle(ByteBuffer data, int[] pixels, int width, int bytes) throws RdpFailure {
        int white = bytes == 2 ? 0xffff : 0xffffff;
        int foreground = white;
        boolean previousBackground = false;
        int previousStart = 0;
        int index = 0;
        while (data.hasRemaining()) {
            int start = index;
            int header = readByte(data);
            int code = header < 0xc0 ? header >>> 5 : header < 0xf0 ? header >>> 4 : header;
            boolean pattern = code == 2 || code == 0xd || code == 0xf2 || code == 0xf7;
            int count = runLength(data, header, code, pattern);
            if (code == 0xe || code == 0xf8) {
                count *= 2;
            }
            if (count < 1 || count > pixels.length - index) {
                throw invalid();
            }
            int end = index + count;
            boolean firstLine = start < width;
            switch (code) {
                case 0, 0xf0 -> {
                    if (previousBackground && (firstLine || previousStart >= width)) {
                        pixels[index] = (firstLine ? 0 : pixels[index - width]) ^ foreground;
                        index++;
                    }
                    while (index < end) {
                        pixels[index] = firstLine ? 0 : pixels[index - width];
                        index++;
                    }
                }
                case 1, 0xf1, 0xc, 0xf6 -> {
                    if (code == 0xc || code == 0xf6) {
                        foreground = pixel(data, bytes);
                    }
                    while (index < end) {
                        pixels[index] = (firstLine ? 0 : pixels[index - width]) ^ foreground;
                        index++;
                    }
                }
                case 2, 0xf2, 0xd, 0xf7, 0xf9, 0xfa -> {
                    if (code == 0xd || code == 0xf7) {
                        foreground = pixel(data, bytes);
                    }
                    int mask = 0;
                    while (index < end) {
                        int bit = (index - start) & 7;
                        if (bit == 0) {
                            mask = code == 0xf9 ? 3 : code == 0xfa ? 5 : readByte(data);
                        }
                        int background = firstLine ? 0 : pixels[index - width];
                        pixels[index++] = (mask & (1 << bit)) != 0 ? background ^ foreground : background;
                    }
                }
                case 3, 0xf3 -> Arrays.fill(pixels, index, end, pixel(data, bytes));
                case 4, 0xf4 -> {
                    while (index < end) {
                        pixels[index++] = pixel(data, bytes);
                    }
                }
                case 0xe, 0xf8 -> {
                    int first = pixel(data, bytes);
                    int second = pixel(data, bytes);
                    while (index < end) {
                        pixels[index++] = first;
                        pixels[index++] = second;
                    }
                }
                case 0xfd -> pixels[index] = white;
                case 0xfe -> pixels[index] = 0;
                default -> throw invalid();
            }
            index = end;
            previousBackground = code == 0 || code == 0xf0;
            previousStart = start;
        }
        if (index != pixels.length) {
            throw invalid();
        }
    }

    /**
     * Decodes the run length encoded in an interleaved bitmap opcode.
     * @param data compressed stream following the header
     * @param header first order byte
     * @param code classified RLE order
     * @param pattern whether compact lengths count groups of eight
     * @return run length in the units of this order
     * @throws RdpFailure if run length bytes are missing
     */
    private static int runLength(ByteBuffer data, int header, int code, boolean pattern) throws RdpFailure {
        if (code >= 0xf9) {
            return code == 0xf9 || code == 0xfa ? 8 : 1;
        }
        if (code >= 0xf0) {
            return readByte(data) | readByte(data) << 8;
        }
        int mask = code >= 0xc ? 15 : 31;
        int encoded = header & mask;
        if (encoded == 0) {
            return readByte(data) + (pattern ? 1 : mask + 1);
        }
        return pattern ? encoded * 8 : encoded;
    }

    /**
     * Reads a packed 16-bit or 24-bit pixel in wire order.
     * @param data wire input
     * @param bytes width of the color word
     * @return little-endian color word
     * @throws RdpFailure if the word is truncated
     */
    static int pixel(ByteBuffer data, int bytes) throws RdpFailure {
        int color = readByte(data) | (readByte(data) << 8);
        return bytes == 3 ? color | (readByte(data) << 16) : color;
    }

    /**
     * Reads an unsigned byte and rejects a truncated bitmap stream.
     * @param input input bytes
     * @return unsigned byte value
     * @throws RdpFailure if compressed data is truncated
     */
    private static int readByte(ByteBuffer input) throws RdpFailure {
        if (!input.hasRemaining()) {
            throw invalid();
        }
        return Byte.toUnsignedInt(input.get());
    }

    /**
     * Converts a packed wire pixel to opaque ARGB.
     * @param pixel raw RGB565 or BGR wire color word
     * @param bytes two for RGB565 or three for BGR
     * @return opaque ARGB pixel
     */
    static int argb(int pixel, int bytes) {
        if (bytes == 3) {
            return 0xff000000 | pixel;
        }
        int red = (pixel >>> 11) & 31;
        int green = (pixel >>> 5) & 63;
        int blue = pixel & 31;
        return 0xff000000 | (red << 19) | (red << 14 & 0x070000)
                | (green << 10) | (green << 4 & 0x0300) | (blue << 3) | (blue >>> 2);
    }

    /**
     * Creates the protocol error reported for malformed bitmap data.
     * @return sanitized bitmap error
     */
    static RdpFailure invalid() {
        return new RdpFailure(RdpEvent.Reason.PROTOCOL, java.util.OptionalLong.empty(), null);
    }
}
