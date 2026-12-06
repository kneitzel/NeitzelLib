package de.neitzel.rdp;

import de.neitzel.fx.rdp.RdpDesktopView;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static de.neitzel.rdp.GraphicsChannel.Command.*;

/** Displays actual RDP renderer output and checks the FX/session ownership boundary. */
public final class RdpGraphicsProbe {
    /** Size of the visible square FX scene. */
    private static final int SCENE_SIZE = 128;

    /** Local limit for each network and toolkit wait. */
    private static final int WAIT_SECONDS = 10;

    /** This application has no instances. */
    private RdpGraphicsProbe() {
    }

    /**
     * Runs the graphics profile without an AVC dependency.
     * @param args unused program arguments
     * @throws Exception if a connection, FX call or fixture assertion fails
     */
    public static void main(String[] args) throws Exception {
        run(null, "baseline", RdpGraphicsProbe::baseline);
    }

    /**
     * Starts the real JavaFX view, paints a wire fixture and verifies socket cancellation.
     * @param decoder optional factory passed to the production wire renderer
     * @param mode scenario name reported on success
     * @param paint graphics scenario to dispatch off FX
     * @throws Exception if a connection, FX call or fixture assertion fails
     */
    static void run(Avc420Decoder.Factory decoder, String mode, Paint paint) throws Exception {
        var started = new CountDownLatch(1);
        Platform.startup(() -> {
            Platform.setImplicitExit(false);
            started.countDown();
        });
        try {
            require(started.await(WAIT_SECONDS, TimeUnit.SECONDS), "JavaFX did not start");
            var window = onFx(() -> {
                var stage = new Stage();
                var view = new RdpDesktopView();
                stage.setTitle("Neitzel RDP graphics " + mode);
                stage.setScene(new Scene(view, SCENE_SIZE, SCENE_SIZE));
                stage.show();
                return new Window(stage, view);
            });
            try {
                var events = new ArrayList<RdpEvent>();
                var attachment = onFx(() -> window.view.begin(RdpOptions.Layout.US, event -> {
                    require(Platform.isFxApplicationThread(), "Observer callback outside FX");
                    events.add(event);
                }));
                try (var peer = new Peer(decoder, attachment)) {
                    paint.run(peer, window);
                    var expected = new RdpEvent.Activated(new RdpEvent.Desktop(32, 32), false);
                    require(onFx(() -> events.equals(List.of(expected))), "Wrong activation at the FX observer");
                }
                onFx(() -> {
                    window.view.detach();
                    return null;
                });
                attachment.accept(new RdpEvent.Activated(new RdpEvent.Desktop(32, 32), false));
                attachment.accept(new RdpEvent.Pixels(0, 0, 1, 1, new int[] {0xffff00ff}));
                pixel(window, 8, 8, 0xff111111);
                cancelSession(window, decoder);
            } finally {
                onFx(() -> {
                    window.stage.hide();
                    return null;
                });
            }
        } finally {
            Platform.exit();
        }
        System.out.println("RDP graphics " + mode + ": window pixels, detach and socket cancellation verified");
    }

    /**
     * Applies a non-AVC graphics frame with a raw green rectangle over a solid surface.
     * @param peer synthetic command source connected to the production renderer
     * @param window real FX window showing the renderer's output
     * @throws Exception if command processing or reading the FX scene fails
     */
    private static void baseline(Peer peer, Window window) throws Exception {
        peer.send(START_FRAME, little(8).putInt(0).putInt(7));
        peer.send(SOLID_FILL, little(16).putShort((short) 1).putInt(0x001122).putShort((short) 1)
                .putShort((short) 0).putShort((short) 0).putShort((short) 32).putShort((short) 32));
        int bytes = 8 * 8 * Integer.BYTES;
        var raw = little(17 + bytes).putShort((short) 1).putShort((short) 0).put((byte) 0x20)
                .putShort((short) 8).putShort((short) 8).putShort((short) 16).putShort((short) 16).putInt(bytes);
        while (raw.hasRemaining()) {
            raw.putInt(0x007f00);
        }
        peer.send(WIRE_TO_SURFACE_1, raw);
        peer.send(END_FRAME, little(4).putInt(7));
        pixel(window, 4, 4, 0xff001122);
        pixel(window, 12, 12, 0xff007f00);
        pixel(window, 24, 24, 0xff001122);
        require(peer.acks.equals(List.of(7)), "Baseline frame acknowledgment " + peer.acks);
    }

    /**
     * Binds a real session to the view, then cancels it while its TCP peer stalls negotiation.
     * @param window actual FX window
     * @param decoder the optional AVC factory used by this probe's renderer
     * @throws Exception if setup, startup observation, cancellation or closure fails
     */
    private static void cancelSession(Window window, Avc420Decoder.Factory decoder) throws Exception {
        try (var listener = new ServerSocket(0, 1, InetAddress.getByAddress(new byte[] {127, 0, 0, 1}))) {
            listener.setSoTimeout(WAIT_SECONDS * 1000);
            var viewEvents = new LinkedBlockingQueue<RdpEvent>();
            var ended = new LinkedBlockingQueue<RdpEvent.Ended>();
            var attachment = onFx(() -> window.view.begin(RdpOptions.Layout.US, viewEvents::add));
            var options = new RdpOptions("127.0.0.1", listener.getLocalPort(), "FIXTURE", "fixture",
                    () -> { throw new AssertionError("A stalled negotiation requested a password"); },
                    RdpOptions.Layout.US, 128, 128, Duration.ofSeconds(30), RdpOptions.Authentication.NTLM_V2);
            Consumer<RdpEvent> events = event -> {
                attachment.accept(event);
                if (event instanceof RdpEvent.Ended end) {
                    ended.add(end);
                }
            };
            try (var session = decoder == null ? RdpClient.connect(options, events)
                    : RdpClient.connectAvc420(options, decoder, events);
                    var socket = listener.accept()) {
                onFx(() -> {
                    attachment.bind(session);
                    return null;
                });
                socket.setSoTimeout(WAIT_SECONDS * 1000);
                var input = new DataInputStream(socket.getInputStream());
                require(input.readUnsignedShort() == 0x0300, "Missing TPKT negotiation header");
                int length = input.readUnsignedShort();
                require(length == 19 && input.readNBytes(length - 4).length == length - 4,
                        "Incomplete RDP negotiation request");
                require(new RdpEvent.Progress(RdpEvent.Stage.CONNECTING).equals(
                        viewEvents.poll(WAIT_SECONDS, TimeUnit.SECONDS)), "Missing startup event");
                require(new RdpEvent.Progress(RdpEvent.Stage.NEGOTIATING_SECURITY).equals(
                        viewEvents.poll(WAIT_SECONDS, TimeUnit.SECONDS)), "Missing negotiation event");
                onFx(() -> {
                    window.view.detach();
                    return null;
                });
                session.close();
                require(input.read() == -1, "The released session left its TCP socket open");
                var end = ended.poll(WAIT_SECONDS, TimeUnit.SECONDS);
                require(end != null && end.stage() == RdpEvent.Stage.NEGOTIATING_SECURITY
                        && end.reason() == RdpEvent.Reason.CANCELLED, "Unexpected terminal event: " + end);
                require(session.send(new RdpInput.Move(0, 0)) == RdpSession.Submission.INACTIVE,
                        "The cancelled session still admits input");
                require(onFx(viewEvents::isEmpty), "A retired view received a terminal callback");
            }
        }
    }

    /**
     * Samples the rendered scene with one RGB rounding step of tolerance per channel.
     * @param window visible FX scene
     * @param x remote x coordinate for the 32-pixel synthetic desktop
     * @param y remote y coordinate for the 32-pixel synthetic desktop
     * @param expected reference opaque RGB value
     * @throws Exception if FX fails or the scene differs from its reference
     */
    static void pixel(Window window, int x, int y, int expected) throws Exception {
        int scale = SCENE_SIZE / 32;
        int actual = onFx(() -> window.stage.getScene().snapshot(null).getPixelReader()
                .getArgb(x * scale + scale / 2, y * scale + scale / 2));
        String mismatch = "Pixel (%d, %d): expected %08x, got %08x".formatted(x, y, expected, actual);
        require(actual >>> 24 == expected >>> 24, mismatch);
        for (int shift = 0; shift < 24; shift += 8) {
            require(Math.abs(((actual >>> shift) & 255) - ((expected >>> shift) & 255)) <= 1, mismatch);
        }
    }

    /**
     * Evaluates one bounded operation on the JavaFX Application Thread.
     * @param action operation to run
     * @param <T> result type
     * @return operation result
     * @throws Exception if posting, waiting or evaluating the operation fails
     */
    private static <T> T onFx(Callable<T> action) throws Exception {
        var result = new FutureTask<>(action);
        Platform.runLater(result);
        return result.get(WAIT_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * Allocates a little-endian fixture command buffer.
     * @param bytes command length
     * @return empty bounded wire buffer
     */
    static ByteBuffer little(int bytes) {
        return ByteBuffer.allocate(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Reports contract failures even when Java assertions are disabled.
     * @param condition expected invariant
     * @param explanation failure detail
     */
    static void require(boolean condition, String explanation) {
        if (!condition) {
            throw new AssertionError(explanation);
        }
    }

    /**
     * The Stage and its FX-thread-owned view.
     * @param stage visible window
     * @param view library component being tested
     */
    record Window(Stage stage, RdpDesktopView view) {}

    /** One scenario feeding graphics into the view. */
    @FunctionalInterface
    interface Paint {
        /**
         * Exercises the renderer and samples the actual window.
         * @param peer synthetic graphics channel command source
         * @param window rendered view
         * @throws Exception if the fixture or rendering assertion fails
         */
        void run(Peer peer, Window window) throws Exception;
    }

    /** Dispatches synthetic graphics commands to the real baseline or AVC renderer. */
    static final class Peer implements AutoCloseable {
        /** Acknowledged frame IDs in send order. */
        final List<Integer> acks = new ArrayList<>();

        /** Production renderer owned by the synthetic channel. */
        private final GraphicsDesktop renderer;

        /**
         * Resets the desktop and creates its sole mapped surface.
         * @param decoder optional AVC factory
         * @param sink asynchronous attachment to the view
         * @throws IOException if a graphics command in the initial setup fails
         */
        Peer(Avc420Decoder.Factory decoder, Consumer<RdpEvent> sink) throws IOException {
            renderer = new GraphicsDesktop(size -> sink.accept(new RdpEvent.Activated(size, false)), sink::accept,
                    decoder);
            renderer.avc(decoder == null ? GraphicsChannel.Avc.NONE : GraphicsChannel.Avc.AVC420);
            boolean ready = false;
            try {
                send(RESET_GRAPHICS, little(332).putInt(32).putInt(32).putInt(1));
                send(CREATE_SURFACE, little(7).putShort((short) 1).putShort((short) 32).putShort((short) 32)
                        .put((byte) 0x20));
                send(MAP_SURFACE_TO_OUTPUT, little(12).putShort((short) 1));
                ready = true;
            } finally {
                if (!ready) {
                    close();
                }
            }
        }

        /**
         * Delivers one wire command and captures the real renderer reply.
         * @param command the named synthetic graphics operation
         * @param body little-endian command bytes filled by the caller
         * @throws IOException if the renderer rejects the payload
         */
        void send(GraphicsChannel.Command command, ByteBuffer body) throws IOException {
            renderer.receive(command, body.rewind(), (id, reply) -> {
                require(id == 13 && reply.getInt() == 0, "Unexpected frame acknowledgment");
                acks.add(reply.getInt());
                require(reply.getInt() == acks.size() && !reply.hasRemaining(), "Wrong completed-frame count");
            });
        }

        /** Releases all production surfaces and their decoder resources. */
        @Override
        public void close() {
            renderer.closed();
        }
    }
}
