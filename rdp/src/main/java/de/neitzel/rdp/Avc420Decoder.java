package de.neitzel.rdp;

import java.io.IOException;
import java.nio.ByteBuffer;

/** Stateful H.264 decoder for one surface's ordered YUV420 pictures, including AVC444 subframes. */
public interface Avc420Decoder extends AutoCloseable {
    /**
     * Decodes one Annex B access unit. The input is read-only and can expire when this method returns.
     * @param annexB an H.264 access unit including any in-band parameter sets
     * @return the decoded picture, or null for a parameter-only access unit
     * @throws IOException if the access unit is invalid or uses an unsupported H.264 feature
     */
    Picture decode(ByteBuffer annexB) throws IOException;

    /** Releases reference pictures and decoder resources. */
    @Override
    void close();

    /** Supplies a fresh decoder for each graphics surface receiving AVC data. */
    @FunctionalInterface
    interface Factory {
        /**
         * Creates a decoder for a new graphics surface.
         * @return an owned decoder with no stream history
         */
        Avc420Decoder open();
    }

    /**
     * Eight-bit planar YUV420 samples, in coded coordinates. The renderer reads the arrays
     * synchronously. A decoder may reuse them on the next call.
     * @param width coded width, a multiple of 16
     * @param height coded height, a multiple of 16
     * @param y unsigned luma values in top-down row order
     * @param u unsigned U values at half width and half height
     * @param v unsigned V values at half width and half height
     */
    record Picture(int width, int height, byte[] y, byte[] u, byte[] v) {
        /** Maximum coded area accepted by the graphics pipeline. */
        public static final int MAX_PIXELS = BitmapDecoder.MAX_PIXELS;

        /** Validates the coded geometry and tightly packed planes.
         * @param width coded width, a multiple of 16
         * @param height coded height, a multiple of 16
         * @param y unsigned luma values in top-down row order
         * @param u unsigned U values at half width and half height
         * @param v unsigned V values at half width and half height
         */
        public Picture {
            long pixels = (long) width * height;
            if (width <= 0 || height <= 0 || (width & 15) != 0 || (height & 15) != 0 || pixels > MAX_PIXELS
                    || y.length != pixels || u.length != pixels / 4 || v.length != pixels / 4) {
                throw new IllegalArgumentException("Invalid AVC420 coded picture");
            }
        }
    }
}
