package de.neitzel.rdp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.BitSet;
import java.util.function.Consumer;

import de.neitzel.rdp.Avc420Decoder.Picture;
import de.neitzel.rdp.Avc420Bitmap.Update;
import de.neitzel.rdp.GraphicsDesktop.Rect;

/** Reconstructs either RDP AVC444 layout with the latest main-view samples on this surface. */
final class Avc444Bitmap {
    /** Surface bounds, excluding any padding in the coded picture. */
    private final Rect bounds;
    /** Main-view luma samples in surface coordinates. */
    private final byte[] luma;
    /** Main-view averaged U samples for even rows and columns. */
    private final byte[] mainU;
    /** Main-view averaged V samples for even rows and columns. */
    private final byte[] mainV;
    /** Which surface pixels have received a main-view update. */
    private final BitSet available = new BitSet();
    /** Width of the retained subsampled planes. */
    private final int chromaStride;

    /**
     * Creates a reconstruction buffer for one AVC444 surface.
     * @param bounds destination surface in local coordinates
     */
    Avc444Bitmap(Rect bounds) {
        this.bounds = bounds;
        luma = new byte[bounds.width() * bounds.height()];
        chromaStride = (bounds.width() + 1) / 2;
        int chromaSize = chromaStride * ((bounds.height() + 1) / 2);
        mainU = new byte[chromaSize];
        mainV = new byte[chromaSize];
    }

    /**
     * Reads the two possible subframes in decode order, using the same H.264 reference history.
     * @param data AVC444 bitmap stream
     * @param decoder surface decoder
     * @param v2 whether the auxiliary view uses the AVC444v2 layout
     * @param pixels destination RGB pixels
     * @param changed receives each updated region
     * @throws IOException if a subframe or operation is invalid
     */
    void apply(ByteBuffer data, Avc420Decoder decoder, boolean v2, int[] pixels, Consumer<Rect> changed)
            throws IOException {
        int header = data.getInt();
        int operation = header >>> 30;
        int firstLength = header & 0x3fffffff;
        switch (operation) {
            case 0 -> {
                var first = GraphicsDesktop.take(data, firstLength);
                main(Avc420Bitmap.decode(first, decoder, bounds), pixels, changed);
                auxiliary(Avc420Bitmap.decode(data, decoder, bounds), v2, pixels, changed);
            }
            case 1 -> {
                if (firstLength != data.remaining()) {
                    throw Zgfx.invalid();
                }
                main(Avc420Bitmap.decode(data, decoder, bounds), pixels, changed);
            }
            case 2 -> {
                if (firstLength != 0) {
                    throw Zgfx.invalid();
                }
                auxiliary(Avc420Bitmap.decode(data, decoder, bounds), v2, pixels, changed);
            }
            default -> throw Zgfx.invalid();
        }
    }

    /**
     * Saves the main samples inside each mask and displays their YUV420 preview.
     * @param update decoded main view and region mask
     * @param pixels destination RGB pixels
     * @param changed receives updated regions
     */
    private void main(Update update, int[] pixels, Consumer<Rect> changed) {
        var picture = update.picture();
        for (Rect region : update.regions()) {
            for (int y = region.top(); y < region.bottom(); y++) {
                int start = y * bounds.width() + region.left();
                available.set(start, start + region.width());
                for (int x = region.left(); x < region.right(); x++) {
                    int target = y * bounds.width() + x;
                    int sourceChroma = (y / 2) * (picture.width() / 2) + x / 2;
                    byte u = picture.u()[sourceChroma];
                    byte v = picture.v()[sourceChroma];
                    byte sample = picture.y()[y * picture.width() + x];
                    luma[target] = sample;
                    if (((x | y) & 1) == 0) {
                        int targetChroma = y / 2 * chromaStride + x / 2;
                        mainU[targetChroma] = u;
                        mainV[targetChroma] = v;
                    }
                    pixels[target] = Avc420Bitmap.rgb(sample, u, v);
                }
            }
            changed.accept(region);
        }
    }

    /**
     * Combines each masked pixel with its retained main view. The auxiliary
     * samples for the inverse filter can lie outside the output mask.
     * @param update decoded auxiliary view and region mask
     * @param v2 whether to unpack the AVC444v2 layout
     * @param pixels destination RGB pixels
     * @param changed receives updated regions
     * @throws RdpFailure if a region has no matching main-view samples
     */
    private void auxiliary(Update update, boolean v2, int[] pixels, Consumer<Rect> changed) throws RdpFailure {
        var picture = update.picture();
        for (Rect region : update.regions()) {
            for (int y = region.top(); y < region.bottom(); y++) {
                int start = y * bounds.width() + region.left();
                if (available.nextClearBit(start) < start + region.width()) {
                    throw Zgfx.invalid();
                }
            }
        }
        for (Rect region : update.regions()) {
            for (int y = region.top(); y < region.bottom(); y++) {
                for (int x = region.left(); x < region.right(); x++) {
                    int target = y * bounds.width() + x;
                    int chroma = y / 2 * chromaStride + x / 2;
                    byte u;
                    byte v;
                    if (((x | y) & 1) == 0) {
                        u = reverse(picture, v2, x, y, false, mainU[chroma]);
                        v = reverse(picture, v2, x, y, true, mainV[chroma]);
                    } else {
                        u = (byte) detail(picture, v2, x, y, false);
                        v = (byte) detail(picture, v2, x, y, true);
                    }
                    pixels[target] = Avc420Bitmap.rgb(luma[target], u, v);
                }
            }
            changed.accept(region);
        }
    }

    /**
     * Recovers one subsampled chroma value from the main average and auxiliary detail.
     * @param picture auxiliary view
     * @param v2 whether to use the AVC444v2 layout
     * @param x even surface column
     * @param y even surface row
     * @param v whether to reconstruct V instead of U
     * @param average main-view chroma sample
     * @return the even/even sample after undoing the encoder's 2×2 average
     */
    private static byte reverse(Picture picture, boolean v2, int x, int y, boolean v, byte average) {
        int sample = 4 * Byte.toUnsignedInt(average) - detail(picture, v2, x + 1, y, v)
                - detail(picture, v2, x, y + 1, v) - detail(picture, v2, x + 1, y + 1, v);
        return (byte) Math.clamp(sample, 0, 255);
    }

    /**
     * Reads an auxiliary chroma detail sample using the selected AVC444 layout.
     * @param picture auxiliary view in coded coordinates
     * @param v2 whether to use the AVC444v2 layout
     * @param x surface column
     * @param y surface row
     * @param v whether to unpack V instead of U
     * @return chroma sample for a pixel with an odd row or column
     */
    private static int detail(Picture picture, boolean v2, int x, int y, boolean v) {
        int width = picture.width();
        if (v2) {
            if ((x & 1) != 0) {
                return Byte.toUnsignedInt(picture.y()[y * width + x / 2 + (v ? width / 2 : 0)]);
            }
            var plane = (x & 2) == 0 ? picture.u() : picture.v();
            return Byte.toUnsignedInt(plane[y / 2 * (width / 2) + x / 4 + (v ? width / 4 : 0)]);
        }
        if ((y & 1) != 0) {
            // B4 and B5 occupy the eight U and eight V rows of each macroblock.
            int row = (y & ~15) + (y & 15) / 2 + (v ? 8 : 0);
            return Byte.toUnsignedInt(picture.y()[row * width + x]);
        }
        var plane = v ? picture.v() : picture.u();
        return Byte.toUnsignedInt(plane[y / 2 * (width / 2) + x / 2]);
    }
}
