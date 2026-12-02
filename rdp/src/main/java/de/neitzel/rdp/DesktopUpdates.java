package de.neitzel.rdp;

import java.nio.ByteBuffer;
import java.nio.BufferUnderflowException;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/** Applies the active desktop's slow-path bitmap and cursor updates. */
final class DesktopUpdates {
    /** Number of color pointer cache entries advertised to the peer. */
    static final int POINTER_CACHE = 32;
    /** Geometry for this activation. */
    private final RdpEvent.Desktop size;
    /** Composited desktop, stored top-down. */
    private final int[] framebuffer;
    /** Protocol-side cache of resolved color shapes. */
    private final RdpEvent.Pointer.Shape[] pointers = new RdpEvent.Pointer.Shape[POINTER_CACHE];

    /**
     * Opens a desktop for the negotiated activation.
     * @param size server-selected geometry
     * @throws RdpFailure when size exceeds the allocation limit
     */
    DesktopUpdates(RdpEvent.Desktop size) throws RdpFailure {
        long pixels = (long) size.width() * size.height();
        if (pixels > BitmapDecoder.MAX_PIXELS) {
            throw BitmapDecoder.invalid();
        }
        this.size = size;
        framebuffer = new int[(int) pixels];
    }

    /**
     * Decodes one Bitmap or Synchronize Update and applies rectangles only after validation.
     * @param packet Share Data update body
     * @return changed rectangles in wire order
     * @throws RdpFailure if the subtype, rectangle or encoded pixels are invalid
     */
    List<RdpEvent.Pixels> bitmap(ByteBuffer packet) throws RdpFailure {
        var changed = new ArrayList<RdpEvent.Pixels>();
        try {
            int updateType = u16(packet);
            if (updateType == 3 && packet.remaining() == 2) {
                return List.of(); // Synchronize Update has one padding field.
            }
            if (updateType != 1) {
                throw BitmapDecoder.invalid();
            }
            int count = u16(packet);
            long changedPixels = 0;
            for (int index = 0; index < count; index++) {
                int left = u16(packet);
                int top = u16(packet);
                int right = u16(packet);
                int bottom = u16(packet);
                int width = u16(packet);
                int height = u16(packet);
                int bits = u16(packet);
                int flags = u16(packet);
                int length = u16(packet);
                int visibleWidth = right - left + 1;
                int visibleHeight = bottom - top + 1;
                if (right >= size.width() || bottom >= size.height() || visibleWidth < 1 || visibleHeight < 1
                        || visibleWidth > width || visibleHeight > height || (bits != 16 && bits != 24)) {
                    throw BitmapDecoder.invalid();
                }
                changedPixels += (long) width * height;
                if (changedPixels > BitmapDecoder.MAX_PIXELS || length > packet.remaining()) {
                    throw BitmapDecoder.invalid();
                }
                ByteBuffer data = packet.slice(packet.position(), length).order(ByteOrder.LITTLE_ENDIAN);
                packet.position(packet.position() + length);
                boolean compressed = (flags & 1) != 0;
                if (compressed && (flags & 0x400) == 0) {
                    if (u16(data) != 0 || u16(data) != length - 8) {
                        throw BitmapDecoder.invalid();
                    }
                    data.getInt(); // Advisory scan width and uncompressed size.
                }
                int bytes = bits / 8;
                int[] raw = BitmapDecoder.decode(data, width, height, bytes, compressed);
                int[] output = new int[visibleWidth * visibleHeight];
                for (int y = 0; y < visibleHeight; y++) {
                    int row = (height - 1 - y) * width;
                    for (int x = 0; x < visibleWidth; x++) {
                        output[y * visibleWidth + x] = BitmapDecoder.argb(raw[row + x], bytes);
                    }
                }
                changed.add(new RdpEvent.Pixels(left, top, visibleWidth, visibleHeight, output));
            }
            if (packet.hasRemaining()) {
                throw BitmapDecoder.invalid();
            }
        } catch (BufferUnderflowException error) {
            throw BitmapDecoder.invalid();
        }
        for (var update : changed) {
            int[] data = update.argb();
            for (int y = 0; y < update.height(); y++) {
                System.arraycopy(data, y * update.width(), framebuffer,
                        (update.y() + y) * size.width() + update.x(), update.width());
            }
        }
        return changed;
    }

    /**
     * Resolves one slow-path pointer update.
     * @param packet Share Data pointer message body
     * @return resolved pointer state
     * @throws RdpFailure if the subtype, coordinates or masks are invalid
     */
    RdpEvent.Pointer pointer(ByteBuffer packet) throws RdpFailure {
        try {
            int type = u16(packet);
            packet.getShort(); // Padding.
            RdpEvent.Pointer result = switch (type) {
                case 1 -> {
                    int id = packet.getInt();
                    if (id != 0 && id != 0x7f00) {
                        throw BitmapDecoder.invalid();
                    }
                    yield new RdpEvent.Pointer.SystemPointer(id != 0);
                }
                case 3 -> new RdpEvent.Pointer.Position(u16(packet), u16(packet));
                case 6 -> color(packet);
                case 7 -> {
                    int index = u16(packet);
                    if (index >= pointers.length || pointers[index] == null) {
                        throw BitmapDecoder.invalid();
                    }
                    yield pointers[index];
                }
                default -> throw BitmapDecoder.invalid();
            };
            if (packet.hasRemaining()) {
                throw BitmapDecoder.invalid();
            }
            return result;
        } catch (BufferUnderflowException error) {
            throw BitmapDecoder.invalid();
        }
    }

    /**
     * Decodes both bottom-up masks and records the cursor cache entry.
     * @param packet wire Color Pointer Update
     * @return resolved cursor shape
     * @throws RdpFailure if a shape or cache index is outside the advertised profile
     */
    private RdpEvent.Pointer.Shape color(ByteBuffer packet) throws RdpFailure {
        int index = u16(packet);
        int hotX = u16(packet);
        int hotY = u16(packet);
        int width = u16(packet);
        int height = u16(packet);
        int andLength = u16(packet);
        int xorLength = u16(packet);
        int andStride = ((width + 7) / 8 + 1) & ~1;
        int xorStride = (width * 3 + 1) & ~1;
        if (width < 1 || width > 32 || height < 1 || height > 32 || hotX >= width || hotY >= height
                || index >= pointers.length || andLength != andStride * height || xorLength != xorStride * height
                || packet.remaining() < andLength + xorLength || packet.remaining() > andLength + xorLength + 1) {
            throw BitmapDecoder.invalid();
        }
        int start = packet.position();
        var andMask = new int[width * height];
        var xorMask = new int[width * height];
        for (int row = 0; row < height; row++) {
            packet.position(start + row * xorStride);
            for (int x = 0; x < width; x++) {
                int target = (height - 1 - row) * width + x;
                xorMask[target] = BitmapDecoder.pixel(packet, 3);
                int and = packet.get(start + xorLength + row * andStride + x / 8);
                andMask[target] = (and & (0x80 >>> (x & 7))) == 0 ? 0 : 0xffffff;
            }
        }
        packet.position(packet.limit()); // Allow the optional pad byte following the masks.
        var shape = new RdpEvent.Pointer.Shape(width, height, hotX, hotY, andMask, xorMask);
        pointers[index] = shape;
        return shape;
    }

    /**
     * Reads an unsigned 16-bit value from the wire input.
     * @param input little-endian data
     * @return unsigned 16-bit field
     */
    private static int u16(ByteBuffer input) {
        return Short.toUnsignedInt(input.getShort());
    }
}
