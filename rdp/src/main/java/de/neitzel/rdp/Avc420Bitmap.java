package de.neitzel.rdp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import de.neitzel.rdp.GraphicsDesktop.Rect;

import static de.neitzel.rdp.GraphicsDesktop.u16;

/** Applies an RDP AVC420 region mask and full-range BT.709 conversion to decoded planes. */
final class Avc420Bitmap {
    /** Utility class. */
    private Avc420Bitmap() {
    }

    /**
     * Decodes the AVC420 update and copies its marked regions into the destination surface.
     * @param data bitmap stream including region and quantization metadata
     * @param decoder surface's H.264 stream decoder
     * @param width destination surface width
     * @param height destination surface height
     * @param pixels destination surface
     * @param changed receives each updated rectangle
     * @throws IOException for invalid metadata, frame dimensions or H.264 data
     */
    static void apply(ByteBuffer data, Avc420Decoder decoder, int width, int height, int[] pixels,
                      Consumer<Rect> changed) throws IOException {
        var update = decode(data, decoder, new Rect(0, 0, width, height));
        if (update.picture() == null) {
            return;
        }
        for (Rect rectangle : update.regions()) {
            copy(update.picture(), rectangle, width, pixels);
            changed.accept(rectangle);
        }
    }

    /**
     * Reads and validates the shared AVC420 subframe format before rendering.
     * @param data bitmap stream including region and quantization metadata
     * @param decoder surface's H.264 stream decoder
     * @param bounds destination surface bounds
     * @return region mask clipped to the surface and decoded planes
     * @throws IOException for invalid metadata, frame dimensions or H.264 data
     */
    static Update decode(ByteBuffer data, Avc420Decoder decoder, Rect bounds) throws IOException {
        int count = data.getInt();
        if (count < 0 || count > (data.remaining() - 1) / 10) {
            throw Zgfx.invalid();
        }
        var regions = new ArrayList<Rect>();
        for (int i = 0; i < count; i++) {
            var rectangle = new Rect(u16(data), u16(data), u16(data), u16(data));
            if (rectangle.empty()) {
                throw Zgfx.invalid();
            }
            var clipped = rectangle.intersect(bounds);
            if (!clipped.empty()) {
                regions.add(clipped);
            }
        }
        // Quantization and quality bytes duplicate information carried in H.264.
        data.position(data.position() + count * 2);
        if (!data.hasRemaining()) {
            throw Zgfx.invalid();
        }
        var picture = decoder.decode(data.asReadOnlyBuffer());
        data.position(data.limit());
        if (picture == null) {
            if (count != 0) {
                throw Zgfx.invalid();
            }
            return new Update(null, regions);
        }
        var coded = new Rect(0, 0, picture.width(), picture.height());
        for (Rect rectangle : regions) {
            if (!coded.contains(rectangle)) {
                throw Zgfx.invalid();
            }
        }
        return new Update(picture, regions);
    }

    /**
     * Converts pixels in their coded coordinates, including odd region origins.
     * @param picture decoded YUV420 planes
     * @param rectangle clipped update bounds
     * @param stride destination stride
     * @param pixels destination surface
     */
    private static void copy(Avc420Decoder.Picture picture, Rect rectangle, int stride, int[] pixels) {
        byte[] luma = picture.y();
        byte[] u = picture.u();
        byte[] v = picture.v();
        int frameWidth = picture.width();
        for (int y = rectangle.top(); y < rectangle.bottom(); y++) {
            int lumaRow = y * frameWidth;
            int chromaRow = (y / 2) * (frameWidth / 2);
            for (int x = rectangle.left(); x < rectangle.right(); x++) {
                int chroma = chromaRow + x / 2;
                pixels[y * stride + x] = rgb(luma[lumaRow + x], u[chroma], v[chroma]);
            }
        }
    }

    /**
     * Converts a full-range BT.709 YUV sample to an opaque ARGB pixel.
     * @param y full-range luma sample
     * @param u unsigned U sample as a byte
     * @param v unsigned V sample as a byte
     * @return opaque RGB converted with BT.709 coefficients
     */
    static int rgb(byte y, byte u, byte v) {
        int cb = Byte.toUnsignedInt(u) - 128;
        int cr = Byte.toUnsignedInt(v) - 128;
        int yy = (Byte.toUnsignedInt(y) << 16) + 32_768;
        int red = Math.clamp((yy + 103_206 * cr) >> 16, 0, 255);
        int green = Math.clamp((yy - 12_276 * cb - 30_679 * cr) >> 16, 0, 255);
        int blue = Math.clamp((yy + 121_609 * cb) >> 16, 0, 255);
        return 0xff000000 | red << 16 | green << 8 | blue;
    }

    /**
     * Holds the decoded planes and the surface regions updated by the wire command.
     * @param picture decoded planes, or null for a parameter-only update
     * @param regions clipped mask in surface coordinates
     */
    record Update(Avc420Decoder.Picture picture, List<Rect> regions) {}
}
