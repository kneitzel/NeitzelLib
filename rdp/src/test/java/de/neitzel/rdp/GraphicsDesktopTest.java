package de.neitzel.rdp;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static de.neitzel.rdp.GraphicsChannel.Command.*;
import static org.junit.jupiter.api.Assertions.*;

/** Exercises graphics surfaces and codec output through the renderer's command interface. */
class GraphicsDesktopTest {

    /** Creates a test instance for the graphics desktop renderer. */
    GraphicsDesktopTest() {
    }

    /**
     * Moves, caches and clips pixels, then acknowledges the frame only after publishing.
     * @throws IOException if sending the graphics commands fails
     */
    @Tag("RDP-04")
    @Test
    void presentsClippedSurfacesAndAcknowledgesCompletedFrames() throws IOException {
        var peer = new Peer(4, 2);
        peer.send(CREATE_SURFACE, "01000300020020");
        peer.send(MAP_SURFACE_TO_OUTPUT, "010000000100000000000000");
        peer.send(START_FRAME, "0000000007000000");
        peer.send(SOLID_FILL, "01002211000001000000000003000200");
        peer.send(SURFACE_TO_CACHE, "0100000000000000000003000000000002000100");
        peer.send(CACHE_TO_SURFACE, "03000100010002000100");
        peer.send(WIRE_TO_SURFACE_1, "0100000020010000000200010004000000007f0000");
        assertTrue(peer.events.isEmpty());
        peer.send(END_FRAME, "07000000");
        assertEquals(List.of("pixels", "ack"), peer.events);
        var pixels = peer.pixels.getLast();
        assertArrayEquals(new int[] {0xff000000, 0xff001122, 0xff007f00, 0xff001122,
                0xff000000, 0xff001122, 0xff001122, 0xff001122}, pixels.argb());
        assertEquals(List.of(7, 1), peer.ack);
        peer.send(DELETE_SURFACE, "0100");
        peer.send(START_FRAME, "0000000008000000");
        assertThrows(RdpFailure.class, () -> peer.send(END_FRAME, "0a000000"));
        assertEquals(2, peer.ack.size());
        peer.send(END_FRAME, "08000000");
        assertArrayEquals(new int[] {0xff000000, 0xff000000, 0xff000000,
                0xff000000, 0xff000000, 0xff000000}, peer.pixels.getLast().argb());
        assertEquals(List.of(7, 1, 8, 2), peer.ack);
        peer.renderer.closed();
        assertThrows(RdpFailure.class, () -> peer.send(CACHE_TO_SURFACE, "030001000000"));
    }

    /**
     * Ignores fully clipped copies without affecting the next visible destination in the same frame.
     * @throws IOException if a graphics command cannot be processed
     */
    @Test
    void skipsFullyClippedSurfaceAndCacheCopies() throws IOException {
        var peer = new Peer(2, 2);
        peer.send(CREATE_SURFACE, "01000200020020");
        peer.send(CREATE_SURFACE, "02000200020020");
        peer.send(MAP_SURFACE_TO_OUTPUT, "020000000000000000000000");
        peer.send(START_FRAME, "0000000001000000");
        peer.send(SOLID_FILL, "01002211000001000000000002000200");
        peer.send(SURFACE_TO_SURFACE, "01000200000000000200020002000300010001000100");
        peer.send(SURFACE_TO_CACHE, "0100000000000000000003000000000002000200");
        peer.send(CACHE_TO_SURFACE, "0300020002000300010000000000");
        peer.send(SOLID_FILL, "0200007f000001000000000001000100");
        peer.send(END_FRAME, "01000000");
        assertArrayEquals(new int[] {0xff007f00, 0xff001122, 0xff001122, 0xff001122},
                peer.pixels.getLast().argb());
        assertEquals(List.of(1, 1), peer.ack);
    }

    /**
     * Exercises ClearCodec layers and a glyph cache hit without assuming alpha bytes on the wire.
     * @throws RdpFailure if the valid ClearCodec fixture cannot be decoded
     */
    @Test
    void decodesClearCodecRunsAndPalettes() throws RdpFailure {
        var clear = new ClearCodec();
        var bitmap = bytes("0100030004000000000000001000000022334402"
                + "0100000001000100030000000000ccaa");
        assertArrayEquals(new int[] {0xff443322, 0xffaacc00}, clear.decode(bitmap, 2, 1));
        assertArrayEquals(new int[] {0xff443322, 0xffaacc00}, clear.decode(bytes("03010300"), 2, 1));
        assertThrows(RdpFailure.class, () -> clear.decode(bytes("03020200"), 2, 1));

        var palette = bytes("0000000000000000000016000000"
                + "0000000002000100090000000202000000ffffff0300");
        assertArrayEquals(new int[] {0xff000000, 0xffffffff}, new ClearCodec().decode(palette, 2, 1));
    }

    /**
     * Covers raw and delta-planar forms and a raw NSCodec color plane.
     * @throws RdpFailure if a valid color-plane fixture cannot be decoded
     */
    @Test
    void decodesPlanarAndNsColorPlanes() throws RdpFailure {
        assertArrayEquals(new int[] {0xff120000, 0xff248800},
                PlanarBitmap.decode(bytes("20122400880000"), 2, 1, false));
        assertArrayEquals(new int[] {0xff120000, 0xff128800},
                PlanarBitmap.decode(bytes("30201212200088200000"), 2, 1, false));
        assertArrayEquals(new int[] {0xff656561},
                NsBitmap.decode(bytes("0100000001000000010000000000000001000000640201"), 1, 1));
    }

    /**
     * An all-zero tile is midgray and useful for verifying an independent LL3-only refinement.
     * @throws RdpFailure if either valid progressive update cannot be decoded
     */
    @Test
    void decodesAndRefinesProgressiveTile() throws RdpFailure {
        var codec = new ProgressiveBitmap();
        var surface = new int[4096];
        byte[] zero = HexFormat.of().parseHex("0000080800");
        var initial = little(17 + 3 * zero.length);
        initial.position(7).put((byte) 0).put((byte) 0)
                .putShort((short) zero.length).putShort((short) zero.length).putShort((short) zero.length)
                .putShort((short) 0).put(zero).put(zero).put(zero);
        var damage = new ArrayList<GraphicsDesktop.Rect>();
        codec.decode(1, progressive(0xccc6, initial.array(), true), 64, 64, surface, damage::add);
        assertEquals(List.of(new GraphicsDesktop.Rect(0, 0, 64, 64)), damage);
        assertTrue(Arrays.stream(surface).allMatch(pixel -> pixel == 0xff808080));
        var refinement = little(20 + 33);
        refinement.position(7).put((byte) 0xff);
        for (int i = 0; i < 3; i++) {
            refinement.putShort((short) 0).putShort((short) 11);
        }
        byte[] ones = new byte[11];
        Arrays.fill(ones, (byte) 0xff);
        ones[10] = (byte) 0x80;
        refinement.put(ones).put(new byte[22]);
        codec.decode(1, progressive(0xccc7, refinement.array(), false), 64, 64, surface, damage::add);
        assertTrue(Arrays.stream(surface).allMatch(pixel -> pixel == 0xff818181));
        codec.discard(1);
        assertThrows(RdpFailure.class, () -> codec.decode(1, progressive(0xccc7, refinement.array(), false),
                64, 64, surface, damage::add));
    }

    /**
     * Checks the exact pixel budget and the dimension bounds without allocating buffers.
     *
     * @throws RdpFailure if a supported size is incorrectly rejected
     */
    @Tag("RDP-05")
    @Test
    void checksSizeBeforeAllocatingGraphicsBuffers() throws RdpFailure {
        assertEquals(1, GraphicsDesktop.area(1, 1));
        assertEquals(32_766, GraphicsDesktop.area(32_766, 1));
        assertEquals(16_777_216, GraphicsDesktop.area(4096, 4096));
        assertThrows(RdpFailure.class, () -> GraphicsDesktop.area(0, 1));
        assertThrows(RdpFailure.class, () -> GraphicsDesktop.area(1, -1));
        assertThrows(RdpFailure.class, () -> GraphicsDesktop.area(1, 32_767));
        var overBudget = assertThrows(RdpFailure.class, () -> GraphicsDesktop.area(4096, 4097));
        assertEquals(RdpEvent.Reason.PROTOCOL, overBudget.reason);
    }

    /**
     * Builds a progressive wire block with the requested type and quantization data.
     * @param type Progressive tile command
     * @param tile tile body
     * @param quantized whether the first pass has an LL3 refinement table
     * @return framed Progressive command payload
     */
    private static ByteBuffer progressive(int type, byte[] tile, boolean quantized) {
        var region = little(12 + 8 + 5 + (quantized ? 16 : 0) + 6 + tile.length);
        region.put((byte) 64).putShort((short) 1).put((byte) 1).put((byte) (quantized ? 1 : 0))
                .put((byte) 1).putShort((short) 1).putInt(tile.length + 6);
        region.putInt(0).putShort((short) 64).putShort((short) 64);
        region.put(HexFormat.of().parseHex("6666666666"));
        if (quantized) {
            region.put(HexFormat.of().parseHex("11010000000001000000000100000000"));
        }
        region.putShort((short) type).putInt(tile.length + 6).put(tile);
        var frame = new ByteArrayOutputStream();
        frame.writeBytes(HexFormat.of().parseHex("c1cc0c000000000000000100"));
        frame.writeBytes(little(6).putShort((short) 0xccc4).putInt(region.capacity() + 6).array());
        frame.writeBytes(region.array());
        frame.writeBytes(HexFormat.of().parseHex("c2cc06000000"));
        return ByteBuffer.wrap(frame.toByteArray()).order(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Wraps a hexadecimal wire fixture in a little-endian buffer.
     * @param literal packet bytes in hexadecimal
     * @return little-endian fixture
     */
    private static ByteBuffer bytes(String literal) {
        return ByteBuffer.wrap(HexFormat.of().parseHex(literal)).order(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Allocates a little-endian buffer for constructing wire commands.
     * @param length requested fixture length
     * @return little-endian writable buffer
     */
    private static ByteBuffer little(int length) {
        return ByteBuffer.allocate(length).order(ByteOrder.LITTLE_ENDIAN);
    }

    /** Records rendered pixels and the ACK order for a controlled peer. */
    private static final class Peer {
        /** Rendered pixel events. */
        final List<RdpEvent.Pixels> pixels = new ArrayList<>();
        /** Render and acknowledgment order. */
        final List<String> events = new ArrayList<>();
        /** Alternating frame ID and the total frames decoded field. */
        final List<Integer> ack = new ArrayList<>();
        /** Reader-owned renderer. */
        final GraphicsDesktop renderer = new GraphicsDesktop(size -> { }, patch -> {
            pixels.add(patch);
            events.add("pixels");
        });

        /**
         * Creates a graphics test peer with the requested desktop size.
         * @param width desktop width
         * @param height desktop height
         * @throws IOException if desktop reset fails
         */
        Peer(int width, int height) throws IOException {
            var reset = little(332).putInt(width).putInt(height).putInt(1);
            renderer.receive(RESET_GRAPHICS, reset.rewind(), this::ack);
        }

        /**
         * Delivers a graphics command with the hexadecimal fixture as its payload.
         * @param command server command
         * @param body wire payload in hexadecimal
         * @throws IOException if processing fails
         */
        void send(GraphicsChannel.Command command, String body) throws IOException {
            renderer.receive(command, bytes(body), this::ack);
        }

        /**
         * Records the frame acknowledgment sent by the graphics renderer.
         * @param command response code
         * @param body decoded acknowledgment fields
         */
        void ack(int command, ByteBuffer body) {
            events.add("ack");
            assertEquals(0x000d, command);
            assertEquals(0, body.getInt());
            ack.add(body.getInt());
            ack.add(body.getInt());
        }
    }
}
