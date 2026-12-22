package de.neitzel.rdp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import de.neitzel.rdp.h264.JcodecAvc420;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static de.neitzel.rdp.GraphicsChannel.Command.CREATE_SURFACE;
import static de.neitzel.rdp.GraphicsChannel.Command.DELETE_SURFACE;
import static de.neitzel.rdp.GraphicsChannel.Command.END_FRAME;
import static de.neitzel.rdp.GraphicsChannel.Command.MAP_SURFACE_TO_OUTPUT;
import static de.neitzel.rdp.GraphicsChannel.Command.RESET_GRAPHICS;
import static de.neitzel.rdp.GraphicsChannel.Command.START_FRAME;
import static de.neitzel.rdp.GraphicsChannel.Command.WIRE_TO_SURFACE_1;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exercises real H.264 frames through the Java graphics surface and its frame acknowledgments. */
class Avc420GraphicsTest {

    /** Creates a test instance for the AVC graphics fixtures. */
    Avc420GraphicsTest() {
    }

    /**
     * Rejects a truncated parameter set while keeping the decoder able to accept a new IDR size.
     * @throws IOException if a valid fixture cannot be read or decoded
     */
    @Tag("AVC-01")
    @Test
    void rejectsTruncatedParametersAndRecoversWithANewSequence() throws IOException {
        try (var decoder = new JcodecAvc420()) {
            var first = decoder.decode(ByteBuffer.wrap(frames()[0]));
            assertEquals(32, first.width());
            assertEquals(32, first.height());
            var truncatedSps = ByteBuffer.wrap(new byte[] {0, 0, 1, 0x67, 0x42});
            var invalid = assertThrows(IOException.class, () -> decoder.decode(truncatedSps));
            assertTrue(invalid.getMessage().contains("H.264"), invalid.getMessage());
            var resized = decoder.decode(ByteBuffer.wrap(resource("resize.h264")));
            assertEquals(48, resized.width());
            assertEquals(16, resized.height());
        }
    }

    /**
     * First frame is gray across the surface. The next two change only their declared regions.
     * @throws Exception if the video fixture cannot be read or submitting the graphics commands fails
     */
    @Test
    void presentsPredictiveFramesWithTheRdpRegionMask() throws Exception {
        byte[][] frames = frames();
        var peer = new Peer();
        try {
            peer.renderer.avc(GraphicsChannel.Avc.AVC420);
            peer.frame(1, frames[0], new GraphicsDesktop.Rect(0, 0, 32, 32));
            assertColor(0xff383838, peer.desktop[0]);
            peer.frame(2, frames[1], new GraphicsDesktop.Rect(1, 1, 18, 19),
                    new GraphicsDesktop.Rect(30, 30, 34, 34));
            assertColor(0xffdd3215, peer.desktop[1 + 32]);
            assertColor(0xffdd3215, peer.desktop[31 + 31 * 32]);
            assertColor(0xff383838, peer.desktop[0]);
            assertColor(0xff383838, peer.desktop[18 + 32]);
            peer.frame(3, frames[2], new GraphicsDesktop.Rect(0, 17, 7, 31));
            assertColor(0xff66ddfe, peer.desktop[0 + 17 * 32]);
            assertColor(0xffdd3215, peer.desktop[17 + 17 * 32]);
            assertColor(0xff383838, peer.desktop[7 + 19 * 32]);
            assertEquals(List.of(1, 2, 3), peer.acknowledgments);
        } finally {
            peer.renderer.closed();
        }
    }

    /**
     * Rejects unnegotiated updates and invalid metadata before any frame is acknowledged.
     * @throws Exception if setting up the graphics peer fails
     */
    @Test
    void rejectsUnnegotiatedAndIncompleteUpdates() throws Exception {
        var peer = new Peer();
        try {
            byte[] frame = frames()[0];
            peer.send(START_FRAME, little(8).putInt(0).putInt(1));
            var area = new GraphicsDesktop.Rect(0, 0, 32, 32);
            assertThrows(RdpFailure.class, () -> peer.update(frame, area));
            peer.renderer.avc(GraphicsChannel.Avc.AVC420);
            assertThrows(RdpFailure.class, () -> peer.update(new byte[] {0, 0}, area));
            assertThrows(RdpFailure.class,
                    () -> peer.update(frame, new GraphicsDesktop.Rect(15, 15, 12, 20)));
            assertTrue(peer.acknowledgments.isEmpty());
        } finally {
            peer.renderer.closed();
        }
    }

    /**
     * A new surface or coded IDR uses independent reference storage.
     * @throws Exception if the coded-size fixtures cannot be read or decoded
     */
    @Tag("AVC-02")
    @Test
    void restartsOnAnIdrWithDifferentCodedGeometry() throws Exception {
        byte[][] frames = frames();
        var decoder = new JcodecAvc420();
        try (decoder) {
            assertThrows(IOException.class, () -> decoder.decode(ByteBuffer.wrap(frames[1])));
            var first = decoder.decode(ByteBuffer.wrap(frames[0]).asReadOnlyBuffer());
            assertNotNull(first);
            assertEquals(32, first.width());
            var resized = decoder.decode(ByteBuffer.wrap(resource("resize.h264")));
            assertEquals(48, resized.width());
            assertEquals(16, resized.height());
            assertEquals(32, decoder.decode(ByteBuffer.wrap(frames[0])).width());
            assertEquals(32, decoder.decode(ByteBuffer.wrap(frames[1])).width());
        }
        assertThrows(IOException.class, () -> decoder.decode(ByteBuffer.wrap(frames[0])));
    }

    /**
     * Exercises both 444 layouts with one IDR and alternating predictive main and auxiliary views.
     * @throws Exception if a fixture cannot be decoded or rendered
     */
    @Tag("AVC-03")
    @Test
    void reconstructsBothAvc444LayoutsAndKeepsMaskedMainHistory() throws Exception {
        verifyAvc444(14, "avc444-1.h264",
                new int[] {0xff746c2a, 0xffaa50a1, 0xff2a7e53, 0xff6f6f1f, 0xff2a7e53, 0xff7b936a, 0xff6d957e},
                new int[] {0xff7a6a2c, 0xff4e7c00, 0xff8a7a3c, 0xff9d7258, 0xffa496ae, 0xff88a19b, 0xff78918b});
        verifyAvc444(15, "avc444-2.h264",
                new int[] {0xff378205, 0xffbb4b9f, 0xff337963, 0xff926235, 0xff357963, 0xff34a960, 0xff998880},
                new int[] {0xff9b5e42, 0xff149100, 0xffab6e52, 0xff618734, 0xff5fac9f, 0xffb4949b, 0xffa4848b});
    }

    /**
     * Verifies rendered colors for the combined and auxiliary-only AVC444 updates.
     * @param codec wire codec ID
     * @param fixture H.264 stream used by this layout
     * @param both reference colors after a main-plus-auxiliary update
     * @param auxiliary reference colors after a later auxiliary-only update
     * @throws Exception if the frame sequence cannot be rendered
     */
    private static void verifyAvc444(int codec, String fixture, int[] both, int[] auxiliary) throws Exception {
        byte[][] frames = accessUnits(fixture, 4);
        var full = new GraphicsDesktop.Rect(0, 0, 32, 32);
        var peer = new Peer();
        try {
            peer.renderer.avc(codec == 14 ? GraphicsChannel.Avc.AVC444 : GraphicsChannel.Avc.AVC444_V2);
            var firstAux = subframe(frames[1], new GraphicsDesktop.Rect(0, 0, 6, 6),
                    new GraphicsDesktop.Rect(16, 16, 20, 20));
            peer.avcFrame(1, codec, avc444(0, subframe(frames[0], full), firstAux));
            assertColors(peer, both, 0, 0, 1, 0, 0, 1, 1, 1, 2, 1, 16, 16, 19, 19);
            assertColors(peer, new int[] {0xff6d91a7, 0xff6e6a4f}, 20, 19, 6, 2);

            var main = subframe(frames[2], new GraphicsDesktop.Rect(5, 5, 21, 21));
            peer.avcFrame(2, codec, avc444(1, main, new byte[0]));
            assertColors(peer, new int[] {0xff8d7472, 0xff8e9ac8, 0xff6d91a7}, 5, 5, 16, 16, 21, 20);
            assertColor(both[0], peer.desktop[0]);

            var laterAux = subframe(frames[3], new GraphicsDesktop.Rect(3, 3, 7, 7),
                    new GraphicsDesktop.Rect(15, 15, 20, 20), new GraphicsDesktop.Rect(30, 30, 34, 34),
                    new GraphicsDesktop.Rect(33, 33, 34, 37));
            peer.avcFrame(3, codec, avc444(2, laterAux, new byte[0]));
            assertColors(peer, auxiliary, 3, 3, 4, 4, 5, 5, 6, 6, 16, 16, 19, 19, 31, 31);
            assertColors(peer, new int[] {0xff8d7472, 0xff8d9bc9}, 6, 7, 20, 20);
            assertEquals(List.of(1, 2, 3), peer.acknowledgments);

            peer.send(DELETE_SURFACE, little(2).putShort((short) 1));
            peer.createSurface();
            peer.avcFrame(4, codec, avc444(1, subframe(frames[0], full), new byte[0]));
            assertColor(0xff6e6a4f, peer.desktop[0]);
            peer.send(DELETE_SURFACE, little(2).putShort((short) 1));
            peer.createSurface();
            peer.send(START_FRAME, little(8).putInt(0).putInt(5));
            assertThrows(RdpFailure.class, () -> peer.wireBitmap(codec, avc444(2, subframe(frames[0], full),
                    new byte[0])));
            assertEquals(List.of(1, 2, 3, 4), peer.acknowledgments);
        } finally {
            peer.renderer.closed();
        }
    }

    /**
     * Rejects an unnegotiated variant, invalid LC and inconsistent subframe boundaries.
     * @throws Exception if setting up the graphics peer or reading the fixture fails
     */
    @Test
    void refusesInvalidAvc444WireData() throws Exception {
        var peer = new Peer();
        try {
            peer.renderer.avc(GraphicsChannel.Avc.AVC444);
            peer.send(START_FRAME, little(8).putInt(0).putInt(1));
            var frame = subframe(accessUnits("avc444-1.h264", 4)[0], new GraphicsDesktop.Rect(0, 0, 32, 32));
            assertThrows(RdpFailure.class, () -> peer.wireBitmap(15, avc444(1, frame, new byte[0])));
            assertThrows(RdpFailure.class, () -> peer.wireBitmap(14, avc444(3, frame, new byte[0])));
            assertThrows(RdpFailure.class, () -> peer.wireBitmap(14, little(5).putInt(12).put((byte) 0).array()));
            assertThrows(RdpFailure.class, () -> peer.wireBitmap(14, little(4).putInt(1 << 30).array()));
            assertTrue(peer.acknowledgments.isEmpty());
        } finally {
            peer.renderer.closed();
        }
    }

    /**
     * Compares selected pixels in the latest rendered patch with the expected colors.
     * @param peer receiver of the output pixels
     * @param expected reference colors
     * @param coordinates pairs of x and y output coordinates
     */
    private static void assertColors(Peer peer, int[] expected, int... coordinates) {
        assertEquals(2 * expected.length, coordinates.length);
        for (int i = 0; i < expected.length; i++) {
            assertColor(expected[i], peer.desktop[coordinates[i * 2] + coordinates[i * 2 + 1] * 32]);
        }
    }

    /**
     * Encodes an AVC444 update with one or two subframes.
     * @param operation AVC444 LC operation
     * @param first wrapped main or auxiliary view
     * @param second wrapped auxiliary view for LC 0
     * @return concatenated AVC444 bitmap stream
     */
    private static byte[] avc444(int operation, byte[] first, byte[] second) {
        int firstLength = operation == 2 ? 0 : first.length;
        return little(4 + first.length + second.length).putInt((operation << 30) | firstLength)
                .put(first).put(second).array();
    }

    /**
     * Builds an AVC subframe with its region metadata and Annex B payload.
     * @param annexB access unit
     * @param rectangles affected regions
     * @return AVC420 bitmap stream for a standalone picture or an AVC444 subframe
     */
    private static byte[] subframe(byte[] annexB, GraphicsDesktop.Rect... rectangles) {
        var stream = little(4 + 10 * rectangles.length + annexB.length).putInt(rectangles.length);
        for (var rect : rectangles) {
            stream.putShort((short) rect.left()).putShort((short) rect.top()).putShort((short) rect.right())
                    .putShort((short) rect.bottom());
        }
        stream.position(stream.position() + 2 * rectangles.length);
        return stream.put(annexB).array();
    }

    /**
     * Compares the color channels within the test's rounding tolerance.
     * @param expected reference opaque RGB from full-range BT.709
     * @param actual rendered color
     */
    private static void assertColor(int expected, int actual) {
        assertEquals(255, actual >>> 24);
        for (int shift = 0; shift < 24; shift += 8) {
            assertTrue(Math.abs(((expected >>> shift) & 255) - ((actual >>> shift) & 255)) <= 1,
                    "Expected %08x, got %08x".formatted(expected, actual));
        }
    }

    /**
     * Loads the predictive AVC420 fixture as individual access units.
     * @return the three independently delimited encoded access units
     * @throws IOException if the fixture is missing
     */
    private static byte[][] frames() throws IOException {
        return accessUnits("frames.h264", 3);
    }

    /**
     * Splits a fixture into its expected number of access units.
     * @param fixture Annex B stream with access unit delimiters
     * @param pictures number of expected delimiter NALs
     * @return one byte array per access unit
     * @throws IOException if the fixture is missing
     */
    private static byte[][] accessUnits(String fixture, int pictures) throws IOException {
        byte[] stream = resource(fixture);
        int[] starts = new int[pictures + 1];
        int count = 0;
        for (int offset = 0; offset + 5 <= stream.length; offset++) {
            if (stream[offset] == 0 && stream[offset + 1] == 0 && stream[offset + 2] == 0
                    && stream[offset + 3] == 1 && stream[offset + 4] == 9) {
                starts[count++] = offset;
            }
        }
        assertEquals(pictures, count);
        starts[pictures] = stream.length;
        byte[][] result = new byte[pictures][];
        for (int i = 0; i < pictures; i++) {
            result[i] = Arrays.copyOfRange(stream, starts[i], starts[i + 1]);
        }
        return result;
    }

    /**
     * Loads an encoded video fixture from the classpath.
     * @param name test stream filename
     * @return encoded bytes
     * @throws IOException if the fixture cannot be read
     */
    private static byte[] resource(String name) throws IOException {
        try (var input = Avc420GraphicsTest.class.getResourceAsStream("/avc420/" + name)) {
            assertNotNull(input);
            return input.readAllBytes();
        }
    }

    /**
     * Allocates a little-endian wire buffer.
     * @param size wire buffer size
     * @return little-endian fixture buffer
     */
    private static ByteBuffer little(int size) {
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
    }

    /** Accumulates published pixels and observes acknowledgments. */
    private static final class Peer {
        /** Surface copied from the stable graphics events. */
        final int[] desktop = new int[32 * 32];
        /** Acknowledged frame IDs. */
        final List<Integer> acknowledgments = new ArrayList<>();
        /** The production renderer with the optional Java decoder. */
        final GraphicsDesktop renderer = new GraphicsDesktop(size -> { }, this::pixels, JcodecAvc420::new);

        /**
         * Sets up a graphics peer with an H.264 decoder for the test surface.
         * @throws IOException if the fixture cannot initialize its graphics surface
         */
        Peer() throws IOException {
            send(RESET_GRAPHICS, little(332).putInt(32).putInt(32).putInt(1));
            createSurface();
        }

        /**
         * Creates and maps the surface. @throws IOException if the renderer rejects the surface
         * @throws IOException if the graphics peer rejects the surface command
         */
        void createSurface() throws IOException {
            send(CREATE_SURFACE, little(7).putShort((short) 1).putShort((short) 32).putShort((short) 32)
                    .put((byte) 0x20));
            send(MAP_SURFACE_TO_OUTPUT, little(12).putShort((short) 1));
        }

        /**
         * Records the latest rendered pixel patch.
         * @param patch stable published pixels
         */
        private void pixels(RdpEvent.Pixels patch) {
            int[] pixels = patch.argb();
            for (int row = 0; row < patch.height(); row++) {
                System.arraycopy(pixels, row * patch.width(), desktop, (patch.y() + row) * 32 + patch.x(), patch.width());
            }
        }

        /**
         * Sends an AVC420 update inside a complete graphics frame.
         * @param id frame identifier
         * @param annexB access unit
         * @param rectangles affected regions
         * @throws IOException if the frame cannot be rendered
         */
        void frame(int id, byte[] annexB, GraphicsDesktop.Rect... rectangles) throws IOException {
            send(START_FRAME, little(8).putInt(0).putInt(id));
            update(annexB, rectangles);
            send(END_FRAME, little(4).putInt(id));
        }

        /**
         * Sends an AVC420 bitmap update to the test surface.
         * @param annexB access unit
         * @param rectangles affected regions
         * @throws IOException if the update cannot be applied
         */
        void update(byte[] annexB, GraphicsDesktop.Rect... rectangles) throws IOException {
            wireBitmap(11, subframe(annexB, rectangles));
        }

        /**
         * Sends a bitmap update for the selected AVC codec inside a complete graphics frame.
         * @param id frame identifier
         * @param codec wire codec ID
         * @param bitmap encoded bitmap
         * @throws IOException if the graphics frame is refused
         */
        void avcFrame(int id, int codec, byte[] bitmap) throws IOException {
            send(START_FRAME, little(8).putInt(0).putInt(id));
            wireBitmap(codec, bitmap);
            send(END_FRAME, little(4).putInt(id));
        }

        /**
         * Encodes and sends a wire-to-surface AVC bitmap.
         * @param codec wire codec ID
         * @param bitmap encoded bitmap
         * @throws IOException if the update cannot be applied
         */
        void wireBitmap(int codec, byte[] bitmap) throws IOException {
            send(WIRE_TO_SURFACE_1, little(17 + bitmap.length).putShort((short) 1).putShort((short) codec)
                    .put((byte) 0x20).putLong(0).putInt(bitmap.length).put(bitmap));
        }

        /**
         * Sends a graphics command with its payload ready for reading.
         * @param command server command
         * @param body wire payload
         * @throws IOException if processing fails
         */
        void send(GraphicsChannel.Command command, ByteBuffer body) throws IOException {
            renderer.receive(command, body.rewind(), (id, reply) -> {
                assertEquals(13, id);
                assertEquals(0, reply.getInt());
                acknowledgments.add(reply.getInt());
                assertEquals(acknowledgments.size(), reply.getInt());
            });
        }
    }
}
