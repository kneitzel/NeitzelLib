package de.neitzel.rdp;

import java.nio.ByteBuffer;
import java.util.Arrays;

import static de.neitzel.rdp.GraphicsDesktop.*;

/** NSCodec color planes used by ClearCodec subcodec 1. */
final class NsBitmap {
    /** Utility class. */
    private NsBitmap() {}

    /**
     * Decodes an NSCodec bitmap into opaque pixels.
     * @param data encoded NSCodec bitmap
     * @param width bitmap width
     * @param height bitmap height
     * @return decoded ARGB values
     * @throws RdpFailure for invalid plane lengths or data
     */
    static int[] decode(ByteBuffer data, int width, int height) throws RdpFailure {
        int[] lengths = {data.getInt(), data.getInt(), data.getInt(), data.getInt()};
        int loss = u8(data);
        int sampling = u8(data);
        data.getShort(); // Reserved.
        if (loss < 1 || loss > 7 || sampling > 1 || lengths[0] < 1 || lengths[1] < 1 || lengths[2] < 1) {
            throw Zgfx.invalid();
        }
        int stride = sampling == 0 ? width : (width + 7) & ~7;
        int chromaStride = sampling == 0 ? width : stride / 2;
        int chromaHeight = sampling == 0 ? height : (height + 1) / 2;
        byte[] luma = plane(take(data, lengths[0]), stride * height);
        byte[] co = plane(take(data, lengths[1]), chromaStride * chromaHeight);
        byte[] cg = plane(take(data, lengths[2]), chromaStride * chromaHeight);
        byte[] alpha = lengths[3] == 0 ? null : plane(take(data, lengths[3]), width * height);
        return PlanarBitmap.ycocg(width, height, stride, chromaStride, sampling == 1, loss, luma, co, cg, alpha);
    }

    /**
     * Expands one run-length-encoded NSCodec color plane.
     * @param data raw or run-length encoded plane
     * @param count expected number of samples
     * @return decoded plane
     * @throws RdpFailure for an inconsistent run or a truncated plane
     */
    private static byte[] plane(ByteBuffer data, int count) throws RdpFailure {
        if (data.remaining() > count || (data.remaining() < count && count < 4)) {
            throw Zgfx.invalid();
        }
        byte[] decoded = new byte[count];
        if (data.remaining() == count) {
            data.get(decoded);
            return decoded;
        }
        int offset = 0;
        while (offset < count - 4) {
            byte value = data.get();
            int amount = 1;
            if (count - offset > 5 && data.hasRemaining() && data.get(data.position()) == value) {
                data.get();
                amount = u8(data);
                amount = amount == 255 ? data.getInt() : amount + 2;
            }
            if (amount < 1 || amount > count - 4 - offset) {
                throw Zgfx.invalid();
            }
            Arrays.fill(decoded, offset, offset + amount, value);
            offset += amount;
        }
        data.get(decoded, offset, 4);
        end(data);
        return decoded;
    }
}
