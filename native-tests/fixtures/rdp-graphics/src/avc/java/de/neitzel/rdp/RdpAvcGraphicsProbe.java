package de.neitzel.rdp;

import de.neitzel.rdp.h264.JcodecAvc420;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static de.neitzel.rdp.GraphicsChannel.Command.*;
import static de.neitzel.rdp.RdpGraphicsProbe.little;
import static de.neitzel.rdp.RdpGraphicsProbe.pixel;
import static de.neitzel.rdp.RdpGraphicsProbe.require;

/** Displays real JCodec AVC420 output through the RDP wire renderer and FX attachment. */
public final class RdpAvcGraphicsProbe {
    /** Packaged copy of the repository's synthetic predictive picture sequence. */
    private static final String FRAMES = "/avc420/frames.h264";

    /** This application has no instances. */
    private RdpAvcGraphicsProbe() {
    }

    /**
     * Starts the opt-in AVC420 application and verifies that the renderer closes the decoder.
     * @param args unused program arguments
     * @throws Exception if a connection, fixture, FX call or decoder fails
     */
    public static void main(String[] args) throws Exception {
        var frames = accessUnits();
        var opened = new AtomicInteger();
        try (var decoder = new JcodecAvc420()) {
            RdpGraphicsProbe.run(() -> {
                require(opened.incrementAndGet() == 1, "The surface requested a second decoder");
                return decoder;
            }, "avc420", (peer, window) -> paint(frames, peer, window));
            require(opened.get() == 1, "The optional JCodec decoder was not used");
            try {
                decoder.decode(ByteBuffer.wrap(frames.getFirst()));
                throw new AssertionError("The closed graphics renderer left its decoder usable");
            } catch (IOException expected) {
                System.out.println("RDP graphics avc420: decoder released");
            }
        }
    }

    /**
     * Sends the three independently delimited coded pictures and checks their region masks.
     * @param frames checked-in Annex B access units
     * @param peer synthetic command source connected to the production renderer
     * @param window production FX view in a real window
     * @throws Exception if receiving an update or reading the scene fails
     */
    private static void paint(List<byte[]> frames, RdpGraphicsProbe.Peer peer, RdpGraphicsProbe.Window window)
            throws Exception {
        frame(peer, 1, frames.get(0), 0, 0, 32, 32);
        pixel(window, 25, 25, 0xff383838);
        frame(peer, 2, frames.get(1), 1, 1, 18, 19);
        pixel(window, 10, 9, 0xffdd3215);
        pixel(window, 25, 25, 0xff383838);
        frame(peer, 3, frames.get(2), 0, 17, 7, 31);
        pixel(window, 3, 23, 0xff66ddfe);
        pixel(window, 14, 14, 0xffdd3215);
        pixel(window, 25, 25, 0xff383838);
        require(peer.acks.equals(List.of(1, 2, 3)), "AVC420 frame acknowledgments " + peer.acks);
    }

    /**
     * Delivers a complete wire frame with one AVC420 rectangle.
     * @param peer graphics command sink
     * @param id sequential frame ID
     * @param annexB one H.264 access unit
     * @param left changed rectangle left edge
     * @param top changed rectangle top edge
     * @param right changed rectangle right edge
     * @param bottom changed rectangle bottom edge
     * @throws IOException if graphics rejects the synthetic update
     */
    private static void frame(RdpGraphicsProbe.Peer peer, int id, byte[] annexB,
                              int left, int top, int right, int bottom) throws IOException {
        var bitmap = little(14 + annexB.length).putInt(1)
                .putShort((short) left).putShort((short) top).putShort((short) right).putShort((short) bottom)
                .putShort((short) 0).put(annexB);
        peer.send(START_FRAME, little(8).putInt(0).putInt(id));
        peer.send(WIRE_TO_SURFACE_1, little(17 + bitmap.capacity()).putShort((short) 1).putShort((short) 11)
                .put((byte) 0x20).putLong(0).putInt(bitmap.capacity()).put(bitmap.array()));
        peer.send(END_FRAME, little(4).putInt(id));
    }

    /**
     * Reads and splits the existing synthetic Annex B stream at access unit delimiters.
     * @return the three encoded access units, in display order
     * @throws IOException if the packaged stream is missing
     */
    private static List<byte[]> accessUnits() throws IOException {
        byte[] stream;
        try (var input = RdpAvcGraphicsProbe.class.getResourceAsStream(FRAMES)) {
            if (input == null) {
                throw new IOException("Missing AVC420 fixture " + FRAMES);
            }
            stream = input.readAllBytes();
        }
        var offsets = new ArrayList<Integer>();
        for (int i = 0; i + 5 <= stream.length; i++) {
            if (stream[i] == 0 && stream[i + 1] == 0 && stream[i + 2] == 0
                    && stream[i + 3] == 1 && stream[i + 4] == 9) {
                offsets.add(i);
            }
        }
        require(offsets.size() == 3 && offsets.getFirst() == 0, "Invalid access unit count or prefix");
        offsets.add(stream.length);
        return List.of(Arrays.copyOfRange(stream, offsets.get(0), offsets.get(1)),
                Arrays.copyOfRange(stream, offsets.get(1), offsets.get(2)),
                Arrays.copyOfRange(stream, offsets.get(2), offsets.get(3)));
    }
}
