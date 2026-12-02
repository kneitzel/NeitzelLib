package de.neitzel.rdp;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Negotiates and dispatches server graphics messages on a dedicated dynamic channel. */
final class GraphicsChannel implements DynamicChannels.Listener {
    /** Graphics channel negotiation and dispatch diagnostics. */
    private static final Logger log = LoggerFactory.getLogger(GraphicsChannel.class);

    /** Listener name from MS-RDPEGFX §2.1. */
    static final String NAME = "Microsoft::Windows::RDS::Graphics";
    /** Client capability advertisement PDU. */
    private static final int CAPS_ADVERTISE = 0x0012;
    /** Server capability confirmation PDU. */
    private static final int CAPS_CONFIRM = 0x0013;
    /** Graphics 8.0 capability version. */
    private static final int VERSION_8 = 0x00080004;
    /** Graphics 8.1 capability version. */
    private static final int VERSION_81 = 0x00080105;
    /** First profile supporting AVC444. */
    private static final int VERSION_10 = 0x000a0002;
    /** Profile supporting AVC444v2 with an implicit 16 MiB cache. */
    private static final int VERSION_103 = 0x000a0301;
    /** Advertised 16 MiB bitmap cache limit if the server uses a cache. */
    private static final int SMALL_CACHE = 2;
    /** AVC420 flag defined specifically for graphics 8.1. */
    private static final int AVC420_ENABLED = 0x10;
    /** Server can disable all H.264 in a 10.x capability set. */
    private static final int AVC_DISABLED = 0x20;
    /** Requests the AVC444 presentation mode. */
    private static final int AVC_THINCLIENT = 0x40;
    /** Header length common to all graphics commands. */
    private static final int HEADER_SIZE = 8;
    /** Receiver of bounded command bodies in wire order. */
    private final CommandHandler commands;
    /** Highest H.264 variant implemented by this offer. */
    private final Avc offer;
    /** Per-channel bulk history, absent while closed. */
    private Zgfx bulk;
    /** Whether the server selected one of the capability sets offered on this open channel. */
    private boolean confirmed;

    /**
     * Creates a graphics channel handler with the client's AVC offer.
     * @param commands receives commands after capability confirmation
     * @param offer highest variant available to the renderer
     */
    GraphicsChannel(CommandHandler commands, Avc offer) {
        this.commands = commands;
        this.offer = offer;
    }

    /** {@inheritDoc} */
    @Override
    public void opened(DynamicChannels.Channel channel) throws IOException {
        bulk = new Zgfx();
        confirmed = false;
        // Client-to-server graphics PDUs are sent directly, without the RDP 8 bulk envelope.
        int sets = 2 + (offer.includes(Avc.AVC444) ? 1 : 0) + (offer.includes(Avc.AVC444_V2) ? 1 : 0);
        var advertise = ByteBuffer.allocate(HEADER_SIZE + 2 + sets * 12).order(ByteOrder.LITTLE_ENDIAN);
        advertise.putShort((short) CAPS_ADVERTISE).putShort((short) 0).putInt(advertise.capacity());
        advertise.putShort((short) sets);
        advertise.putInt(VERSION_8).putInt(4).putInt(SMALL_CACHE);
        advertise.putInt(VERSION_81).putInt(4)
                .putInt(SMALL_CACHE | (offer.includes(Avc.AVC420) ? AVC420_ENABLED : 0));
        if (offer.includes(Avc.AVC444)) {
            advertise.putInt(VERSION_10).putInt(4).putInt(SMALL_CACHE);
        }
        if (offer.includes(Avc.AVC444_V2)) {
            advertise.putInt(VERSION_103).putInt(4).putInt(AVC_THINCLIENT);
        }
        channel.send(advertise.array());
    }

    /** {@inheritDoc} */
    @Override
    public void receive(DynamicChannels.Channel channel, byte[] data) throws IOException {
        var message = bulk.decode(data);
        if (!message.hasRemaining()) {
            throw Zgfx.invalid();
        }
        while (message.hasRemaining()) {
            if (message.remaining() < HEADER_SIZE) {
                throw Zgfx.invalid();
            }
            int command = Short.toUnsignedInt(message.getShort());
            int flags = Short.toUnsignedInt(message.getShort());
            int length = message.getInt();
            if (flags != 0 || length < HEADER_SIZE || length - HEADER_SIZE > message.remaining()) {
                throw Zgfx.invalid();
            }
            int size = length - HEADER_SIZE;
            var body = message.slice(message.position(), size).asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN);
            message.position(message.position() + size);
            if (command == CAPS_CONFIRM) {
                if (!confirm(body)) {
                    channel.close();
                    return;
                }
            } else {
                if (!confirmed) {
                    throw Zgfx.invalid();
                }
                commands.receive(Command.fromWire(command), body, (id, payload) -> {
                    var reply = ByteBuffer.allocate(HEADER_SIZE + payload.remaining()).order(ByteOrder.LITTLE_ENDIAN);
                    reply.putShort((short) id).putShort((short) 0).putInt(reply.capacity()).put(payload);
                    channel.send(reply.array());
                });
            }
        }
    }

    /**
     * Checks that the server selected a supported capability set and flags.
     * @param body graphics capability set
     * @return whether the channel can remain open
     * @throws RdpFailure if the set is malformed or was already confirmed
     */
    private boolean confirm(ByteBuffer body) throws RdpFailure {
        if (body.remaining() < 8) {
            throw Zgfx.invalid();
        }
        int version = body.getInt();
        int size = body.getInt();
        if (size != body.remaining()) {
            throw Zgfx.invalid();
        }
        int allowed = switch (version) {
            case VERSION_8 -> SMALL_CACHE;
            case VERSION_81 -> SMALL_CACHE | (offer.includes(Avc.AVC420) ? AVC420_ENABLED : 0);
            case VERSION_10 -> offer.includes(Avc.AVC444) ? SMALL_CACHE | AVC_DISABLED : -1;
            case VERSION_103 -> offer.includes(Avc.AVC444_V2) ? AVC_THINCLIENT | AVC_DISABLED : -1;
            default -> -1;
        };
        if (allowed == -1) {
            log.debug("RDP graphics: ignoring unoffered capability version 0x{}",
                    Integer.toHexString(version));
            return true;
        }
        if (confirmed || size != 4) {
            throw Zgfx.invalid();
        }
        int flags = body.getInt();
        if ((flags & ~allowed) != 0 || (version != VERSION_103 && (flags & SMALL_CACHE) == 0)
                || (flags & (AVC_DISABLED | AVC_THINCLIENT)) == (AVC_DISABLED | AVC_THINCLIENT)) {
            log.debug("RDP graphics: closing channel after unoffered capability flags 0x{}",
                    Integer.toHexString(flags));
            return false;
        }
        log.debug("RDP graphics: confirmed version 0x{} and flags 0x{}",
                Integer.toHexString(version), Integer.toHexString(flags));
        confirmed = true;
        var selected = switch (version) {
            case VERSION_81 -> (flags & AVC420_ENABLED) != 0 ? Avc.AVC420 : Avc.NONE;
            case VERSION_10 -> (flags & AVC_DISABLED) == 0 ? Avc.AVC444 : Avc.NONE;
            case VERSION_103 -> (flags & AVC_DISABLED) == 0 ? Avc.AVC444_V2 : Avc.NONE;
            default -> Avc.NONE;
        };
        commands.avc(selected);
        return true;
    }

    /** {@inheritDoc} */
    @Override
    public void closed(DynamicChannels.Channel channel) {
        bulk = null;
        confirmed = false;
        commands.closed();
    }

    /** Next protocol layer, called on the reader thread with a bounded read-only PDU body. */
    @FunctionalInterface
    interface CommandHandler {
        /**
         * Delivers an incoming graphics command with its bounded payload and response channel.
         * @param command recognized server command
         * @param body command payload without its header
         * @param output writer for responses on this channel
         * @throws IOException if the command cannot be handled by the selected desktop profile
         */
        void receive(Command command, ByteBuffer body, Output output) throws IOException;

        /**
         * Receives the AVC profile selected during capability negotiation.
         * @param selected highest allowed H.264 variant
         */
        default void avc(Avc selected) {
        }

        /** Releases renderer state owned by the channel. */
        default void closed() {
        }
    }

    /** Ordered H.264 capabilities, each including the earlier codecs. */
    enum Avc {
        /** No AVC codecs negotiated. */
        NONE,
        /** AVC420 only. */
        AVC420,
        /** AVC420 and AVC444. */
        AVC444,
        /** AVC420, AVC444 and AVC444v2. */
        AVC444_V2;

        /**
         * Checks whether this negotiated profile includes the requested AVC codec.
         * @param codec required H.264 capability
         * @return whether the codec is available in this profile
         */
        boolean includes(Avc codec) {
            return compareTo(codec) >= 0;
        }
    }

    /** Writes a client command on the current graphics channel. */
    @FunctionalInterface
    interface Output {
        /**
         * Sends a graphics command over the negotiated transport.
         * @param id client command identifier
         * @param body command payload without its header
         * @throws IOException if the channel cannot write the reply
         */
        void send(int id, ByteBuffer body) throws IOException;
    }

    /** Graphics commands that a server can send after negotiation. */
    enum Command {
        /** Encoded bitmap updates with a destination rectangle. */
        WIRE_TO_SURFACE_1,
        /** Encoded surface updates with an encoding context. */
        WIRE_TO_SURFACE_2,
        /** Delete a surface's encoding context. */
        DELETE_ENCODING_CONTEXT,
        /** Fill surface rectangles with a color. */
        SOLID_FILL,
        /** Copy pixels from one surface to another. */
        SURFACE_TO_SURFACE,
        /** Copy surface pixels to the bitmap cache. */
        SURFACE_TO_CACHE,
        /** Copy cached bitmap pixels to a surface. */
        CACHE_TO_SURFACE,
        /** Remove a bitmap cache entry. */
        EVICT_CACHE_ENTRY,
        /** Create a graphics surface. */
        CREATE_SURFACE,
        /** Delete a graphics surface. */
        DELETE_SURFACE,
        /** Begin a graphics frame. */
        START_FRAME,
        /** End a graphics frame. */
        END_FRAME,
        /** Reset the graphics desktop and monitor layout. */
        RESET_GRAPHICS,
        /** Map a surface to desktop output. */
        MAP_SURFACE_TO_OUTPUT,
        /** Confirm imports from persistent bitmap cache. */
        CACHE_IMPORT_REPLY,
        /** Map a surface to an application window. */
        MAP_SURFACE_TO_WINDOW,
        /** Map a surface to a scaled desktop area. */
        MAP_SURFACE_TO_SCALED_OUTPUT,
        /** Map a surface to a scaled window. */
        MAP_SURFACE_TO_SCALED_WINDOW;

        /**
         * Looks up the graphics command identified by its wire value.
         * @param id server PDU identifier
         * @return recognized server command
         * @throws RdpFailure for an unknown or client-only command
         */
        private static Command fromWire(int id) throws RdpFailure {
            return switch (id) {
                case 0x01 -> WIRE_TO_SURFACE_1;
                case 0x02 -> WIRE_TO_SURFACE_2;
                case 0x03 -> DELETE_ENCODING_CONTEXT;
                case 0x04 -> SOLID_FILL;
                case 0x05 -> SURFACE_TO_SURFACE;
                case 0x06 -> SURFACE_TO_CACHE;
                case 0x07 -> CACHE_TO_SURFACE;
                case 0x08 -> EVICT_CACHE_ENTRY;
                case 0x09 -> CREATE_SURFACE;
                case 0x0a -> DELETE_SURFACE;
                case 0x0b -> START_FRAME;
                case 0x0c -> END_FRAME;
                case 0x0e -> RESET_GRAPHICS;
                case 0x0f -> MAP_SURFACE_TO_OUTPUT;
                case 0x11 -> CACHE_IMPORT_REPLY;
                case 0x15 -> MAP_SURFACE_TO_WINDOW;
                case 0x17 -> MAP_SURFACE_TO_SCALED_OUTPUT;
                case 0x18 -> MAP_SURFACE_TO_SCALED_WINDOW;
                default -> throw Zgfx.invalid();
            };
        }
    }
}
