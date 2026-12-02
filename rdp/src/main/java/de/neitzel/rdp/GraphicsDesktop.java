package de.neitzel.rdp;

import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.OptionalLong;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Reader-owned single-output surfaces, bitmap cache and logical frame presentation. */
final class GraphicsDesktop implements GraphicsChannel.CommandHandler {
    /** Graphics updates and frame presentation diagnostics. */
    private static final Logger log = LoggerFactory.getLogger(GraphicsDesktop.class);

    /** Capacity advertised by the small-cache profile, measured in 32-bit pixels. */
    private static final int CACHE_PIXELS = 16 * 1024 * 1024 / Integer.BYTES;
    /** Maximum combined area of live surfaces. */
    private static final int SURFACE_PIXELS = BitmapDecoder.MAX_PIXELS * 2;
    /** Opaque black used when no surface covers a pixel. */
    private static final int BLACK = 0xff000000;
    /** Graphics geometry changes are applied before their pixel events. */
    private final Consumer<RdpEvent.Desktop> geometry;
    /** Publishes immutable dirty rectangles in frame order. */
    private final Consumer<RdpEvent.Pixels> pixels;
    /** Optional decoder factory. Surfaces open decoders only when AVC data arrives. */
    private final Avc420Decoder.Factory decoder;
    /** Highest H.264 variant allowed by the confirmed graphics capabilities. */
    private GraphicsChannel.Avc avc = GraphicsChannel.Avc.NONE;
    /** Surfaces indexed by wire ID. */
    private final Map<Integer, Surface> surfaces = new HashMap<>();
    /** Output mappings in paint order. */
    private final Map<Integer, Mapping> mappings = new LinkedHashMap<>();
    /** Session bitmap cache. */
    private final Map<Integer, Bitmap> cache = new HashMap<>();
    /** Stateful ClearCodec caches and sequence for this graphics connection. */
    private final ClearCodec clear = new ClearCodec();
    /** Area of current surface allocations. */
    private int surfacePixels;
    /** Area of current cache allocations. */
    private int cachePixels;
    /** Desktop output dimensions after reset. */
    private RdpEvent.Desktop size;
    /** Bounding rectangle of changes for the next presentation. */
    private Rect dirty;
    /** Start Frame ID, if a frame is open. */
    private Integer frame;
    /** Number of complete frames received on the current graphics channel. */
    private int frames;

    /**
     * Creates a desktop renderer for the baseline graphics codecs.
     * @param geometry recipient of graphics geometry changes
     * @param pixels recipient of decoded patches
     */
    GraphicsDesktop(Consumer<RdpEvent.Desktop> geometry, Consumer<RdpEvent.Pixels> pixels) {
        this(geometry, pixels, null);
    }

    /**
     * Creates a desktop renderer that can also open decoders for AVC surfaces.
     * @param geometry recipient of graphics geometry changes
     * @param pixels recipient of decoded patches
     * @param decoder factory for the optional H.264 path
     */
    GraphicsDesktop(Consumer<RdpEvent.Desktop> geometry, Consumer<RdpEvent.Pixels> pixels,
                    Avc420Decoder.Factory decoder) {
        this.geometry = geometry;
        this.pixels = pixels;
        this.decoder = decoder;
    }

    /** {@inheritDoc} */
    @Override
    public void avc(GraphicsChannel.Avc selected) {
        avc = selected;
    }

    /** {@inheritDoc} */
    @Override
    public void receive(GraphicsChannel.Command command, ByteBuffer body, GraphicsChannel.Output output)
            throws IOException {
        try {
            switch (command) {
                case RESET_GRAPHICS -> reset(body);
                case START_FRAME -> startFrame(body);
                case END_FRAME -> endFrame(body, output);
                case CREATE_SURFACE -> create(body);
                case DELETE_SURFACE -> delete(body);
                case MAP_SURFACE_TO_OUTPUT -> map(body);
                case SOLID_FILL -> fill(body);
                case SURFACE_TO_SURFACE -> copy(body);
                case SURFACE_TO_CACHE -> store(body);
                case CACHE_TO_SURFACE -> load(body);
                case EVICT_CACHE_ENTRY -> evict(body);
                case WIRE_TO_SURFACE_1 -> bitmap(body);
                case WIRE_TO_SURFACE_2 -> progressive(body);
                case DELETE_ENCODING_CONTEXT -> surface(u16(body)).progressive.discard(body.getInt());
                default -> throw Zgfx.invalid();
            }
            end(body);
        } catch (BufferUnderflowException failure) {
            throw Zgfx.invalid();
        }
    }

    /** {@inheritDoc} */
    @Override
    public void closed() {
        mappings.clear();
        surfaces.values().forEach(Surface::close);
        surfaces.clear();
        cache.clear();
        clear.reset();
        dirty = null;
        size = null;
        frame = null;
        frames = 0;
        surfacePixels = 0;
        cachePixels = 0;
        avc = GraphicsChannel.Avc.NONE;
    }

    /**
     * Applies the new desktop size reported by a graphics reset.
     * @param body graphics reset with padded monitor definitions
     * @throws RdpFailure if the reset framing, monitor count, dimensions, or frame state is invalid
     */
    private void reset(ByteBuffer body) throws RdpFailure {
        if (body.remaining() != 332 || frame != null) {
            throw Zgfx.invalid();
        }
        int width = body.getInt();
        int height = body.getInt();
        int monitorCount = body.getInt();
        if (monitorCount < 1 || monitorCount > 16) {
            throw Zgfx.invalid();
        }
        area(width, height);
        body.position(body.limit());
        size = new RdpEvent.Desktop(width, height);
        geometry.accept(size);
        dirty = bounds();
    }

    /**
     * Records the start of a graphics frame.
     * @param body Start Frame payload
     * @throws RdpFailure if a frame is already active or the desktop has no size
     */
    private void startFrame(ByteBuffer body) throws RdpFailure {
        body.getInt(); // Server timestamp.
        if (frame != null || size == null) {
            throw Zgfx.invalid();
        }
        frame = body.getInt();
    }

    /**
     * Composites the completed frame and acknowledges only after publication.
     * @param body End Frame payload
     * @param output graphics reply writer
     * @throws IOException if the framing or transport fails
     */
    private void endFrame(ByteBuffer body, GraphicsChannel.Output output) throws IOException {
        int id = body.getInt();
        end(body);
        if (frame == null || frame != id) {
            throw Zgfx.invalid();
        }
        if (dirty != null) {
            compose(dirty);
            dirty = null;
        }
        frame = null;
        log.trace("RDP graphics: acknowledging frame {}", Integer.toUnsignedLong(id));
        output.send(0x000d, ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(0).putInt(id).putInt(++frames).flip());
    }

    /**
     * Composites the mapped surfaces over the dirty desktop region.
     * @param target dirty rectangle in desktop coordinates
     */
    private void compose(Rect target) {
        int[] patch = new int[target.width() * target.height()];
        Arrays.fill(patch, BLACK);
        for (var entry : mappings.entrySet()) {
            var surface = surfaces.get(entry.getKey());
            var mapping = entry.getValue();
            var overlap = target.intersect(surface.bounds().offset(mapping.x, mapping.y));
            for (int y = overlap.top; y < overlap.bottom; y++) {
                int source = (y - mapping.y) * surface.width + overlap.left - mapping.x;
                int dest = (y - target.top) * target.width() + overlap.left - target.left;
                for (int x = 0; x < overlap.width(); x++) {
                    int color = surface.data[source + x];
                    patch[dest + x] = blend(color, patch[dest + x]);
                }
            }
        }
        pixels.accept(new RdpEvent.Pixels(target.left, target.top, target.width(), target.height(), patch));
    }

    /**
     * Composites an ARGB source over an opaque desktop pixel.
     * @param source surface pixel
     * @param background desktop pixel
     * @return opaque composited color
     */
    private static int blend(int source, int background) {
        int alpha = source >>> 24;
        if (alpha == 255) {
            return source;
        }
        if (alpha == 0) {
            return background;
        }
        int rb = ((source & 0x00ff00ff) * alpha + (background & 0x00ff00ff) * (256 - alpha)) >>> 8;
        int g = ((source & 0xff00) * alpha + (background & 0xff00) * (256 - alpha)) >>> 8;
        return BLACK | (rb & 0x00ff00ff) | (g & 0xff00);
    }

    /**
     * Allocates an offscreen surface within the negotiated pixel budget.
     * @param body surface ID, dimensions and format
     * @throws RdpFailure if the dimensions or format are invalid, the ID is in use, or the pixel budget is exceeded
     */
    private void create(ByteBuffer body) throws RdpFailure {
        int id = u16(body);
        int width = u16(body);
        int height = u16(body);
        boolean alpha = format(body);
        int area = area(width, height);
        if (surfaces.containsKey(id) || area > SURFACE_PIXELS - surfacePixels) {
            throw Zgfx.invalid();
        }
        surfaces.put(id, new Surface(width, height, alpha));
        surfacePixels += area;
    }

    /**
     * Removes the designated surface and releases its decoder state.
     * @param body deleted surface ID
     * @throws RdpFailure if the specified surface does not exist
     */
    private void delete(ByteBuffer body) throws RdpFailure {
        int id = u16(body);
        var surface = surface(id);
        mark(id, surface.bounds());
        surfaces.remove(id);
        mappings.remove(id);
        surfacePixels -= surface.data.length;
        surface.close();
    }

    /**
     * Moves a surface's output mapping and marks its old and new regions for redraw.
     * @param body surface to output mapping
     * @throws RdpFailure if the surface does not exist or the output mapping is out of bounds
     */
    private void map(ByteBuffer body) throws RdpFailure {
        int id = u16(body);
        var surface = surface(id);
        body.getShort(); // Reserved.
        int x = body.getInt();
        int y = body.getInt();
        if (size == null || x < -32766 || x > 32766 || y < -32766 || y > 32766) {
            throw Zgfx.invalid();
        }
        mark(id, surface.bounds());
        mappings.remove(id);
        mappings.put(id, new Mapping(x, y));
        mark(id, surface.bounds());
    }

    /**
     * Fills the specified rectangles with the wire color, clipped to the surface.
     * @param body color and fill rectangles
     * @throws RdpFailure if the destination surface does not exist
     */
    private void fill(ByteBuffer body) throws RdpFailure {
        int id = u16(body);
        var surface = surface(id);
        int color = body.getInt();
        if (!surface.alpha) {
            color |= BLACK;
        }
        int count = u16(body);
        for (int i = 0; i < count; i++) {
            var rect = rect(body).intersect(surface.bounds());
            if (rect.empty()) {
                continue;
            }
            for (int y = rect.top; y < rect.bottom; y++) {
                Arrays.fill(surface.data, y * surface.width + rect.left, y * surface.width + rect.right, color);
            }
            mark(id, rect);
        }
    }

    /**
     * Copies a surface rectangle to one or more points on the destination surface.
     * @param body source rectangle and destination points
     * @throws RdpFailure if either surface is unknown or the source rectangle is invalid
     */
    private void copy(ByteBuffer body) throws RdpFailure {
        var source = surface(u16(body));
        int destination = u16(body);
        bitmapToPoints(destination, capture(source, rect(body)), body);
    }

    /**
     * Saves a snapshot of a surface rectangle in the bitmap cache.
     * @param body surface source rectangle and cache slot
     * @throws RdpFailure if the source is invalid or the snapshot exceeds the cache pixel budget
     */
    private void store(ByteBuffer body) throws RdpFailure {
        var source = surface(u16(body));
        body.getLong(); // Cache key for persistent imports.
        int slot = u16(body);
        var rect = rect(body);
        var prior = cache.get(slot);
        int used = cachePixels - (prior == null ? 0 : prior.data.length);
        if (area(rect.width(), rect.height()) > CACHE_PIXELS - used) {
            throw Zgfx.invalid();
        }
        var bitmap = capture(source, rect);
        cache.put(slot, bitmap);
        cachePixels = used + bitmap.data.length;
    }

    /**
     * Draws a cached bitmap at the specified points on a destination surface.
     * @param body cache slot followed by destination surface and points
     * @throws RdpFailure if the cache slot or destination surface does not exist
     */
    private void load(ByteBuffer body) throws RdpFailure {
        var bitmap = cache.get(u16(body));
        if (bitmap == null) {
            throw Zgfx.invalid();
        }
        bitmapToPoints(u16(body), bitmap, body);
    }

    /**
     * Removes the cached bitmap and releases its accounted pixel budget.
     * @param body bitmap cache slot to discard
     */
    private void evict(ByteBuffer body) {
        var prior = cache.remove(u16(body));
        if (prior != null) {
            cachePixels -= prior.data.length;
        }
    }

    /**
     * Pastes a snapshot into each destination using clipped surface coordinates.
     * @param id destination surface ID
     * @param bitmap source snapshot
     * @param body point count and points
     * @throws RdpFailure when the destination does not exist
     */
    private void bitmapToPoints(int id, Bitmap bitmap, ByteBuffer body) throws RdpFailure {
        var surface = surface(id);
        int count = u16(body);
        for (int i = 0; i < count; i++) {
            int x = u16(body);
            int y = u16(body);
            var rect = new Rect(x, y, x + bitmap.width, y + bitmap.height).intersect(surface.bounds());
            if (rect.empty()) {
                continue;
            }
            for (int row = 0; row < rect.height(); row++) {
                int dest = (rect.top + row) * surface.width + rect.left;
                System.arraycopy(bitmap.data, row * bitmap.width, surface.data, dest, rect.width());
                if (!surface.alpha) {
                    for (int col = 0; col < rect.width(); col++) {
                        surface.data[dest + col] |= BLACK;
                    }
                }
            }
            mark(id, rect);
        }
    }

    /**
     * Decodes a rectangular bitmap command and applies it to its surface.
     * @param body rectangular wire bitmap and codec metadata
     * @throws RdpFailure if the bitmap is malformed, out of bounds, or uses an unnegotiated codec
     */
    private void bitmap(ByteBuffer body) throws RdpFailure {
        int id = u16(body);
        var surface = surface(id);
        int codec = u16(body);
        boolean alpha = format(body);
        var rect = rect(body);
        var data = take(body, body.getInt());
        log.trace("RDP graphics: surface {} bitmap codec {}", id, codec);
        var required = switch (codec) {
            case 11 -> GraphicsChannel.Avc.AVC420;
            case 14 -> GraphicsChannel.Avc.AVC444;
            case 15 -> GraphicsChannel.Avc.AVC444_V2;
            default -> GraphicsChannel.Avc.NONE;
        };
        if (required != GraphicsChannel.Avc.NONE) {
            avcBitmap(id, surface, required, data);
            return;
        }
        if (!surface.bounds().contains(rect)) {
            throw Zgfx.invalid();
        }
        int count = area(rect.width(), rect.height());
        int[] patch = switch (codec) {
            case 0 -> raw(data, count, alpha);
            case 8 -> clear.decode(data, rect.width(), rect.height());
            case 10 -> PlanarBitmap.decode(data, rect.width(), rect.height(), alpha);
            case 12 -> alpha(data, capture(surface, rect).data);
            default -> throw Zgfx.invalid();
        };
        end(data);
        for (int y = 0; y < rect.height(); y++) {
            int destination = (rect.top + y) * surface.width + rect.left;
            System.arraycopy(patch, y * rect.width(), surface.data, destination, rect.width());
            if (!surface.alpha) {
                for (int x = 0; x < rect.width(); x++) {
                    surface.data[destination + x] |= BLACK;
                }
            }
        }
        mark(id, rect);
    }

    /**
     * Receives AVC updates in surface coordinates from the bitmap's region mask.
     * @param id destination surface ID
     * @param surface destination pixels and H.264 state
     * @param required H.264 variant used by the wire bitmap
     * @param data AVC bitmap stream
     * @throws RdpFailure for an unexpected codec or invalid stream
     */
    private void avcBitmap(int id, Surface surface, GraphicsChannel.Avc required, ByteBuffer data) throws RdpFailure {
        if (!avc.includes(required) || decoder == null || frame == null) {
            throw Zgfx.invalid();
        }
        if (surface.avc420 == null) {
            surface.avc420 = decoder.open();
        }
        try {
            Consumer<Rect> changed = region -> mark(id, region);
            if (required == GraphicsChannel.Avc.AVC420) {
                Avc420Bitmap.apply(data, surface.avc420, surface.width, surface.height, surface.data, changed);
            } else {
                if (surface.avc444 == null) {
                    surface.avc444 = new Avc444Bitmap(surface.bounds());
                }
                surface.avc444.apply(data, surface.avc420, required == GraphicsChannel.Avc.AVC444_V2,
                        surface.data, changed);
            }
        } catch (RdpFailure failure) {
            throw failure;
        } catch (IOException failure) {
            throw new RdpFailure(RdpEvent.Reason.PROTOCOL, OptionalLong.empty(), failure);
        }
    }

    /**
     * Applies a RemoteFX Progressive update to its surface and records damage.
     * @param body progressive update and context ID
     * @throws RdpFailure if the surface or progressive bitmap payload is invalid
     */
    private void progressive(ByteBuffer body) throws RdpFailure {
        int id = u16(body);
        var surface = surface(id);
        int codec = u16(body);
        int context = body.getInt();
        format(body);
        if (codec != 9) {
            throw Zgfx.invalid();
        }
        var data = take(body, body.getInt());
        surface.progressive.decode(context, data, surface.width, surface.height, surface.data,
                region -> mark(id, region));
    }

    /**
     * Records damage within the desktop output.
     * @param id changed surface
     * @param rect rectangle in surface coordinates
     */
    private void mark(int id, Rect rect) {
        var map = mappings.get(id);
        if (map != null && size != null && !rect.empty()) {
            var clipped = rect.offset(map.x, map.y).intersect(bounds());
            if (!clipped.empty()) {
                dirty = dirty == null ? clipped : dirty.union(clipped);
            }
        }
    }

    /**
     * Returns the current desktop bounds relative to the origin.
     * @return current output bounds
     */
    private Rect bounds() {
        return new Rect(0, 0, size.width(), size.height());
    }

    /**
     * Looks up a surface by its server-assigned identifier.
     * @param id wire surface ID
     * @return an existing surface
     * @throws RdpFailure if the surface does not exist
     */
    private Surface surface(int id) throws RdpFailure {
        var surface = surfaces.get(id);
        if (surface == null) {
            throw Zgfx.invalid();
        }
        return surface;
    }

    /**
     * Snapshots a surface region before an overlap-safe copy.
     * @param surface source bitmap
     * @param rect required source bounds
     * @return independent pixels for an overlap-safe copy
     * @throws RdpFailure if the source is out of bounds
     */
    private static Bitmap capture(Surface surface, Rect rect) throws RdpFailure {
        if (!surface.bounds().contains(rect)) {
            throw Zgfx.invalid();
        }
        int[] data = new int[area(rect.width(), rect.height())];
        for (int y = 0; y < rect.height(); y++) {
            System.arraycopy(surface.data, (rect.top + y) * surface.width + rect.left, data,
                    y * rect.width(), rect.width());
        }
        return new Bitmap(rect.width(), rect.height(), data);
    }

    /**
     * Reads raw 32-bit wire pixels and forces opacity when alpha is unavailable.
     * @param data top-down little-endian pixels
     * @param count expected number of pixels
     * @param alpha whether to preserve the alpha byte
     * @return decoded pixels
     * @throws RdpFailure if the pixel count is inconsistent
     */
    private static int[] raw(ByteBuffer data, int count, boolean alpha) throws RdpFailure {
        if (data.remaining() != count * 4) {
            throw Zgfx.invalid();
        }
        var pixels = new int[count];
        for (int i = 0; i < count; i++) {
            pixels[i] = data.getInt() | (alpha ? 0 : BLACK);
        }
        return pixels;
    }

    /**
     * Applies an encoded alpha plane to the supplied surface pixels.
     * @param data AlphaCodec stream
     * @param pixels existing source colors
     * @return source colors with decoded alpha
     * @throws RdpFailure if the alpha stream is invalid
     */
    private static int[] alpha(ByteBuffer data, int[] pixels) throws RdpFailure {
        if (u16(data) != 0x414c) {
            throw Zgfx.invalid();
        }
        boolean rle = u16(data) != 0;
        int i = 0;
        while (i < pixels.length) {
            int value = u8(data) << 24;
            int count = rle ? runLength(data) : 1;
            if (count < 1 || count > pixels.length - i) {
                throw Zgfx.invalid();
            }
            for (int end = i + count; i < end; i++) {
                pixels[i] = (pixels[i] & 0xffffff) | value;
            }
        }
        return pixels;
    }

    /**
     * Reads a run length from the graphics stream's variable-width encoding.
     * @param data run-length fields
     * @return decoded count
     */
    static int runLength(ByteBuffer data) {
        int count = u8(data);
        if (count == 255) {
            count = u16(data);
            if (count == 65535) {
                count = data.getInt();
            }
        }
        return count;
    }

    /**
     * Decodes the graphics pixel format and reports whether it supplies alpha.
     * @param data pixel format field
     * @return whether the format supplies alpha
     * @throws RdpFailure for an unknown format
     */
    private static boolean format(ByteBuffer data) throws RdpFailure {
        return switch (u8(data)) {
            case 0x20 -> false;
            case 0x21 -> true;
            default -> throw Zgfx.invalid();
        };
    }

    /**
     * Reads a graphics rectangle from its four wire coordinates.
     * @param data rectangle endpoints
     * @return wire rectangle, with exclusive right and bottom
     */
    private static Rect rect(ByteBuffer data) {
        return new Rect(u16(data), u16(data), u16(data), u16(data));
    }

    /**
     * Validates the bitmap dimensions and computes the number of pixels.
     * @param width bitmap width
     * @param height bitmap height
     * @return area within the local bitmap limit
     * @throws RdpFailure for unsupported dimensions
     */
    static int area(int width, int height) throws RdpFailure {
        if (width < 1 || height < 1 || width > 32766 || height > 32766
                || (long) width * height > BitmapDecoder.MAX_PIXELS) {
            throw Zgfx.invalid();
        }
        return width * height;
    }

    /**
     * Takes a bounded view of the next bytes and advances the input.
     * @param data little-endian input
     * @param count requested bytes
     * @return bounded slice, advancing the parent
     * @throws RdpFailure for an invalid length
     */
    static ByteBuffer take(ByteBuffer data, int count) throws RdpFailure {
        if (count < 0 || count > data.remaining()) {
            throw Zgfx.invalid();
        }
        var part = data.slice(data.position(), count).order(ByteOrder.LITTLE_ENDIAN);
        data.position(data.position() + count);
        return part;
    }

    /**
     * Verifies that the command payload was consumed completely.
     * @param data consumed input
     * @throws RdpFailure when bytes remain
     */
    static void end(ByteBuffer data) throws RdpFailure {
        if (data.hasRemaining()) {
            throw Zgfx.invalid();
        }
    }

    /**
     * Reads an unsigned byte from the graphics payload.
     * @param data source
     * @return unsigned octet
     */
    static int u8(ByteBuffer data) {
        return Byte.toUnsignedInt(data.get());
    }

    /**
     * Reads an unsigned 16-bit value from the graphics payload.
     * @param data source
     * @return unsigned short
     */
    static int u16(ByteBuffer data) {
        return Short.toUnsignedInt(data.getShort());
    }

    /**
     * Describes pixel bounds with exclusive right and bottom edges.
     * @param left left edge
     * @param top top edge
     * @param right exclusive right edge
     * @param bottom exclusive bottom edge
     */
    record Rect(int left, int top, int right, int bottom) {
        /**
         * Computes the number of pixel columns, clamping an inverted span to zero.
         * @return rectangle width
         */
        int width() { return Math.max(0, right - left); }
        /**
         * Computes the number of pixel rows, clamping an inverted span to zero.
         * @return rectangle height
         */
        int height() { return Math.max(0, bottom - top); }
        /**
         * Checks for zero or inverted width or height.
         * @return whether no pixels are enclosed
         */
        boolean empty() { return left >= right || top >= bottom; }
        /**
         * Tests whether the given nonempty rectangle lies entirely within these bounds.
         * @param rect candidate
         * @return whether this rectangle contains the non-empty candidate
         */
        boolean contains(Rect rect) {
            return !rect.empty() && left <= rect.left && top <= rect.top && right >= rect.right && bottom >= rect.bottom;
        }
        /**
         * Clips a rectangle to the supplied bounds.
         * @param rect clipping region
         * @return intersection, possibly empty
         */
        Rect intersect(Rect rect) {
            return new Rect(Math.max(left, rect.left), Math.max(top, rect.top),
                    Math.min(right, rect.right), Math.min(bottom, rect.bottom));
        }
        /**
         * Computes the bounding rectangle enclosing both rectangles.
         * @param rect other rectangle
         * @return enclosing bounds
         */
        Rect union(Rect rect) {
            return new Rect(Math.min(left, rect.left), Math.min(top, rect.top),
                    Math.max(right, rect.right), Math.max(bottom, rect.bottom));
        }
        /**
         * Translates a rectangle by the given offsets.
         * @param x horizontal offset
         * @param y vertical offset
         * @return translated rectangle
         */
        Rect offset(int x, int y) { return new Rect(left + x, top + y, right + x, bottom + y); }
    }

    /**
     * Stores the desktop location where a surface is mapped.
     * @param x horizontal origin
     * @param y vertical origin
     */
    private record Mapping(int x, int y) {}

    /**
     * Holds a snapshot copied from a surface for later drawing.
     * @param width snapshot width
     * @param height snapshot height
     * @param data snapshot pixels
     */
    private record Bitmap(int width, int height, int[] data) {}

    /** A negotiated, writable offscreen surface. */
    private static final class Surface {
        /** Width in pixels. */
        final int width;
        /** Height in pixels. */
        final int height;
        /** Whether the surface preserves alpha. */
        final boolean alpha;
        /** Its top-down pixels. */
        final int[] data;
        /** Progressive state associated with this surface. */
        final ProgressiveBitmap progressive = new ProgressiveBitmap();
        /** AVC reference pictures, if this surface has received H.264. */
        Avc420Decoder avc420;
        /** Main-view samples retained across AVC444 subframes. */
        Avc444Bitmap avc444;

        /**
         * Allocates a surface with the negotiated size and pixel format.
         * @param width width in pixels
         * @param height height in pixels
         * @param alpha whether contents have alpha
         */
        Surface(int width, int height, boolean alpha) {
            this.width = width;
            this.height = height;
            this.alpha = alpha;
            this.data = new int[width * height];
            if (!alpha) {
                Arrays.fill(data, BLACK);
            }
        }

        /**
         * Returns the surface bounds in coordinates relative to the surface origin.
         * @return local surface bounds
         */
        Rect bounds() { return new Rect(0, 0, width, height); }

        /** Releases the H.264 decoder for this surface. */
        void close() {
            avc444 = null;
            if (avc420 != null) {
                avc420.close();
                avc420 = null;
            }
        }
    }
}
