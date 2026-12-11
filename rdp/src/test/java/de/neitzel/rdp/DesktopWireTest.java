package de.neitzel.rdp;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.net.ssl.SSLSocket;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HexFormat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Known wire values for the desktop and input profile. */
class DesktopWireTest {

    /**
     * Runs the actual share driver from channel joining through activation and disconnect.
     * @throws Exception if the simulated secure session fails
     */
    @Test
    void activatesAfterLicensingAndClosesOnServerDisconnect() throws Exception {
        var demand = hex("ea03010004002600524450000200000002001c0018000100010001000005d002"
                + "0000010001000000010000000d000600100000000000");
        var control = ByteBuffer.allocate(6 + demand.length).order(ByteOrder.LITTLE_ENDIAN);
        control.putShort((short) control.capacity()).putShort((short) 0x11).putShort((short) 1002).put(demand);
        var transport = runDesktop(List.of(
                hex("80000000ff031000070000000200000004000000"), control.array(),
                shareData(40, new byte[0]), shareData(47, hex("07000000"))),
                List.of(new RdpEvent.Progress(RdpEvent.Stage.CONNECTING),
                        new RdpEvent.Progress(RdpEvent.Stage.AUTHENTICATED),
                        new RdpEvent.Progress(RdpEvent.Stage.LICENSING),
                        new RdpEvent.Progress(RdpEvent.Stage.ACTIVATING),
                        new RdpEvent.Activated(new RdpEvent.Desktop(1280, 720), true),
                        new RdpEvent.Ended(RdpEvent.Stage.ACTIVE, RdpEvent.Reason.SERVER_DISCONNECTED,
                                java.util.OptionalLong.of(7))));
        verify(transport, times(1)).close();
    }

    /**
     * Stops at refused licensing and closes the transport without activating a desktop.
     * @throws Exception if the simulated secure session fails
     */
    @Test
    void refusesLicensingAndClosesTransport() throws Exception {
        var transport = runDesktop(List.of(hex("80000000ff031000040000000100000004000000")),
                List.of(new RdpEvent.Progress(RdpEvent.Stage.CONNECTING),
                        new RdpEvent.Progress(RdpEvent.Stage.AUTHENTICATED),
                        new RdpEvent.Progress(RdpEvent.Stage.LICENSING),
                        new RdpEvent.Ended(RdpEvent.Stage.LICENSING, RdpEvent.Reason.LICENSING,
                                java.util.OptionalLong.of(4))));
        verify(transport, times(1)).close();
    }

    /**
     * Supplies real wire frames behind the secure transport's authenticated socket.
     * @param global server payloads after channel join
     * @param expected ordered public session events
     * @return transport double for ownership assertions
     * @throws Exception if the fixture cannot be initialized
     */
    private static SecureTransport runDesktop(List<byte[]> global, List<RdpEvent> expected) throws Exception {
        var wire = new ByteArrayOutputStream();
        var gcc = gccResponse();
        wire.writeBytes(ByteBuffer.allocate(7).putShort((short) 0x0300).putShort((short) (7 + gcc.length))
                .put(hex("02f080")).array());
        wire.writeBytes(gcc);
        wire.writeBytes(hex("0300000b02f0802e0000030300000f02f0803e00000303ec03ec"
                + "0300000f02f0803e00000303eb03eb"));
        for (byte[] bytes : global) {
            wire.writeBytes(ByteBuffer.allocate(14 + bytes.length).putShort((short) 0x0300)
                    .putShort((short) (14 + bytes.length)).put(hex("02f08068000203eb70"))
                    .put((byte) bytes.length).put(bytes).array());
        }
        var socket = mock(SSLSocket.class);
        when(socket.getInputStream()).thenReturn(fragmented(wire.toByteArray()));
        when(socket.getOutputStream()).thenReturn(new ByteArrayOutputStream());
        var transport = mock(SecureTransport.class);
        var options = options();
        doAnswer(call -> {
            Consumer<RdpEvent.Stage> progress = call.getArgument(1);
            progress.accept(RdpEvent.Stage.AUTHENTICATED);
            return new SecureTransport.Connected(socket, null, SecureTransport.Mode.HYBRID_EX);
        }).when(transport).authenticate(eq(options), any());
        var events = new LinkedBlockingQueue<RdpEvent>();
        try (var session = SessionConnection.start(options,
                new DesktopProtocol(false, GraphicsChannel.Avc.NONE, null, transport), events::add)) {
            for (var event : expected) {
                assertEquals(event, events.poll(5, TimeUnit.SECONDS));
            }
        }
        assertTrue(events.isEmpty());
        return transport;
    }

    /**
     * Encodes a small Share Data message for the negotiated share identifier.
     * @param type share-data type
     * @param body trailing payload
     * @return complete Share Control PDU
     */
    private static byte[] shareData(int type, byte[] body) {
        return ByteBuffer.allocate(18 + body.length).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) (18 + body.length)).putShort((short) 0x17).putShort((short) 1002)
                .putInt(0x103ea).putShort((short) 0x0100).putShort((short) 0)
                .put((byte) type).put((byte) 0).putShort((short) 0).put(body).array();
    }

    /** Creates a test instance for desktop protocol wire fixtures. */
    DesktopWireTest() {
    }

    /** Compares RFC 1320 published digest examples, including a multi-block message. */
    @Test
    void checksMd4Vectors() {
        assertArrayEquals(hex("31d6cfe0d16ae931b73c59d7e0c089c0"), Md4.digest(new byte[0]));
        assertArrayEquals(hex("a448017aaf21d8525fc10ae87aa6729d"),
                Md4.digest("abc".getBytes(StandardCharsets.US_ASCII)));
        assertArrayEquals(hex("e33b4ddc9c38f2199c3e7b164fcc0536"),
                Md4.digest("1234567890".repeat(8).getBytes(StandardCharsets.US_ASCII)));
    }

    /**
     * Rejects a capability mismatch and checks signing and sealing state with a valid challenge.
     * @throws Exception if the fixture cannot build or process the NTLM challenge
     */
    @Test
    void requiresNtlmExtendedSecurityAndBoundsTheChallenge() throws Exception {
        byte[] challenge = hex("4e544c4d53535000020000000000000000000000310208200102030405060708"
                + "0000000000000000100010003000000001000200480002000200440000000000");
        var options = options();
        try (var context = new NtlmContext(options, new char[] {'x'})) {
            assertEquals(1, ByteBuffer.wrap(context.step(new byte[0])).order(ByteOrder.LITTLE_ENDIAN).getInt(8));
            byte[] authenticate = context.step(challenge);
            assertEquals(3, ByteBuffer.wrap(authenticate).order(ByteOrder.LITTLE_ENDIAN).getInt(8));
            assertTrue(context.established());
            byte[] first = context.wrap(new byte[] {1, 2, 3});
            byte[] second = context.wrap(new byte[] {1, 2, 3});
            assertEquals(19, first.length);
            assertEquals(0, ByteBuffer.wrap(first).order(ByteOrder.LITTLE_ENDIAN).getInt(12));
            assertEquals(1, ByteBuffer.wrap(second).order(ByteOrder.LITTLE_ENDIAN).getInt(12));
            assertThrows(org.ietf.jgss.GSSException.class, () -> context.unwrap(first));
        }
        try (var context = new NtlmContext(options, new char[] {'x'})) {
            context.step(new byte[0]);
            challenge[20] &= ~0x20;
            var failure = assertThrows(RdpFailure.class, () -> context.step(challenge));
            assertEquals(RdpEvent.Reason.UNSUPPORTED_SECURITY, failure.reason);
        }
    }

    /**
     * An unnamed NTLM endpoint must send an empty client-supplied target name.
     * @throws Exception if the challenge cannot be encoded
     */
    @Test
    void encodesAnEmptyNtlmTargetNameForFingerprintOnlyTrust() throws Exception {
        var target = new RdpOptions("", 3389, "EXAMPLE", "test", () -> new char[] {'x'},
                RdpOptions.Layout.US, 1280, 720, java.time.Duration.ofSeconds(2),
                RdpOptions.Authentication.NTLM_V2, 0, "127.0.0.1", (fingerprint, trusted, subject) -> true);
        byte[] challenge = hex("4e544c4d53535000020000000000000000000000310208200102030405060708"
                + "0000000000000000100010003000000001000200480002000200440000000000");
        try (var context = new NtlmContext(target, new char[] {'x'})) {
            context.step(new byte[0]);
            var authenticate = ByteBuffer.wrap(context.step(challenge)).order(ByteOrder.LITTLE_ENDIAN);
            int ntResponseOffset = authenticate.getInt(24);
            // Skip NTProofStr and the fixed client challenge fields before the AV pairs.
            authenticate.position(ntResponseOffset + 16 + 28);
            for (int id; (id = Short.toUnsignedInt(authenticate.getShort())) != 0; ) {
                int length = Short.toUnsignedInt(authenticate.getShort());
                if (id == 9) {
                    assertEquals(0, length);
                    return;
                }
                authenticate.position(authenticate.position() + length);
            }
            throw new AssertionError("Missing NTLM target name AV pair");
        }
    }

    /**
     * Checks the protected security-mode echo and current minimal licensing result.
     * @throws Exception if the GCC or licensing fixture cannot be processed
     */
    @Test
    void parsesGccAndBaselineLicense() throws Exception {
        byte[] response = gccResponse();
        assertEquals(new Mcs.Network(1003, 0), Mcs.network(response));
        byte[] invalid = response.clone();
        int echo = HexFormat.of().formatHex(response).indexOf("010c0c00040008000b") / 2 + 8;
        invalid[echo] = 2;
        assertThrows(RdpFailure.class, () -> Mcs.network(invalid));
        byte[] request = Mcs.connectInitial(options(), 8, false);
        var bytes = HexFormat.of().formatHex(request);
        int startOfCore = bytes.indexOf("01c0d800");
        assertTrue(startOfCore >= 0);
        int earlyFlags = startOfCore / 2 + 144;
        assertEquals(1, ByteBuffer.wrap(request).order(ByteOrder.LITTLE_ENDIAN).getShort(earlyFlags));
        byte[] graphics = Mcs.connectInitial(options(), 8, true);
        var graphicsCore = ByteBuffer.wrap(graphics).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(0x103, graphicsCore.getShort(earlyFlags));
        assertEquals(0x000b, graphicsCore.getShort(earlyFlags - 2));
        Mcs.checkLicense(hex("80000000ff031000070000000200000004000000"));
        var failure = assertThrows(RdpFailure.class,
                () -> Mcs.checkLicense(hex("80000000ff031000040000000100000004000000")));
        assertEquals(RdpEvent.Reason.LICENSING, failure.reason);
        assertEquals(4, failure.serverCode.orElseThrow());
        assertEquals(RdpEvent.Reason.LICENSING,
                assertThrows(RdpFailure.class, () -> Mcs.checkLicense(hex("8000000001030400"))).reason);
    }

    /**
     * Assembles fragmented TPKT data and rejects a conflicting channel join reply.
     * @throws Exception if the fixture cannot complete the MCS channel joins
     */
    @Test
    void joinsTheUserAndIoChannels() throws Exception {
        byte[] joined = hex("0300000b02f0802e0000030300000f02f0803e00000303ec03ec"
                + "0300000f02f0803e00000303eb03eb");
        var received = ByteBuffer.allocate(7 + gccResponse().length + joined.length);
        received.putShort((short) 0x0300).putShort((short) (7 + gccResponse().length))
                .put(hex("02f080")).put(gccResponse()).put(joined);
        var outgoing = new java.io.ByteArrayOutputStream();
        assertEquals(1004, Mcs.join(fragmented(received.array()), outgoing, options(), 8, false).userId());
        assertTrue(HexFormat.of().formatHex(outgoing.toByteArray()).endsWith(
                "0300000802f080280300000c02f08038000303ec0300000c02f08038000303eb"));
        received.array()[received.capacity() - 1] = (byte) 0xec;
        assertThrows(RdpFailure.class,
                () -> Mcs.join(fragmented(received.array()), java.io.OutputStream.nullOutputStream(), options(), 8,
                        false));
    }

    /**
     * Joins the mapped carrier and keeps its traffic distinct from global and fast-path output.
     * @throws Exception if the fixture cannot complete the MCS exchange or route the channel data
     */
    @Test
    void joinsAndRoutesDynamicCarrier() throws Exception {
        byte[] response = hex("7f66440a01000201003000043a000500147c00012e14760a01010001c0004d63446e24"
                + "010c0c00040008000b000000020c0c000000000000000000030c0c00eb030100ed030000");
        assertEquals(new Mcs.Network(1003, 1005), Mcs.network(response));
        byte[] duplicate = response.clone();
        duplicate[duplicate.length - 4] = (byte) 0xeb;
        assertThrows(RdpFailure.class, () -> Mcs.network(duplicate));
        byte[] traffic = hex("0300000b02f0802e0000030300000f02f0803e00000303ec03ec"
                + "0300000f02f0803e00000303eb03eb0300000f02f0803e00000303ed03ed"
                + "0300000f02f08068000203ed7001500005aabbcc0300000f02f08068000203eb700177"
                + "0300000f02f08068000203e9700177");
        var wire = ByteBuffer.allocate(7 + response.length + traffic.length);
        wire.putShort((short) 0x0300).putShort((short) (7 + response.length))
                .put(hex("02f080")).put(response).put(traffic);
        var outgoing = new java.io.ByteArrayOutputStream();
        var mcs = Mcs.join(fragmented(wire.array()), outgoing, options(), 8, false);
        assertTrue(HexFormat.of().formatHex(outgoing.toByteArray()).contains("03c0140001000000647264796e766300"));
        assertTrue(HexFormat.of().formatHex(outgoing.toByteArray()).endsWith("0300000c02f08038000303ed"));
        var channel = mcs.receiveOutput();
        assertEquals(Mcs.Lane.DYNAMIC, channel.lane());
        assertArrayEquals(hex("50"), channel.data());
        assertEquals(Mcs.Lane.FAST, mcs.receiveOutput().lane());
        assertEquals(Mcs.Lane.GLOBAL, mcs.receiveOutput().lane());
        assertThrows(RdpFailure.class, mcs::receiveOutput);
        outgoing.reset();
        mcs.sendDynamic(hex("50000100"));
        assertArrayEquals(hex("0300001202f08064000303ed700450000100"), outgoing.toByteArray());
    }

    /**
     * Builds the server GCC response used by the wire tests.
     * @return successful server settings with the negotiated protocol request echoed
     */
    private static byte[] gccResponse() {
        return hex("7f66400a010002010030000436000500147c00012a14760a01010001c0004d63446e20"
                + "010c0c00040008000b000000020c0c000000000000000000030c0800eb030000");
    }

    /**
     * Wraps wire bytes in a stream that returns fragmented reads.
     * @param data peer bytes
     * @return a network-like stream that only returns one byte per bulk read
     */
    private static java.io.DataInputStream fragmented(byte[] data) {
        return new java.io.DataInputStream(new java.io.FilterInputStream(new java.io.ByteArrayInputStream(data)) {
            /** {@inheritDoc} */
            @Override
            public int read(byte[] bytes, int offset, int length) throws java.io.IOException {
                return super.read(bytes, offset, Math.min(1, length));
            }
        });
    }

    /**
     * Exercises padded raw source rows and overlapping rectangles in one update.
     * @throws Exception if the padded bitmap update cannot be decoded
     */
    @Test
    void decodesPaddedBottomUpRectangles() throws Exception {
        var desktop = new DesktopUpdates(new RdpEvent.Desktop(2, 2));
        var packet = little("01000200000000000100010002000200180000001000"
                + "ff000000ff0000000000ffffff000000"
                + "010000000100000001000100100000000400e0070000");
        var changes = desktop.bitmap(packet);
        assertEquals(2, changes.size());
        assertArrayEquals(new int[] {0xffff0000, 0xff00ffff, 0xff0000ff, 0xff00ff00},
                changes.getFirst().argb());
        assertEquals(1, changes.getLast().x());
        assertArrayEquals(new int[] {0xff00ff00}, changes.getLast().argb());
    }

    /**
     * Uses compressed color runs, previous-scanline references and one optional compression header.
     * @throws Exception if the valid compressed bitmap fixture cannot be decoded
     */
    @Test
    void decodesInterleavedRleAndRejectsTruncation() throws Exception {
        var desktop = new DesktopUpdates(new RdpEvent.Desktop(2, 2));
        var result = desktop.bitmap(little("01000100000000000100010002000200100001000c00"
                + "00000400040008006200f802"));
        assertArrayEquals(new int[] {0xffff0000, 0xffff0000, 0xffff0000, 0xffff0000},
                result.getFirst().argb());
        var truncated = little("01000100000000000100010002000200100001040d0032");
        assertThrows(RdpFailure.class, () -> desktop.bitmap(truncated));
        assertThrows(RdpFailure.class, () -> BitmapDecoder.decode(little("3f00f8"), 2, 2, 2, true));
    }

    /**
     * Resolves a masked pointer and its cached form, preserving hotspot and colors.
     * @throws Exception if the pointer fixture cannot be decoded
     */
    @Test
    void resolvesPointerCacheAndMasks() throws Exception {
        var desktop = new DesktopUpdates(new RdpEvent.Desktop(2, 2));
        var pointer = (RdpEvent.Pointer.Shape) desktop.pointer(little("060000000100000000000100010002000400"
                + "ff0000008000"));
        assertArrayEquals(new int[] {0xffffff}, pointer.andMask());
        assertArrayEquals(new int[] {0x0000ff}, pointer.xorRgb());
        assertEquals(pointer, desktop.pointer(little("070000000100")));
        assertEquals(new RdpEvent.Pointer.SystemPointer(false), desktop.pointer(little("0100000000000000")));
        assertThrows(RdpFailure.class, () -> desktop.pointer(little("070000001400")));
    }

    /**
     * Reassembles one split pointer update and rejects a fragment without a first packet.
     * @throws Exception if the valid fragments cannot be processed
     */
    @Test
    void reassemblesFastPathBeforeDispatch() throws Exception {
        var received = new java.util.ArrayList<RdpEvent>();
        var desktop = new DesktopUpdates(new RdpEvent.Desktop(8, 8));
        var output = new FastOutput(desktop);
        output.receive(hex("28010003"), received::add);
        output.receive(hex("38010000"), received::add);
        assertTrue(received.isEmpty());
        output.receive(hex("1802000400"), received::add);
        assertEquals(java.util.List.of(new RdpEvent.Pointer.Position(3, 4)), received);
        assertThrows(RdpFailure.class, () -> output.receive(hex("1802000400"), received::add));
    }

    /**
     * Rejects incompatible depth and advertises the required bitmap and order flags.
     * @throws Exception if the capability exchange cannot be processed
     */
    @Test
    void agreesOnlyImplementedCapabilities() throws Exception {
        String demand = "ea03010004002600524450000200000002001c0018000100010001000005d002"
                + "0000010001000000010000000d000600100000000000";
        var activation = DesktopProtocol.Activation.read(little(demand), 1002, false);
        var confirm = ByteBuffer.wrap(activation.confirm(options(), 1004)).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals(confirm.limit(), Short.toUnsignedInt(confirm.getShort()));
        assertEquals(0x13, confirm.getShort());
        assertEquals(1004, confirm.getShort());
        assertEquals(0x103ea, confirm.getInt());
        assertEquals(1002, confirm.getShort());
        int descriptor = Short.toUnsignedInt(confirm.getShort());
        int combined = Short.toUnsignedInt(confirm.getShort());
        assertEquals(descriptor + combined, confirm.remaining());
        confirm.position(confirm.position() + descriptor);
        int count = Short.toUnsignedInt(confirm.getShort());
        confirm.getShort();
        for (int i = 0; i < count; i++) {
            int start = confirm.position();
            int type = Short.toUnsignedInt(confirm.getShort());
            int length = Short.toUnsignedInt(confirm.getShort());
            if (type == 2) {
                assertEquals(1, confirm.getShort(start + 20));
                assertEquals(1, confirm.getShort(start + 24));
            } else if (type == 3) {
                assertEquals(0xa, confirm.getShort(start + 34));
                for (int j = 36; j < 68; j++) {
                    assertEquals(0, confirm.get(start + j));
                }
            }
            confirm.position(start + length);
        }
        assertEquals(0, confirm.remaining());
        var invalid = little(demand);
        invalid.putShort(20, (short) 32);
        var failure = assertThrows(RdpFailure.class, () -> DesktopProtocol.Activation.read(invalid, 1002, false));
        assertEquals(RdpEvent.Reason.INCOMPATIBLE_DESKTOP, failure.reason);
        invalid.rewind();
        var graphics = DesktopProtocol.Activation.read(invalid, 1002, true);
        var graphicsConfirm = HexFormat.of().formatHex(graphics.confirm(options(), 1004));
        assertTrue(graphicsConfirm.contains("02001c002000010001000100"));
    }

    /** Checks extended, repeated and released keys alongside Unicode and wheel input. */
    @Test
    void encodesSlowPathInput() {
        var encoder = new InputEvents();
        var key = new RdpInput.Key(0x4b, RdpInput.KeyPrefix.E0, true);
        assertArrayEquals(hex("0100000000000000040000014b000000"), encoder.encode(key));
        assertArrayEquals(hex("0100000000000000040000414b000000"), encoder.encode(key));
        assertArrayEquals(hex("0100000000000000040000814b000000"),
                encoder.encode(new RdpInput.Key(0x4b, RdpInput.KeyPrefix.E0, false)));
        assertArrayEquals(hex("020000000000000005000000e40000000000000005000080e4000000"),
                encoder.encode(new RdpInput.Text("ä")));
        assertArrayEquals(hex("01000000000000000180780200000000"), encoder.encode(new RdpInput.Wheel(120)));
        assertArrayEquals(hex("01000000000000000180880300000000"), encoder.encode(new RdpInput.Wheel(-120)));
        assertArrayEquals(hex("01000000000000000180009017002a00"),
                encoder.encode(new RdpInput.Click(23, 42, RdpInput.Button.PRIMARY, true)));
    }

    /**
     * Creates the desktop wire tests' default connection options.
     * @return default fixture options
     */
    private static RdpOptions options() {
        return new RdpOptions("example.test", 3389, "HOST", "user", () -> new char[] {'x'},
                RdpOptions.Layout.US, 1280, 720, Duration.ofSeconds(5));
    }

    /**
     * Decodes hexadecimal fixture data into a little-endian buffer.
     * @param value expected wire bytes
     * @return little-endian fixture decoder
     */
    private static ByteBuffer little(String value) {
        return ByteBuffer.wrap(hex(value)).order(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Decodes a whitespace-separated hexadecimal wire fixture.
     * @param value expected wire bytes
     * @return decoded hexadecimal value
     */
    private static byte[] hex(String value) {
        return HexFormat.of().parseHex(value);
    }
}
