package de.neitzel.rdp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Exercises graphics capability and command framing through the DVC transport. */
class GraphicsChannelTest {

    /** Creates a test instance for graphics channel negotiation. */
    GraphicsChannelTest() {
    }

    /** A valid confirmation of the advertised 8.1 small-cache profile. */
    private static final String CONFIRM_81 = "1300000014000000050108000400000002000000";

    /**
     * Offers raw capabilities and dispatches multiple graphics commands split across bulk segments.
     * @throws IOException if the fixture's valid negotiation or command exchange fails
     */
    @Test
    void negotiatesThroughDvcAndDispatchesBoundedCommands() throws IOException {
        var frames = new ArrayList<Integer>();
        try (var peer = new Peer((command, data, output) -> {
            assertTrue(data.isReadOnly());
            assertEquals(ByteOrder.LITTLE_ENDIAN, data.order());
            switch (command) {
                case START_FRAME -> {
                    assertEquals(8, data.remaining());
                    assertEquals(42, data.getInt());
                    frames.add(data.getInt());
                }
                case END_FRAME -> {
                    assertEquals(4, data.remaining());
                    int frame = data.getInt();
                    frames.add(frame);
                    output.send(0x000d, ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
                            .putInt(0).putInt(frame).putInt(1).flip());
                }
                default -> throw new AssertionError(command);
            }
        })) {
            peer.open();
            assertArrayEquals(hex("100700000000"), peer.writes.removeFirst());
            assertArrayEquals(hex("300712000000220000000200040008000400000002000000050108000400000002000000"),
                    peer.writes.removeFirst());
            peer.send(hex("e004" + CONFIRM_81));
            // The first segment cuts through the Start Frame header.
            byte[] bulk = hex("e102001c00000006000000040b0000001018000000040000002a000000010200000c000000"
                    + "0c00000001020000");
            peer.send(bulk);
            assertEquals(List.of(513, 513), frames);
            assertArrayEquals(hex("30070d00000014000000000000000102000001000000"),
                    peer.writes.removeFirst());
        }
    }

    /**
     * Closes on incompatible flags and permits another attempt after an unrecognized capability version.
     * @throws IOException if the fixture cannot initialize the channel
     */
    @Test
    void refusesUnsupportedCapabilitySelections() throws IOException {
        try (var peer = new Peer((command, body, output) -> {
            assertEquals(GraphicsChannel.Command.DELETE_SURFACE, command);
            assertEquals(7, Short.toUnsignedInt(body.getShort()));
        })) {
            peer.open();
            peer.writes.clear();
            peer.send(hex("e0041300000014000000050108000400000012000000"));
            assertArrayEquals(hex("4007"), peer.writes.removeFirst());
            peer.open();
            peer.writes.clear();
            peer.send(hex("e004130000001400000000000a000400000002000000"));
            assertTrue(peer.writes.isEmpty());
            peer.send(hex("e0041300000014000000040008000400000002000000"));
            peer.send(hex("e0040a0000000a0000000700"));
        }
    }

    /**
     * A length error, early or repeated confirmation, or unknown command yields a protocol outcome.
     * @throws IOException if the valid setup commands cannot be processed
     */
    @Test
    void rejectsMalformedAndOutOfSequenceCommands() throws IOException {
        for (String malformed : List.of("0b00000008000000", "1300000014000000050108000500000002000000",
                "13000000100000000501080000000000")) {
            try (var peer = new Peer((command, body, output) -> { throw new AssertionError(command); })) {
                peer.open();
                assertEquals(RdpEvent.Reason.PROTOCOL,
                        assertThrows(RdpFailure.class, () -> peer.send(hex("e004" + malformed))).reason);
            }
        }
        for (String malformed : List.of("0a000000", "0a00000007000000", "0a000000ffffff7f",
                "0a00010008000000", "1200000008000000", "1400000008000000", CONFIRM_81)) {
            try (var peer = new Peer((command, body, output) -> { throw new AssertionError(command); })) {
                peer.open();
                peer.send(hex("e004" + CONFIRM_81));
                assertEquals(RdpEvent.Reason.PROTOCOL,
                        assertThrows(RdpFailure.class, () -> peer.send(hex("e004" + malformed))).reason);
            }
        }
    }

    /**
     * Offers only AVC420 and accepts either selection on a connection that has a decoder.
     * @throws IOException if the fixture cannot negotiate the offered capabilities
     */
    @Test
    void enablesAvcOnlyWhenTheServerConfirmsTheOffer() throws IOException {
        var selected = new ArrayList<GraphicsChannel.Avc>();
        var handler = new GraphicsChannel.CommandHandler() {
            /** {@inheritDoc} */
            @Override
            public void receive(GraphicsChannel.Command command, ByteBuffer body, GraphicsChannel.Output output) {
            }

            /** {@inheritDoc} */
            @Override
            public void avc(GraphicsChannel.Avc mode) {
                selected.add(mode);
            }
        };
        try (var peer = new Peer(handler, GraphicsChannel.Avc.AVC420)) {
            peer.open();
            assertArrayEquals(hex("300712000000220000000200040008000400000002000000050108000400000012000000"),
                    peer.writes.getLast());
            peer.send(hex("e004" + CONFIRM_81));
            assertEquals(List.of(GraphicsChannel.Avc.NONE), selected);
        }
        try (var peer = new Peer(handler, GraphicsChannel.Avc.AVC420)) {
            peer.open();
            peer.send(hex("e0041300000014000000050108000400000012000000"));
            assertEquals(List.of(GraphicsChannel.Avc.NONE, GraphicsChannel.Avc.AVC420), selected);
        }
    }

    /**
     * Selects distinct AVC444 profiles and accepts newer graphics with AVC disabled.
     * @throws IOException if the fixture cannot complete a graphics capability exchange
     */
    @Test
    void negotiatesAvc444VariantsAndFallback() throws IOException {
        var selected = new ArrayList<GraphicsChannel.Avc>();
        var handler = new GraphicsChannel.CommandHandler() {
            /** {@inheritDoc} */
            @Override
            public void receive(GraphicsChannel.Command command, ByteBuffer body, GraphicsChannel.Output output) {
                throw new AssertionError(command);
            }

            /** {@inheritDoc} */
            @Override
            public void avc(GraphicsChannel.Avc mode) {
                selected.add(mode);
            }
        };
        for (String confirmation : List.of("02000a000400000002000000", "01030a000400000040000000",
                "01030a000400000000000000", "01030a000400000020000000", "02000a000400000022000000")) {
            try (var peer = new Peer(handler, GraphicsChannel.Avc.AVC444_V2)) {
                peer.open();
                assertArrayEquals(hex("3007120000003a0000000400040008000400000002000000050108000400000012000000"
                        + "02000a00040000000200000001030a000400000040000000"), peer.writes.getLast());
                peer.send(hex("e0041300000014000000" + confirmation));
            }
        }
        assertEquals(List.of(GraphicsChannel.Avc.AVC444, GraphicsChannel.Avc.AVC444_V2,
                GraphicsChannel.Avc.AVC444_V2, GraphicsChannel.Avc.NONE, GraphicsChannel.Avc.NONE), selected);
    }

    /**
     * Decodes the hexadecimal graphics fixture.
     * @param sequence fixture bytes in hexadecimal
     * @return decoded fixture
     */
    private static byte[] hex(String sequence) {
        return HexFormat.of().parseHex(sequence);
    }

    /** Drives the graphics listener using a registered dynamic channel and raw server packets. */
    private static final class Peer implements AutoCloseable {
        /** Outbound DVC PDUs with the static-channel header removed. */
        private final ArrayList<byte[]> writes = new ArrayList<>();
        /** Carrier with a graphics listener. */
        private final DynamicChannels channels;

        /**
         * Starts a graphics peer with the baseline capability offer.
         * @param handler consumer tracking dispatched commands
         * @throws IOException if the carrier cannot negotiate its capabilities
         */
        private Peer(GraphicsChannel.CommandHandler handler) throws IOException {
            this(handler, GraphicsChannel.Avc.NONE);
        }

        /**
         * Starts a graphics peer with the supplied decoder capabilities.
         * @param handler consumer tracking dispatched commands
         * @param offer highest available H.264 variant
         * @throws IOException if the carrier cannot negotiate its capabilities
         */
        private Peer(GraphicsChannel.CommandHandler handler, GraphicsChannel.Avc offer) throws IOException {
            channels = new DynamicChannels(bytes -> writes.add(java.util.Arrays.copyOfRange(bytes, 8, bytes.length)),
                    Map.of(GraphicsChannel.NAME, new GraphicsChannel(handler, offer)));
            receive(hex("50000100"));
            writes.clear();
        }

        /**
         * Opens graphics channel ID seven using the Microsoft listener name.
         * @throws IOException if the carrier cannot open the channel
         */
        private void open() throws IOException {
            byte[] name = "Microsoft::Windows::RDS::Graphics".getBytes(StandardCharsets.US_ASCII);
            receive(ByteBuffer.allocate(name.length + 3).put((byte) 0x10).put((byte) 7).put(name).array());
        }

        /**
         * Feeds an encoded dynamic channel message to the production receiver.
         * @param message payload for the graphics listener
         * @throws IOException if receiving the message fails
         */
        private void send(byte[] message) throws IOException {
            receive(ByteBuffer.allocate(message.length + 2).put((byte) 0x30).put((byte) 7).put(message).array());
        }

        /**
         * Handles a graphics channel PDU from the peer.
         * @param pdu DVC packet before static-channel framing
         * @throws IOException if the packet is refused
         */
        private void receive(byte[] pdu) throws IOException {
            var chunk = ByteBuffer.allocate(8 + pdu.length).order(ByteOrder.LITTLE_ENDIAN);
            channels.receive(chunk.putInt(pdu.length).putInt(3).put(pdu).array());
        }

        /** {@inheritDoc} */
        @Override
        public void close() {
            channels.close();
        }
    }
}
