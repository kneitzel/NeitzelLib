package de.neitzel.rdp;

import java.nio.ByteBuffer;
import java.util.Arrays;

import static de.neitzel.rdp.GraphicsDesktop.*;

/** ClearCodec's residual, vertical-band and subcodec layers and session caches. */
final class ClearCodec {

    /** Creates a decoder with empty vertical-bar caches. */
    ClearCodec() {
    }

    /** Full vertical bars (maximum height 52). */
    private final int[][] bars = new int[32768][];
    /** Foreground portions of vertical bars (maximum height 52). */
    private final int[][] shortBars = new int[16384][];
    /** Previously decoded glyph images (maximum size 1,024 pixels per glyph). */
    private final int[][] glyphs = new int[4000][];
    /** Next insertion slot for a full bar. */
    private int barCursor;
    /** Next insertion slot for a short bar. */
    private int shortCursor;
    /** Byte sequence expected on this stream. */
    private int sequence;

    /** Releases all ClearCodec state when the graphics channel is closed. */
    void reset() {
        resetBars();
        Arrays.fill(glyphs, null);
        sequence = 0;
    }

    /** Resets both vertical-bar tables. */
    private void resetBars() {
        Arrays.fill(bars, null);
        Arrays.fill(shortBars, null);
        barCursor = 0;
        shortCursor = 0;
    }

    /**
     * Decodes a ClearCodec bitmap, applying the residual, band, and subcodec layers.
     * @param data encoded ClearCodec bitmap
     * @param width target rectangle width
     * @param height target rectangle height
     * @return top-down ARGB pixels
     * @throws RdpFailure if any layer is malformed or unsupported
     */
    int[] decode(ByteBuffer data, int width, int height) throws RdpFailure {
        int count = area(width, height);
        int flags = u8(data);
        if ((flags & ~7) != 0 || ((flags & 2) != 0 && (flags & 1) == 0) || u8(data) != sequence) {
            throw Zgfx.invalid();
        }
        sequence = (sequence + 1) & 255;
        if ((flags & 4) != 0) {
            resetBars();
        }
        int glyph = (flags & 1) == 0 ? -1 : u16(data);
        if (glyph >= glyphs.length || (glyph >= 0 && count > 1024)) {
            throw Zgfx.invalid();
        }
        if ((flags & 2) != 0) {
            end(data);
            if (glyphs[glyph] == null || glyphs[glyph].length != count) {
                throw Zgfx.invalid();
            }
            return glyphs[glyph].clone();
        }
        int residual = data.getInt();
        int bandsLength = data.getInt();
        int subcodecs = data.getInt();
        int[] pixels = new int[count];
        if (residual != 0) {
            residual(take(data, residual), pixels);
        }
        bands(take(data, bandsLength), pixels, width, height);
        subcodecs(take(data, subcodecs), pixels, width, height);
        if (glyph >= 0) {
            glyphs[glyph] = pixels.clone();
        }
        return pixels;
    }

    /**
     * Expands the residual color runs into the destination pixels.
     * @param data color/run pairs
     * @param pixels target bitmap
     * @throws RdpFailure if runs fail to fill the bitmap
     */
    private static void residual(ByteBuffer data, int[] pixels) throws RdpFailure {
        int i = 0;
        while (data.hasRemaining()) {
            int color = bgr(data);
            int run = runLength(data);
            if (run < 1 || run > pixels.length - i) {
                throw Zgfx.invalid();
            }
            Arrays.fill(pixels, i, i + run, color);
            i += run;
        }
        if (i != pixels.length) {
            throw Zgfx.invalid();
        }
    }

    /**
     * Applies the vertical bands to the bitmap.
     * @param data vertical bands
     * @param pixels target bitmap
     * @param width line stride in pixels
     * @param height number of rows
     * @throws RdpFailure if the band or cache references are invalid
     */
    private void bands(ByteBuffer data, int[] pixels, int width, int height) throws RdpFailure {
        while (data.hasRemaining()) {
            int left = u16(data);
            int right = u16(data);
            int top = u16(data);
            int bottom = u16(data);
            int background = bgr(data);
            int lines = bottom - top + 1;
            if (right < left || right >= width || lines < 1 || lines > 52 || bottom >= height) {
                throw Zgfx.invalid();
            }
            for (int x = left; x <= right; x++) {
                int[] bar = verticalBar(data, lines, background);
                for (int row = 0; row < lines; row++) {
                    pixels[(top + row) * width + x] = bar[row];
                }
            }
        }
    }

    /**
     * Reads or reconstructs a vertical bar, using the codec cache when requested.
     * @param data next vertical bar entry
     * @param rows full bar height
     * @param background band color outside the foreground
     * @return a complete bar
     * @throws RdpFailure if the entry is malformed
     */
    private int[] verticalBar(ByteBuffer data, int rows, int background) throws RdpFailure {
        int header = u16(data);
        if ((header & 0x8000) != 0) {
            int[] found = bars[header & 0x7fff];
            if (found == null || found.length != rows) {
                throw Zgfx.invalid();
            }
            return found;
        }
        int start;
        int[] foreground;
        if ((header & 0x4000) != 0) {
            start = u8(data);
            foreground = shortBars[header & 0x3fff];
        } else {
            start = header & 255;
            int stop = header >>> 8;
            if (stop < start || stop > rows) {
                throw Zgfx.invalid();
            }
            foreground = new int[stop - start];
            for (int i = 0; i < foreground.length; i++) {
                foreground[i] = bgr(data);
            }
            shortBars[shortCursor] = foreground;
            shortCursor = (shortCursor + 1) % shortBars.length;
        }
        if (foreground == null || start + foreground.length > rows) {
            throw Zgfx.invalid();
        }
        int[] full = new int[rows];
        Arrays.fill(full, background);
        System.arraycopy(foreground, 0, full, start, foreground.length);
        bars[barCursor] = full;
        barCursor = (barCursor + 1) % bars.length;
        return full;
    }

    /**
     * Decodes the subcodec patches and copies them into the destination bitmap.
     * @param data encoded local patches
     * @param pixels target bitmap
     * @param width line stride in pixels
     * @param height number of rows
     * @throws RdpFailure if an encoded patch is malformed or unsupported
     */
    private static void subcodecs(ByteBuffer data, int[] pixels, int width, int height) throws RdpFailure {
        while (data.hasRemaining()) {
            int x = u16(data);
            int y = u16(data);
            int w = u16(data);
            int h = u16(data);
            int size = data.getInt();
            int type = u8(data);
            if (w == 0 || h == 0 || x + w > width || y + h > height) {
                throw Zgfx.invalid();
            }
            var part = take(data, size);
            int[] patch = switch (type) {
                case 0 -> raw(part, w * h);
                case 1 -> NsBitmap.decode(part, w, h);
                case 2 -> rlex(part, w * h);
                default -> throw Zgfx.invalid();
            };
            end(part);
            for (int row = 0; row < h; row++) {
                System.arraycopy(patch, row * w, pixels, (y + row) * width + x, w);
            }
        }
    }

    /**
     * Reads an uncompressed sequence of packed pixels.
     * @param data packed BGR data
     * @param count expected pixels
     * @return decoded bitmap
     * @throws RdpFailure for an inconsistent data size
     */
    private static int[] raw(ByteBuffer data, int count) throws RdpFailure {
        if (data.remaining() != count * 3) {
            throw Zgfx.invalid();
        }
        int[] pixels = new int[count];
        for (int i = 0; i < count; i++) {
            pixels[i] = bgr(data);
        }
        return pixels;
    }

    /**
     * Expands a palette-indexed RLEX bitmap.
     * @param data RLEX palette and run/suite pairs
     * @param count expected pixels
     * @return decoded bitmap
     * @throws RdpFailure for invalid palette references or lengths
     */
    private static int[] rlex(ByteBuffer data, int count) throws RdpFailure {
        int colors = u8(data);
        if (colors < 1 || colors > 127) {
            throw Zgfx.invalid();
        }
        int[] palette = new int[colors];
        for (int i = 0; i < colors; i++) {
            palette[i] = bgr(data);
        }
        int bits = Math.max(1, 32 - Integer.numberOfLeadingZeros(colors - 1));
        int mask = (1 << bits) - 1;
        int[] pixels = new int[count];
        int i = 0;
        while (i < count) {
            int header = u8(data);
            int stop = header & mask;
            int depth = header >>> bits;
            int start = stop - depth;
            int run = runLength(data);
            if (start < 0 || stop >= colors || run < 0 || run > count - i - depth - 1) {
                throw Zgfx.invalid();
            }
            Arrays.fill(pixels, i, i + run, palette[start]);
            i += run;
            System.arraycopy(palette, start, pixels, i, depth + 1);
            i += depth + 1;
        }
        return pixels;
    }

    /**
     * Reads an opaque pixel in wire BGR order.
     * @param data little-endian BGR triple
     * @return opaque ARGB pixel
     */
    private static int bgr(ByteBuffer data) {
        int blue = u8(data);
        int green = u8(data);
        return 0xff000000 | (u8(data) << 16) | (green << 8) | blue;
    }
}
