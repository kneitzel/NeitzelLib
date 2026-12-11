package de.neitzel.rdp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.BufferUnderflowException;
import java.nio.ByteOrder;
import java.security.GeneralSecurityException;
import java.util.Map;
import java.util.OptionalLong;

/** Wires the authenticated connection and client share state to the Java session. */
final class DesktopProtocol implements SessionConnection.Driver {
    /** Connection owner used by cancellation. */
    private final SecureTransport transport;
    /** Whether to negotiate the graphics pipeline. */
    private final boolean graphics;
    /** Highest H.264 variant to offer. */
    private final GraphicsChannel.Avc avc;
    /** Optional H.264 decoder factory used by the graphics pipeline. */
    private final Avc420Decoder.Factory decoder;
    /** Graphics output geometry when it differs from the original share. */
    private RdpEvent.Desktop graphicsGeometry;
    /** Global channel carrying active share messages, guarded by this driver. */
    private Mcs channels;
    /** Share and client capabilities for this activation, guarded by this driver. */
    private Activation share;
    /** Reader-owned framebuffer and cursor cache. */
    private DesktopUpdates desktop;
    /** Fragment assembly for fast-path output, owned by the reader. */
    private FastOutput fast;
    /** Input encoder for this share, guarded by this driver. */
    private InputEvents inputs;

    /** Creates the public client's classic desktop profile. */
    DesktopProtocol() {
        this(false);
    }

    /**
     * Selects the rendering profile for this connection.
     * @param graphics whether to enable the non-AVC graphics pipeline
     */
    DesktopProtocol(boolean graphics) {
        this(graphics, GraphicsChannel.Avc.NONE, null);
    }

    /**
     * Selects the graphics transport and the optional H.264 capabilities.
     * @param graphics whether to enable the graphics pipeline
     * @param avc highest H.264 variant to offer
     * @param decoder factory available to the negotiated graphics profile
     */
    DesktopProtocol(boolean graphics, GraphicsChannel.Avc avc, Avc420Decoder.Factory decoder) {
        this(graphics, avc, decoder, new SecureTransport());
    }

    /**
     * Configures the profile with a transport for the session.
     * @param graphics whether to enable the graphics pipeline
     * @param avc highest H.264 variant to offer
     * @param decoder negotiated decoder factory
     * @param transport transport owner used for authentication and cancellation
     */
    DesktopProtocol(boolean graphics, GraphicsChannel.Avc avc, Avc420Decoder.Factory decoder, SecureTransport transport) {
        this.graphics = graphics;
        this.avc = avc;
        this.decoder = decoder;
        this.transport = transport;
    }

    /** {@inheritDoc} */
    @Override
    public void run(RdpOptions options, SessionConnection connection) throws IOException {
        try {
            var secure = transport.authenticate(options, stage -> connection.publish(new RdpEvent.Progress(stage)));
            channels = Mcs.join(secure, options, graphics);
            channels.sendInfo(options);
            connection.publish(new RdpEvent.Progress(RdpEvent.Stage.LICENSING));
            Map<String, DynamicChannels.Listener> listeners = graphics
                    ? Map.of(GraphicsChannel.NAME, new GraphicsChannel(new GraphicsDesktop(
                            size -> graphicsReset(size, connection), connection::publish, decoder), avc))
                    : Map.of();
            try (var dynamic = new DynamicChannels(channels::sendDynamic, listeners)) {
                completeLicensing(dynamic);
                while (!Thread.currentThread().isInterrupted()) {
                    var update = channels.receiveOutput();
                    switch (update.lane()) {
                        case FAST -> {
                            requireDesktop();
                            fast.receive(update.data(), connection::publish);
                        }
                        case GLOBAL -> process(update.data(), options, connection);
                        case DYNAMIC -> dynamic.receive(update.data());
                    }
                }
            }
        } catch (GeneralSecurityException error) {
            throw new RdpFailure(RdpEvent.Reason.LOCAL_FAILURE, OptionalLong.empty(), error);
        } catch (BufferUnderflowException error) {
            throw BitmapDecoder.invalid();
        }
    }

    /**
     * Publishes a geometry change before any graphics pixels at that size.
     * @param size new graphics output size
     * @param connection session lifecycle owner
     */
    private void graphicsReset(RdpEvent.Desktop size, SessionConnection connection) {
        var previous = graphicsGeometry == null && share != null ? share.geometry : graphicsGeometry;
        graphicsGeometry = size;
        if (inputs != null && !size.equals(previous)) {
            connection.publish(new RdpEvent.Activated(size, share.unicode));
        }
    }

    /**
     * Waits for the global licensing result while servicing the static channel.
     * @param dynamic handler for intervening channel packets
     * @throws IOException if a packet is invalid or the connection closes
     */
    private void completeLicensing(DynamicChannels dynamic) throws IOException {
        var update = channels.receiveOutput();
        while (update.lane() == Mcs.Lane.DYNAMIC) {
            dynamic.receive(update.data());
            update = channels.receiveOutput();
        }
        if (update.lane() != Mcs.Lane.GLOBAL) {
            throw BitmapDecoder.invalid();
        }
        Mcs.checkLicense(update.data());
    }

    /**
     * Processes the Share Control PDUs carried in one MCS indication.
     * @param data global channel payload
     * @param options requested session settings
     * @param connection lifecycle owner
     * @throws IOException if a share message is invalid
     */
    private void process(byte[] data, RdpOptions options, SessionConnection connection) throws IOException {
        var packet = little(ByteBuffer.wrap(data));
        while (packet.hasRemaining()) {
            int start = packet.position();
            int length = u16(packet);
            int type = u16(packet) & 15;
            int source = u16(packet);
            if (length < 6 || start + length > packet.limit()) {
                throw BitmapDecoder.invalid();
            }
            var body = little(packet.slice(packet.position(), length - 6));
            packet.position(start + length);
            switch (type) {
                case 1 -> {
                    connection.publish(new RdpEvent.Progress(RdpEvent.Stage.ACTIVATING));
                    beginActivation(Activation.read(body, source, graphics), options);
                }
                case 6 -> {
                    connection.publish(new RdpEvent.Progress(RdpEvent.Stage.SUSPENDED));
                    suspend();
                }
                case 7 -> shareData(body, connection);
                default -> throw BitmapDecoder.invalid();
            }
        }
    }

    /**
     * Sends Confirm Active followed by the client activation finalization batch.
     * @param pending server-selected share
     * @param options client capabilities and keyboard layout
     * @throws IOException if the desktop is incompatible or a write fails
     */
    private synchronized void beginActivation(Activation pending, RdpOptions options) throws IOException {
        inputs = null;
        share = pending;
        desktop = new DesktopUpdates(share.geometry);
        fast = new FastOutput(desktop);
        channels.sendData(share.confirm(options, channels.userId()));
        sendData(31, little(ByteBuffer.allocate(4)).putShort((short) 1).putShort((short) share.source).array());
        sendData(20, little(ByteBuffer.allocate(8)).putShort((short) 4).array());
        sendData(20, little(ByteBuffer.allocate(8)).putShort((short) 1).array());
        sendData(39, little(ByteBuffer.allocate(8)).position(4).putShort((short) 3).putShort((short) 50).array());
    }

    /**
     * Dispatches activated share input, output and server status.
     * @param data Share Data Header and payload
     * @param connection lifecycle owner
     * @throws IOException for invalid output or disconnect status
     */
    private void shareData(ByteBuffer data, SessionConnection connection) throws IOException {
        int shareId = data.getInt();
        data.getShort(); // Pad and stream ID.
        data.getShort(); // Historical servers may leave uncompressedLength unused.
        int type = Byte.toUnsignedInt(data.get());
        int compressed = Byte.toUnsignedInt(data.get());
        data.getShort();
        if ((compressed & 0x20) != 0 || (share != null && shareId != share.id && type != 47)) {
            throw BitmapDecoder.invalid();
        }
        switch (type) {
            case 2 -> {
                requireDesktop();
                desktop.bitmap(data).forEach(connection::publish);
            }
            case 27 -> {
                requireDesktop();
                connection.publish(desktop.pointer(data));
            }
            case 40 -> {
                requireDesktop();
                synchronized (this) {
                    inputs = new InputEvents();
                }
                var geometry = graphicsGeometry == null ? share.geometry : graphicsGeometry;
                connection.publish(new RdpEvent.Activated(geometry, share.unicode));
                write(new RdpInput.Toggles(false, false, false, false));
                if (share.refresh) {
                    var area = little(ByteBuffer.allocate(12)).putInt(1).putInt(0)
                            .putShort((short) (geometry.width() - 1))
                            .putShort((short) (geometry.height() - 1));
                    sendData(33, area.array());
                }
            }
            case 47 -> {
                long code = Integer.toUnsignedLong(data.getInt());
                if (code != 0) {
                    throw new RdpFailure(RdpEvent.Reason.SERVER_DISCONNECTED, OptionalLong.of(code), null);
                }
            }
            case 20, 31, 34, 38, 41, 54 -> { /* Control and informational PDUs use the same share. */ }
            default -> throw BitmapDecoder.invalid();
        }
    }

    /**
     * Requires an allocated framebuffer and share.
     * @throws IOException if output arrives without a negotiated desktop
     */
    private void requireDesktop() throws IOException {
        if (desktop == null) {
            throw BitmapDecoder.invalid();
        }
    }

    /** Drops pending share state while Windows deactivates the desktop. */
    private synchronized void suspend() {
        inputs = null;
        desktop = null;
        fast = null;
        share = null;
    }

    /** {@inheritDoc} */
    @Override
    public synchronized void write(RdpInput input) throws IOException {
        if (inputs != null) {
            sendData(28, inputs.encode(input));
        }
    }

    /**
     * Writes one slow-path Share Data PDU on the global channel.
     * @param type secondary PDU type
     * @param body wire payload
     * @throws IOException if writing fails
     */
    private void sendData(int type, byte[] body) throws IOException {
        int length = 18 + body.length;
        var data = little(ByteBuffer.allocate(length));
        data.putShort((short) length).putShort((short) 0x17).putShort((short) channels.userId());
        data.putInt(share.id).put((byte) 0).put((byte) 1).putShort((short) (length - 14));
        data.put((byte) type).put((byte) 0).putShort((short) 0).put(body);
        channels.sendData(data.array());
    }

    /** {@inheritDoc} */
    @Override
    public void abort() {
        try {
            transport.close();
        } catch (IOException ignored) {
            // Terminal outcome has already been selected.
        }
    }

    /**
     * Reads an unsigned 16-bit value from the wire buffer.
     * @param buffer wire data
     * @return unsigned 16-bit field
     */
    private static int u16(ByteBuffer buffer) {
        return Short.toUnsignedInt(buffer.getShort());
    }

    /**
     * Sets the wire buffer's byte order for little-endian fields.
     * @param buffer wire data
     * @return little-endian wrapper
     */
    private static ByteBuffer little(ByteBuffer buffer) {
        return buffer.order(ByteOrder.LITTLE_ENDIAN);
    }

    /** A negotiated share and the subset of capabilities this client implements. */
    static final class Activation {
        /** RDP share ID. */
        private final int id;
        /** Server's channel ID for Synchronize. */
        private final int source;
        /** Accepted bitmap depth. */
        private final int depth;
        /** Active desktop geometry. */
        private final RdpEvent.Desktop geometry;
        /** Whether the server accepts Unicode input. */
        private final boolean unicode;
        /** Whether the server accepts Refresh Rect. */
        private final boolean refresh;

        /**
         * Stores the part of Demand Active used by this profile.
         * @param id share ID
         * @param source server user ID
         * @param depth negotiated color depth
         * @param geometry desktop dimensions
         * @param unicode server Unicode input support
         * @param refresh server Refresh Rect support
         */
        private Activation(int id, int source, int depth, RdpEvent.Desktop geometry, boolean unicode, boolean refresh) {
            this.id = id;
            this.source = source;
            this.depth = depth;
            this.geometry = geometry;
            this.unicode = unicode;
            this.refresh = refresh;
        }

        /**
         * Validates Demand Active and extracts the negotiated bitmap and input settings.
         * @param body Share Control body
         * @param source server's MCS ID
         * @param graphics whether a 32 bpp graphics listener is available
         * @return negotiated share
         * @throws IOException if the server advertises an incompatible desktop
         */
        static Activation read(ByteBuffer body, int source, boolean graphics) throws IOException {
            int shareId = body.getInt();
            int descriptor = u16(body);
            int combined = u16(body);
            if (descriptor + combined + 4 != body.remaining() || combined < 4) {
                throw BitmapDecoder.invalid();
            }
            body.position(body.position() + descriptor);
            int count = u16(body);
            body.getShort();
            int depth = 0;
            int width = 0;
            int height = 0;
            boolean unicode = false;
            boolean refresh = false;
            for (int i = 0; i < count; i++) {
                int type = u16(body);
                int bytes = u16(body) - 4;
                if (bytes < 0 || bytes > body.remaining() - 4) {
                    throw BitmapDecoder.invalid();
                }
                int position = body.position();
                if (type == 1 && bytes >= 20) {
                    refresh = body.get(position + 18) != 0;
                } else if (type == 2 && bytes >= 24) {
                    depth = u16(body);
                    body.position(position + 8);
                    width = u16(body);
                    height = u16(body);
                } else if (type == 13 && bytes >= 2) {
                    unicode = (u16(body) & 0x0010) != 0;
                }
                body.position(position + bytes);
            }
            if (body.remaining() != 4) {
                throw BitmapDecoder.invalid();
            }
            boolean supportedDepth = depth == 16 || depth == 24 || (graphics && depth == 32);
            if (!supportedDepth || width < 1 || height < 1 || (long) width * height > BitmapDecoder.MAX_PIXELS) {
                throw new RdpFailure(RdpEvent.Reason.INCOMPATIBLE_DESKTOP, OptionalLong.empty(), null);
            }
            return new Activation(shareId, source, depth, new RdpEvent.Desktop(width, height), unicode, refresh);
        }

        /**
         * Encodes Confirm Active with the mandatory capability families and supported values.
         * @param options client settings
         * @param user joined user channel ID
         * @return Share Control PDU
         */
        byte[] confirm(RdpOptions options, int user) {
            var general = capability(1, 24);
            general.putShort((short) 4).putShort((short) 7).putShort((short) 0x0200)
                    .position(14).putShort((short) 0x0405);
            var bitmap = capability(2, 28);
            bitmap.putShort((short) depth).putShort((short) 1).putShort((short) 1).putShort((short) 1)
                    .putShort((short) geometry.width()).putShort((short) geometry.height())
                    .position(18).putShort((short) 1).putShort((short) 1).position(24).putShort((short) 1);
            var order = capability(3, 88);
            order.position(24).putShort((short) 1).putShort((short) 20).position(30)
                    .putShort((short) 1).position(34).putShort((short) 0x000a);
            var pointer = capability(8, 10);
            pointer.putShort((short) 1).putShort((short) DesktopUpdates.POINTER_CACHE);
            var input = capability(13, 88);
            input.putShort((short) (unicode ? 0x11 : 1)).putShort((short) 0).putInt(Mcs.layout(options))
                    .putInt(4).putInt(0).putInt(12);
            ByteBuffer[] capabilities = {general, bitmap, order, capability(19, 40), pointer, input,
                capability(15, 8), capability(16, 52), capability(17, 12), capability(20, 8), capability(12, 8),
                capability(9, 8).putShort((short) 0).putShort((short) 0),
                capability(14, 8).putShort((short) 1),
                capability(5, 12).putShort((short) 0).putShort((short) 0).putShort((short) 2).putShort((short) 2),
                capability(10, 8).putShort((short) 6), capability(7, 12),
                capability(26, 8).putInt(FastOutput.MAX_UPDATE)};
            int combined = 4;
            for (var entry : capabilities) {
                combined += entry.capacity();
            }
            byte[] descriptor = {'R', 'D', 'P', 0};
            int total = 16 + descriptor.length + combined;
            var result = little(ByteBuffer.allocate(total));
            result.putShort((short) total).putShort((short) 0x13).putShort((short) user);
            result.putInt(id).putShort((short) 0x03ea).putShort((short) descriptor.length)
                    .putShort((short) combined).put(descriptor);
            result.putShort((short) capabilities.length).putShort((short) 0);
            for (var entry : capabilities) {
                result.put(entry.array());
            }
            return result.array();
        }

        /**
         * Allocates a capability record and writes its type and wire length.
         * @param type capability type
         * @param size capability size including the header
         * @return zero-initialized capability positioned at the payload
         */
        private static ByteBuffer capability(int type, int size) {
            return little(ByteBuffer.allocate(size)).putShort((short) type).putShort((short) size);
        }
    }
}
