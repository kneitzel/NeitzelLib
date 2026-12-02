package de.neitzel.rdp;

import java.nio.ByteBuffer;

import static de.neitzel.rdp.GraphicsDesktop.*;

/** Decoder for RGB and YCoCg RDP 6.0 planar bitmap streams. */
final class PlanarBitmap {
    /** Utility class. */
    private PlanarBitmap() {}

    /**
     * Decodes an RDP planar bitmap, preserving its alpha plane when requested.
     * @param data framed planar bitmap
     * @param width bitmap width
     * @param height bitmap height
     * @param preserveAlpha whether to use the optional alpha plane
     * @return top-down ARGB pixels
     * @throws RdpFailure for invalid flags or plane data
     */
    static int[] decode(ByteBuffer data, int width, int height, boolean preserveAlpha) throws RdpFailure {
        int header = u8(data);
        int loss = header & 7;
        boolean subsampled = (header & 8) != 0;
        boolean rle = (header & 16) != 0;
        boolean hasAlpha = (header & 32) == 0;
        if ((header & 0xc0) != 0 || (subsampled && loss == 0)) {
            throw Zgfx.invalid();
        }
        byte[] alpha = hasAlpha ? plane(data, width, height, rle) : null;
        byte[] first = plane(data, width, height, rle);
        int chromaWidth = subsampled ? (width + 1) / 2 : width;
        int chromaHeight = subsampled ? (height + 1) / 2 : height;
        byte[] second = plane(data, chromaWidth, chromaHeight, rle);
        byte[] third = plane(data, chromaWidth, chromaHeight, rle);
        if (!rle && data.remaining() == 1) {
            data.get(); // Pad1 is unused.
        }
        if (loss != 0) {
            return ycocg(width, height, width, chromaWidth, subsampled, loss, first, second, third,
                    preserveAlpha ? alpha : null);
        }
        int[] pixels = new int[width * height];
        for (int i = 0; i < pixels.length; i++) {
            int a = preserveAlpha && alpha != null ? Byte.toUnsignedInt(alpha[i]) : 255;
            pixels[i] = (a << 24) | (Byte.toUnsignedInt(first[i]) << 16)
                    | (Byte.toUnsignedInt(second[i]) << 8) | Byte.toUnsignedInt(third[i]);
        }
        return pixels;
    }

    /**
     * Reads a raw or run-length-encoded color plane.
     * @param data plane bytes
     * @param width number of samples in a line
     * @param height number of lines
     * @param rle whether the plane uses scanline RLE
     * @return decoded sample plane
     * @throws RdpFailure if a run exceeds the remaining scanline
     */
    private static byte[] plane(ByteBuffer data, int width, int height, boolean rle) throws RdpFailure {
        byte[] plane = new byte[width * height];
        if (!rle) {
            data.get(plane);
            return plane;
        }
        for (int y = 0; y < height; y++) {
            int start = y * width;
            int value = 0;
            for (int x = 0; x < width; ) {
                int control = u8(data);
                int run = control & 15;
                int raw = control >>> 4;
                if (run == 1 || run == 2) {
                    run = run * 16 + raw;
                    raw = 0;
                }
                if (raw + run == 0 || raw + run > width - x) {
                    throw Zgfx.invalid();
                }
                for (int i = 0; i < raw + run; i++, x++) {
                    if (i < raw) {
                        int next = u8(data);
                        value = y == 0 ? next : ((next & 1) == 0 ? next / 2 : -(next + 1) / 2);
                    }
                    int prior = y == 0 ? 0 : Byte.toUnsignedInt(plane[start + x - width]);
                    plane[start + x] = (byte) (prior + value);
                }
            }
        }
        return plane;
    }

    /**
     * Converts unsigned luma and signed, possibly subsampled color planes to ARGB.
     * @param width display width
     * @param height display height
     * @param stride luma plane stride
     * @param chromaStride chroma plane stride
     * @param subsampled whether chroma uses one sample per 2×2 block
     * @param loss encoded color-loss level
     * @param luma Y plane
     * @param orange Co plane
     * @param green Cg plane
     * @param alpha optional full-size alpha plane
     * @return top-down ARGB pixels
     */
    static int[] ycocg(int width, int height, int stride, int chromaStride, boolean subsampled, int loss,
                       byte[] luma, byte[] orange, byte[] green, byte[] alpha) {
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = y * width + x;
                int sample = subsampled ? (y / 2) * chromaStride + x / 2 : y * chromaStride + x;
                int yy = Byte.toUnsignedInt(luma[y * stride + x]);
                int co = (byte) (orange[sample] << (loss - 1));
                int cg = (byte) (green[sample] << (loss - 1));
                int a = alpha == null ? 255 : Byte.toUnsignedInt(alpha[i]);
                pixels[i] = (a << 24) | (Math.clamp(yy + co - cg, 0, 255) << 16)
                        | (Math.clamp(yy + cg, 0, 255) << 8) | Math.clamp(yy - co - cg, 0, 255);
            }
        }
        return pixels;
    }
}
