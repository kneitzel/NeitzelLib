package de.neitzel.rdp;

import java.nio.ByteBuffer;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

import static de.neitzel.rdp.GraphicsDesktop.*;

/** RemoteFX Progressive framing, entropy decoding and refinement for one surface context. */
final class ProgressiveBitmap {

    /** Creates a decoder with no progressive tile state. */
    ProgressiveBitmap() {
    }

    /** Number of pixels and wavelet coefficients in one tile component. */
    private static final int COEFFICIENTS = 4096;
    /** Subband sizes in HL1, LH1, HH1 through LL3 order for the regular transform. */
    private static final int[] REGULAR = {1024, 1024, 1024, 256, 256, 256, 64, 64, 64, 64};
    /** Subband sizes for the Reduce-Extrapolate transform. */
    private static final int[] EXTRAPOLATED = {1023, 1023, 961, 272, 272, 256, 72, 72, 64, 81};
    /** Maps quantizer wire order to the serialized coefficient order. */
    private static final int[] QUANT_ORDER = {7, 8, 9, 4, 5, 6, 1, 2, 3, 0};
    /** Full-quality refinement offsets. */
    private static final int[][] FULL = new int[3][10];
    /** Tile history indexed by the two tile coordinates. */
    private final Map<Integer, Tile> tiles = new HashMap<>();
    /** Refinement state indexed by codec context and then tile. */
    private final Map<Integer, Map<Integer, Pass>> contexts = new HashMap<>();

    /**
     * Decodes a progressive graphics update for the specified codec context.
     * @param context codec context ID for progressive passes
     * @param data framed RemoteFX Progressive payload
     * @param width target surface width
     * @param height target surface height
     * @param surface surface to update
     * @param damage reports clipped rectangles changed by the update
     * @throws RdpFailure if the payload or decoder state is invalid
     */
    void decode(int context, ByteBuffer data, int width, int height, int[] surface, Consumer<Rect> damage)
            throws RdpFailure {
        if (!contexts.containsKey(context) && contexts.size() == 4) {
            throw Zgfx.invalid();
        }
        var passes = contexts.computeIfAbsent(context, ignored -> new HashMap<>());
        int regions = -1;
        boolean ended = false;
        while (data.hasRemaining()) {
            int type = u16(data);
            var body = take(data, data.getInt() - 6);
            switch (type) {
                case 0xccc0 -> {
                    if (regions >= 0 || body.getInt() != 0xcaccacca || u16(body) != 0x0100) {
                        throw Zgfx.invalid();
                    }
                }
                case 0xccc3 -> {
                    if (regions >= 0 || u8(body) != 0 || u16(body) != 64) {
                        throw Zgfx.invalid();
                    }
                    u8(body); // The difference flag is encoded on each tile.
                }
                case 0xccc1 -> {
                    if (regions >= 0) {
                        throw Zgfx.invalid();
                    }
                    body.getInt(); // Codec frame index.
                    regions = u16(body);
                }
                case 0xccc4 -> {
                    if (ended || regions < 1) {
                        throw Zgfx.invalid();
                    }
                    region(body, width, height, surface, damage, passes);
                    regions--;
                }
                case 0xccc2 -> {
                    if (regions != 0 || ended) {
                        throw Zgfx.invalid();
                    }
                    ended = true;
                }
                default -> throw Zgfx.invalid();
            }
            end(body);
        }
        if (!ended) {
            throw Zgfx.invalid();
        }
    }

    /**
     * Discards refinement state, preserving difference coefficients owned by the surface.
     * @param context codec context ID being retired
     */
    void discard(int context) {
        contexts.remove(context);
    }

    /**
     * Parses clip rectangles and quantizers, then updates the tiles that cover the region.
     * @param body RemoteFX region block
     * @param width target surface width
     * @param height target surface height
     * @param surface target pixels
     * @param damage changed regions
     * @param passes refinement state for the current codec context
     * @throws RdpFailure if the region is malformed
     */
    private void region(ByteBuffer body, int width, int height, int[] surface, Consumer<Rect> damage,
                        Map<Integer, Pass> passes) throws RdpFailure {
        int side = u8(body);
        int rectCount = u16(body);
        int quantCount = u8(body);
        int progressiveCount = u8(body);
        int flags = u8(body);
        int tileCount = u16(body);
        int size = body.getInt();
        if (side != 64 || rectCount == 0 || quantCount > 7
                || tileCount > ((width + 63) / 64) * ((height + 63) / 64)) {
            throw Zgfx.invalid();
        }
        Rect bounds = new Rect(0, 0, width, height);
        Rect[] rects = new Rect[rectCount];
        for (int i = 0; i < rectCount; i++) {
            int x = u16(body);
            int y = u16(body);
            rects[i] = new Rect(x, y, x + u16(body), y + u16(body)).intersect(bounds);
        }
        int[][] base = new int[quantCount][];
        for (int i = 0; i < quantCount; i++) {
            base[i] = quant(body, 6, 15);
        }
        int[][][] refinements = new int[progressiveCount][][];
        for (int i = 0; i < progressiveCount; i++) {
            u8(body); // Descriptive quality, separate from the table index on the tile.
            refinements[i] = new int[][] {quant(body, 0, 8), quant(body, 0, 8), quant(body, 0, 8)};
        }
        var encoded = take(body, size);
        for (int i = 0; i < tileCount; i++) {
            int type = u16(encoded);
            var tile = take(encoded, encoded.getInt() - 6);
            decodeTile(type, tile, base, refinements, (flags & 1) != 0, width, height, passes);
            end(tile);
        }
        end(encoded);
        for (Rect rect : rects) {
            if (!rect.empty()) {
                blit(rect, width, surface);
                damage.accept(rect);
            }
        }
    }

    /**
     * Renders the decoded tiles intersecting the requested rectangle into the surface.
     * @param rect clipped area to copy
     * @param width surface stride
     * @param surface target pixels
     * @throws RdpFailure if no decoded tile covers the requested area
     */
    private void blit(Rect rect, int width, int[] surface) throws RdpFailure {
        for (int y = rect.top() / 64; y <= (rect.bottom() - 1) / 64; y++) {
            for (int x = rect.left() / 64; x <= (rect.right() - 1) / 64; x++) {
                var tile = tiles.get(tileKey(x, y));
                if (tile == null) {
                    throw Zgfx.invalid();
                }
                int left = x * 64;
                int top = y * 64;
                var area = rect.intersect(new Rect(left, top, left + 64, top + 64));
                for (int row = area.top(); row < area.bottom(); row++) {
                    System.arraycopy(tile.pixels, (row - top) * 64 + area.left() - left,
                            surface, row * width + area.left(), area.width());
                }
            }
        }
    }

    /**
     * Applies a first or refinement pass to a progressive tile.
     * @param type tile block type
     * @param body tile metadata and entropy streams
     * @param base quantization tables
     * @param refinements progressive quantization tables
     * @param extrapolated whether to use the Reduce-Extrapolate inverse wavelet transform
     * @param width target surface width
     * @param height target surface height
     * @param passes refinement state for the current codec context
     * @throws RdpFailure if metadata or coefficient streams are invalid
     */
    private void decodeTile(int type, ByteBuffer body, int[][] base, int[][][] refinements, boolean extrapolated,
                            int width, int height, Map<Integer, Pass> passes) throws RdpFailure {
        int[] indexes = {u8(body), u8(body), u8(body)};
        int x = u16(body);
        int y = u16(body);
        if (x * 64 >= width || y * 64 >= height || type < 0xccc5 || type > 0xccc7) {
            throw Zgfx.invalid();
        }
        int key = tileKey(x, y);
        boolean upgrade = type == 0xccc7;
        int tileFlags = upgrade ? 0 : u8(body);
        boolean difference = (tileFlags & 1) != 0;
        int quality = type == 0xccc5 ? 255 : u8(body);
        if (quality != 255 && quality >= refinements.length) {
            throw Zgfx.invalid();
        }
        int[][] refinementsForTile = quality == 255 ? FULL : refinements[quality];
        int[][] shifts = new int[3][10];
        for (int component = 0; component < 3; component++) {
            if (indexes[component] >= base.length) {
                throw Zgfx.invalid();
            }
            for (int band = 0; band < 10; band++) {
                shifts[component][band] = base[indexes[component]][band] + refinementsForTile[component][band] - 1;
                if (shifts[component][band] > 22) {
                    throw Zgfx.invalid();
                }
            }
        }
        Tile tile = tiles.get(key);
        if (tile == null) {
            if (upgrade || tiles.size() >= 4096) {
                throw Zgfx.invalid();
            }
            tile = new Tile();
            tiles.put(key, tile);
        } else if ((upgrade || difference) && tile.extrapolated != extrapolated) {
            throw Zgfx.invalid();
        }
        int[] bands = extrapolated ? EXTRAPOLATED : REGULAR;
        var prior = passes.get(key);
        byte[][] signs;
        if (upgrade) {
            if (prior == null) {
                throw Zgfx.invalid();
            }
            signs = prior.signs;
            int[] lengths = {u16(body), u16(body), u16(body), u16(body), u16(body), u16(body)};
            for (int component = 0; component < 3; component++) {
                upgrade(tile.values[component], signs[component], bands, prior.shifts[component], shifts[component],
                        new Srl(take(body, lengths[component * 2])), new Bits(take(body, lengths[component * 2 + 1])));
            }
        } else {
            signs = new byte[3][COEFFICIENTS];
            int[] lengths = {u16(body), u16(body), u16(body)};
            int tail = u16(body);
            for (int component = 0; component < 3; component++) {
                first(tile.values[component], signs[component], bands, shifts[component],
                        take(body, lengths[component]), difference);
            }
            take(body, tail); // Optional tail data has no effect on decoding.
        }
        tile.extrapolated = extrapolated;
        passes.put(key, new Pass(signs, shifts));
        short[][] samples = new short[3][];
        for (int i = 0; i < 3; i++) {
            samples[i] = tile.values[i].clone();
            inverse(samples[i], extrapolated);
        }
        for (int i = 0; i < COEFFICIENTS; i++) {
            long luma = (samples[0][i] + 4096L) << 16;
            int cb = samples[1][i];
            int cr = samples[2][i];
            int red = channel(luma + cr * 91947L);
            int green = channel(luma - cb * 22544L - cr * 46819L);
            int blue = channel(luma + cb * 115998L);
            tile.pixels[i] = 0xff000000 | red << 16 | green << 8 | blue;
        }
    }

    /**
     * Packs tile coordinates into a key for the tile cache.
     * @param x tile column
     * @param y tile row
     * @return packed coordinates
     */
    private static int tileKey(int x, int y) {
        return y << 16 | x;
    }

    /**
     * Converts a fixed-point channel value to a clipped eight-bit sample.
     * @param fixed 11.21 fixed-point color component
     * @return clipped RGB sample
     */
    private static int channel(long fixed) {
        return Math.clamp(fixed >> 21, 0, 255);
    }

    /**
     * Reads and validates the quantization settings for the progressive bands.
     * @param data packed quantizers
     * @param min minimum permitted factor
     * @param max maximum permitted factor
     * @return factors in coefficient order
     * @throws RdpFailure for an out-of-range factor
     */
    private static int[] quant(ByteBuffer data, int min, int max) throws RdpFailure {
        int[] wire = new int[10];
        for (int i = 0; i < 10; i += 2) {
            int value = u8(data);
            wire[i] = value & 15;
            wire[i + 1] = value >>> 4;
        }
        int[] quant = new int[10];
        for (int i = 0; i < 10; i++) {
            quant[i] = wire[QUANT_ORDER[i]];
            if (quant[i] < min || quant[i] > max) {
                throw Zgfx.invalid();
            }
        }
        return quant;
    }

    /**
     * Decodes the first pass of a progressive transform component.
     * @param state coefficient state for this component
     * @param signs coefficient signs for subsequent refinement
     * @param bands sizes of the ten subbands
     * @param shifts coefficient dequantization shifts
     * @param input RLGR1 bytes
     * @param difference whether to add to previous coefficients
     * @throws RdpFailure for invalid coefficients
     */
    private static void first(short[] state, byte[] signs, int[] bands, int[] shifts, ByteBuffer input,
                              boolean difference) throws RdpFailure {
        short[] coefficients = new short[COEFFICIENTS];
        rlgr(new Bits(input), coefficients);
        int offset = 0;
        for (int band = 0; band < bands.length; band++) {
            int prediction = 0;
            for (int i = 0; i < bands[band]; i++, offset++) {
                int value = coefficients[offset];
                if (band == 9) {
                    prediction = (short) (prediction + value);
                    value = prediction;
                } else {
                    signs[offset] = (byte) Integer.signum(value);
                }
                long decoded = (long) value << shifts[band];
                state[offset] = (short) (decoded + (difference ? state[offset] : 0));
            }
        }
    }

    /**
     * Refines transform coefficients from the sparse and raw refinement streams.
     * @param values coefficient state for this component
     * @param signs coefficient signs of the current context
     * @param bands sizes of the ten subbands
     * @param previousShifts current coefficient dequantization shifts
     * @param shifts new coefficient dequantization shifts
     * @param sparse sign and magnitude stream for previously zero coefficients
     * @param raw data stream for known nonzero and LL3 coefficients
     * @throws RdpFailure if refinement or its stream is invalid
     */
    private static void upgrade(short[] values, byte[] signs, int[] bands, int[] previousShifts, int[] shifts,
                                Srl sparse, Bits raw)
            throws RdpFailure {
        int offset = 0;
        for (int band = 0; band < bands.length; band++) {
            int count = previousShifts[band] - shifts[band];
            if (count < 0 || count > 15) {
                throw Zgfx.invalid();
            }
            if (count == 0) {
                offset += bands[band];
                continue;
            }
            for (int i = 0; i < bands[band]; i++, offset++) {
                int value;
                if (band == 9) {
                    value = raw.read(count);
                } else if (signs[offset] != 0) {
                    value = signs[offset] * raw.read(count);
                } else {
                    value = sparse.read(count);
                    signs[offset] = (byte) Integer.signum(value);
                }
                values[offset] += (short) (value << shifts[band]);
            }
        }
        if (raw.remaining() > 7 || sparse.bits.remaining() > 15) {
            throw Zgfx.invalid();
        }
    }

    /**
     * Expands the run-length Golomb-Rice stream into transform coefficients.
     * @param bits RLGR1 component bits
     * @param coefficients fixed-size component output
     * @throws RdpFailure for an invalid code or run
     */
    private static void rlgr(Bits bits, short[] coefficients) throws RdpFailure {
        int runParameter = 8;
        int riceParameter = 8;
        int offset = 0;
        while (offset < coefficients.length && bits.remaining() > 0) {
            boolean runMode = runParameter >= 8;
            int sign = 0;
            if (runMode) {
                int run = 0;
                while (bits.remaining() > 0 && bits.read(1) == 0) {
                    run += 1 << (runParameter >>> 3);
                    runParameter = Math.min(80, runParameter + 4);
                }
                if (bits.remaining() < (runParameter >>> 3)) {
                    // Windows can end the component with padding in an unfinished zero run.
                    return;
                }
                run += bits.read(runParameter >>> 3);
                if (run > coefficients.length - offset) {
                    throw Zgfx.invalid();
                }
                offset += run;
                if (offset == coefficients.length) {
                    return;
                }
                sign = bits.read(1);
            }
            int quotient = 0;
            while (bits.read(1) != 0) {
                if (++quotient > 65535) {
                    throw Zgfx.invalid();
                }
            }
            int k = riceParameter >>> 3;
            int code = (quotient << k) | bits.read(k);
            if (code > 65535) {
                throw Zgfx.invalid();
            }
            riceParameter = Math.clamp(riceParameter + (quotient == 0 ? -2 : quotient == 1 ? 0 : quotient), 0, 80);
            if (runMode) {
                if (code >= 32768 || (sign == 0 && code == 32767)) {
                    throw Zgfx.invalid();
                }
                coefficients[offset++] = (short) (sign == 0 ? code + 1 : -code - 1);
                runParameter = Math.max(0, runParameter - 6);
            } else {
                coefficients[offset++] = (short) ((code & 1) == 0 ? code / 2 : -(code + 1) / 2);
                runParameter = Math.clamp(runParameter + (code == 0 ? 3 : -3), 0, 80);
            }
        }
    }

    /**
     * Applies the inverse wavelet transform to a component's samples.
     * @param samples coefficient buffer overwritten with spatial samples
     * @param extrapolated whether the band dimensions use Reduce-Extrapolate
     */
    private static void inverse(short[] samples, boolean extrapolated) {
        short[] temp = new short[COEFFICIENTS];
        int[] offsets = extrapolated ? new int[] {0, 3007, 3807} : new int[] {0, 3072, 3840};
        for (int level = 3; level >= 1; level--) {
            int low = (64 >> level) + (extrapolated ? 1 : 0);
            int high = (64 >> level) - (extrapolated && level == 1 ? 1 : 0);
            int width = low + high;
            int hl = offsets[level - 1];
            int lh = hl + low * high;
            int hh = lh + low * high;
            int ll = hh + high * high;
            for (int row = 0; row < low; row++) {
                lift(samples, ll + row * low, hl + row * high, 1, low, high, temp, row * width, 1,
                        extrapolated);
            }
            for (int row = 0; row < high; row++) {
                lift(samples, lh + row * low, hh + row * high, 1, low, high, temp, (row + low) * width, 1,
                        extrapolated);
            }
            for (int x = 0; x < width; x++) {
                lift(temp, x, low * width + x, width, low, high, samples, hl + x, width, extrapolated);
            }
        }
    }

    /**
     * Inverts one horizontal or vertical wavelet step with mirrored boundaries.
     * @param source coefficient storage
     * @param lowStart first low-frequency value
     * @param highStart first high-frequency value
     * @param stride source stride
     * @param low number of low-frequency values
     * @param high number of high-frequency values
     * @param target sample storage
     * @param start first output position
     * @param step output stride
     * @param extrapolated whether to use the extrapolated boundary and rounding
     */
    private static void lift(short[] source, int lowStart, int highStart, int stride, int low, int high,
                             short[] target, int start, int step, boolean extrapolated) {
        int previousHigh = source[highStart];
        int previousEven = clamp16(source[lowStart] - previousHigh);
        for (int i = 0; i < high - 1; i++) {
            int nextHigh = source[highStart + (i + 1) * stride];
            int sum = previousHigh + nextHigh;
            int even = clamp16(source[lowStart + (i + 1) * stride] - (extrapolated ? sum / 2 : (sum + 1) >> 1));
            target[start] = (short) previousEven;
            int adjacent = previousEven + even;
            target[start + step] = (short) clamp16(2 * previousHigh + (extrapolated ? adjacent / 2 : adjacent >> 1));
            start += 2 * step;
            previousEven = even;
            previousHigh = nextHigh;
        }
        target[start] = (short) previousEven;
        if (low == high) {
            target[start + step] = (short) clamp16(previousEven + 2 * previousHigh);
        } else {
            int nextLow = source[lowStart + high * stride];
            int even = clamp16(nextLow - (low == high + 1 ? previousHigh : previousHigh / 2));
            target[start + step] = (short) clamp16((previousEven + even) / 2 + 2 * previousHigh);
            target[start + 2 * step] = (short) even;
            if (low == high + 2) {
                target[start + 3 * step] = (short) ((even + source[lowStart + (high + 1) * stride]) / 2);
            }
        }
    }

    /**
     * Clips an intermediate transform value to the signed 16-bit range.
     * @param value interpolated coefficient
     * @return saturated signed 16-bit value
     */
    private static int clamp16(int value) {
        return Math.clamp(value, Short.MIN_VALUE, Short.MAX_VALUE);
    }

    /**
     * Refinement history for one tile in one codec context.
     * @param signs sign of each non-LL coefficient
     * @param shifts current quantization shifts per component and band
     */
    private record Pass(byte[][] signs, int[][] shifts) {}

    /** Persistent difference coefficients and display pixels for one surface tile. */
    private static final class Tile {

        /** Creates an empty progressive tile for decoding. */
        private Tile() {
        }

        /** Persistent coefficients. */
        final short[][] values = new short[3][COEFFICIENTS];
        /** Most recent spatial pixels. */
        final int[] pixels = new int[COEFFICIENTS];
        /** Transform used by the initial tile. */
        boolean extrapolated;
    }

    /** MSB-first cursor over one component's entropy stream. */
    private static final class Bits {
        /** Original bytes. */
        private final ByteBuffer data;
        /** Number of bits already read. */
        private int position;

        /**
         * Creates a bit reader for the progressive payload.
         * @param data bounded component bytes
         */
        Bits(ByteBuffer data) {
            this.data = data;
        }

        /**
         * Reports how many bits remain unread.
         * @return unconsumed bit count
         */
        int remaining() {
            return data.remaining() * 8 - position;
        }

        /**
         * Consumes a fixed number of bits from the progressive payload.
         * @param count bits to read
         * @return unsigned value
         * @throws RdpFailure for truncated input
         */
        int read(int count) throws RdpFailure {
            if (count > remaining()) {
                throw Zgfx.invalid();
            }
            int value = 0;
            for (int i = 0; i < count; i++, position++) {
                value = (value << 1) | ((data.get(position / 8) >>> (7 - position % 8)) & 1);
            }
            return value;
        }
    }

    /** Stateful simplified run-length decoder for zero and novel signed coefficients. */
    private static final class Srl {
        /** Encoded zero runs and magnitudes. */
        private final Bits bits;
        /** Adaptive run parameter. */
        private int parameter = 8;
        /** Number of zeros left in the current run. */
        private int zeros;
        /** Whether a magnitude follows the current run. */
        private boolean magnitude;

        /**
         * Initializes the sparse refinement stream reader.
         * @param data SRL bytes
         */
        Srl(ByteBuffer data) {
            bits = new Bits(data);
        }

        /**
         * Reads a signed sparse refinement symbol.
         * @param count refinement bits for the current subband
         * @return next signed coefficient refinement
         * @throws RdpFailure for truncated input
         */
        int read(int count) throws RdpFailure {
            if (zeros > 0) {
                zeros--;
                return 0;
            }
            if (!magnitude) {
                int k = parameter / 8;
                if (bits.read(1) == 0) {
                    zeros = (1 << k) - 1;
                    parameter = Math.min(80, parameter + 4);
                    return 0;
                }
                magnitude = true;
                zeros = bits.read(k);
                if (zeros > 0) {
                    zeros--;
                    return 0;
                }
            }
            magnitude = false;
            parameter = Math.max(0, parameter - 6);
            int sign = bits.read(1);
            int value = 1;
            int max = (1 << count) - 1;
            while (value < max && bits.read(1) == 0) {
                value++;
            }
            return sign == 0 ? value : -value;
        }
    }
}
