package de.neitzel.rdp;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exercises the dynamic carrier at the same interface as the RDP reader. */
class DynamicChannelsTest {

    /** Creates a test instance for dynamic channel fixtures. */
    DynamicChannelsTest() {
    }

    /**
     * Joins a registered channel after split caps and permits reuse of a refused ID.
     * @throws Exception if sending or routing channel data fails unexpectedly
     */
    @Test
    void negotiatesCreatesRoutesAndClosesChannels() throws Exception {
        var sent = new ArrayList<byte[]>();
        var capture = new Capture();
        try (var channels = new DynamicChannels(sent::add, Map.of("gfx", capture))) {
            channels.receive(chunk(12, 1, hex("5c0003")));
            assertTrue(sent.isEmpty());
            channels.receive(chunk(12, 2, hex("000100020003000400")));
            assertArrayEquals(chunk("50000100"), sent.removeFirst());
            channels.receive(chunk("12010203ff6f7468657200"));
            assertArrayEquals(chunk("12010203ff010000c0"), sent.removeFirst());
            channels.receive(chunk("42010203ff"));
            assertTrue(sent.isEmpty());
            channels.receive(chunk("12010203ff67667800"));
            assertArrayEquals(chunk("12010203ff00000000"), sent.removeFirst());
            channels.receive(chunk("32010203ff01"));
            channels.receive(chunk("22010203ff050203"));
            channels.receive(chunk("32010203ff040506"));
            assertEquals(2, capture.messages.size());
            assertArrayEquals(hex("01"), capture.messages.getFirst());
            assertArrayEquals(hex("0203040506"), capture.messages.getLast());
            var handle = capture.channel;
            handle.send(hex("07"));
            assertArrayEquals(chunk("32010203ff07"), sent.removeFirst());
            channels.receive(chunk("42010203ff"));
            assertEquals(1, capture.closed);
            assertThrows(RdpFailure.class, () -> handle.send(hex("01")));
            channels.receive(chunk("12010203ff67667800"));
            capture.channel.close();
            assertArrayEquals(chunk("12010203ff00000000"), sent.removeFirst());
            assertArrayEquals(chunk("42010203ff"), sent.removeFirst());
            assertEquals(2, capture.closed);
        }
    }

    /**
     * Splits larger sends at the DVC packet size and preserves each payload byte.
     * @throws Exception if writing the fragmented channel message fails
     */
    @Test
    void fragmentsOutboundMessages() throws Exception {
        var sent = new ArrayList<byte[]>();
        var capture = new Capture();
        try (var channels = new DynamicChannels(sent::add, Map.of("gfx", capture))) {
            channels.receive(chunk(0, 0x20, new byte[0]));
            channels.receive(chunk(0, 0x40, new byte[0]));
            channels.receive(chunk(4, 0x93, hex("50000100")));
            channels.receive(chunk("100767667800"));
            sent.clear();
            byte[] data = new byte[3200];
            Arrays.fill(data, (byte) 0x55);
            capture.channel.send(data);
            assertEquals(List.of(1608, 1608, 16), sent.stream().map(bytes -> bytes.length).toList());
            byte[] first = sent.getFirst();
            assertArrayEquals(hex("2407800c"), Arrays.copyOfRange(first, 8, 12));
            sent.forEach(bytes -> assertEquals(3, Byte.toUnsignedInt(bytes[4])));
            for (byte[] bytes : sent) {
                channels.receive(bytes);
            }
            assertArrayEquals(data, capture.messages.getFirst());
            sent.clear();
            capture.channel.send(new byte[1591]);
            assertEquals(1, sent.size());
            channels.receive(sent.getFirst());
            assertArrayEquals(new byte[1591], capture.messages.getLast());
        }
        assertEquals(1, capture.closed);
    }

    /**
     * Malformed static framing and invalid DVC messages fail before reaching a listener.
     * @throws Exception if establishing the fixture channel fails
     */
    @Test
    void rejectsInvalidFramingAndBounds() throws Exception {
        for (byte[] malformed : List.of(chunk(4, 2, hex("50000100")), chunk(1601, 1, hex("50")),
                chunk(5, 3, hex("50000100")), chunk("50000300"), chunk("100767667800"))) {
            try (var channels = new DynamicChannels(bytes -> { }, Map.of())) {
                assertThrows(RdpFailure.class, () -> channels.receive(malformed));
            }
        }
        for (String pdu : List.of("50000100", "100767667800", "100867667800ff", "230701",
                "2807ffffff7f01", "2007010102", "700701", "300801")) {
            var capture = new Capture();
            try (var channels = new DynamicChannels(bytes -> { }, Map.of("gfx", capture))) {
                channels.receive(chunk("50000100"));
                channels.receive(chunk("100767667800"));
                assertThrows(RdpFailure.class, () -> channels.receive(chunk(pdu)));
                assertTrue(capture.messages.isEmpty());
            }
        }
    }

    /**
     * Adds the first and last static-channel flags to a complete DVC PDU.
     * @param pdu hexadecimal DVC packet
     * @return framed packet
     */
    private static byte[] chunk(String pdu) {
        byte[] bytes = hex(pdu);
        return chunk(bytes.length, 3, bytes);
    }

    /**
     * Builds a dynamic channel chunk with its length and flags.
     * @param total announced static-channel message size
     * @param flags fragment and control flags
     * @param data chunk payload
     * @return one static virtual channel packet
     */
    private static byte[] chunk(int total, int flags, byte[] data) {
        return ByteBuffer.allocate(8 + data.length).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(total).putInt(flags).put(data).array();
    }

    /**
     * Decodes the hexadecimal channel fixture.
     * @param literal hexadecimal bytes
     * @return decoded fixture
     */
    private static byte[] hex(String literal) {
        return HexFormat.of().parseHex(literal);
    }

    /** Captures the channel interface and lifecycle observed by a listener. */
    private static final class Capture implements DynamicChannels.Listener {

        /** Creates a listener that has observed no channel events yet. */
        private Capture() {
        }

        /** Most recently opened channel. */
        private DynamicChannels.Channel channel;
        /** Complete messages in wire order. */
        private final List<byte[]> messages = new ArrayList<>();
        /** Number of closure callbacks. */
        private int closed;

        /**
         * Remembers the channel announced by the open callback.
         * @param channel newly opened channel
         */
        @Override
        public void opened(DynamicChannels.Channel channel) {
            this.channel = channel;
        }

        /**
         * Checks the channel and records its complete message.
         * @param channel source channel
         * @param data complete reassembled message
         */
        @Override
        public void receive(DynamicChannels.Channel channel, byte[] data) {
            assertEquals(this.channel, channel);
            messages.add(data);
        }

        /**
         * Counts the closure callbacks for the captured channel.
         * @param channel channel that closed
         */
        @Override
        public void closed(DynamicChannels.Channel channel) {
            assertEquals(this.channel, channel);
            closed++;
        }
    }
}
