package de.neitzel.rdp;

import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.OptionalLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Uncompressed DVC negotiation and message framing over the drdynvc static channel. */
final class DynamicChannels implements AutoCloseable {
    /** Dynamic channel negotiation and routing diagnostics. */
    private static final Logger log = LoggerFactory.getLogger(DynamicChannels.class);

    /** Maximum size of an uncompressed DVC PDU, including its DVC header. */
    private static final int PDU_LIMIT = 1600;
    /** Maximum application message retained per open DVC. */
    private static final int MESSAGE_LIMIT = 32 * 1024 * 1024;
    /** Static channel header length. */
    private static final int HEADER_SIZE = 8;
    /** First fragment of one static-channel message. */
    private static final int FIRST = 1;
    /** Final fragment of one static-channel message. */
    private static final int LAST = 2;
    /** Visibility flag independent of transport framing. */
    private static final int SHOW_PROTOCOL = 0x10;
    /** Server request to suspend virtual channel traffic. */
    private static final int SUSPEND = 0x20;
    /** Server request to resume virtual channel traffic. */
    private static final int RESUME = 0x40;
    /** Retired channel flag that the receiver ignores. */
    private static final int SHADOW_PERSISTENT = 0x80;
    /** Application messages above this size use a Data First PDU. */
    private static final int SINGLE_DATA_LIMIT = 1590;
    /** Channel creation failed because no listener accepted the request. */
    private static final int STATUS_UNSUCCESSFUL = 0xc0000001;

    /** Static channel output, serialized with other MCS writes. */
    private final Sender sender;
    /** Registered listeners, each of which can own one open channel. */
    private final Map<String, Listener> listeners;
    /** Receivers and partial messages keyed by the server's 32-bit channel ID. */
    private final Map<Integer, Channel> channels = new HashMap<>();
    /** Whether the client answered the server's capabilities. */
    private boolean negotiated;
    /** Whether the server suspended the static carrier. */
    private boolean suspended;
    /** Partial static-channel PDU, shared by all dynamic channels. */
    private ByteBuffer pending;

    /**
     * Creates a DVC manager owned by the RDP reader thread.
     * @param sender writes a framed static-channel chunk on the negotiated MCS channel
     * @param listeners registered names and their receivers
     */
    DynamicChannels(Sender sender, Map<String, Listener> listeners) {
        this.sender = sender;
        this.listeners = Map.copyOf(listeners);
    }

    /**
     * Processes one static-channel chunk, dispatching only complete DVC packets.
     * @param chunk static-channel header and payload
     * @throws IOException for invalid framing or a failed channel operation
     */
    void receive(byte[] chunk) throws IOException {
        var packet = ByteBuffer.wrap(chunk).order(ByteOrder.LITTLE_ENDIAN);
        try {
            int total = packet.getInt();
            int flags = packet.getInt() & ~(SHOW_PROTOCOL | SHADOW_PERSISTENT);
            if (flags == SUSPEND || flags == RESUME) {
                if (total != 0 || packet.hasRemaining()) {
                    throw invalid();
                }
                suspended = flags == SUSPEND;
                return;
            }
            if (suspended || (flags & ~(FIRST | LAST)) != 0 || total < 1 || total > PDU_LIMIT
                    || !packet.hasRemaining()) {
                throw invalid();
            }
            if ((flags & FIRST) != 0) {
                if (pending != null || packet.remaining() > total) {
                    throw invalid();
                }
                if ((flags & LAST) != 0) {
                    if (packet.remaining() != total) {
                        throw invalid();
                    }
                    receivePdu(packet);
                    return;
                }
                pending = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN);
            }
            if (pending == null || pending.capacity() != total || packet.remaining() > pending.remaining()) {
                throw invalid();
            }
            pending.put(packet);
            boolean complete = !pending.hasRemaining();
            if (complete != ((flags & LAST) != 0)) {
                throw invalid();
            }
            if (complete) {
                var pdu = pending.flip();
                pending = null;
                receivePdu(pdu);
            }
        } catch (BufferUnderflowException failure) {
            throw invalid();
        }
    }

    /**
     * Negotiates the version or processes a command directed at a dynamic channel.
     * @param pdu one complete little-endian DVC PDU
     * @throws IOException if a message is unexpected or cannot be processed
     */
    private void receivePdu(ByteBuffer pdu) throws IOException {
        int header = Byte.toUnsignedInt(pdu.get());
        int command = header >>> 4;
        int idWidth = header & 3;
        if (command == 5) {
            if (negotiated || idWidth != 0 || pdu.get() != 0) {
                throw invalid();
            }
            int version = Short.toUnsignedInt(pdu.getShort());
            if (version < 1 || version > 3 || pdu.remaining() != (version == 1 ? 0 : 8)) {
                throw invalid();
            }
            sendPdu(new byte[] {0x50, 0, 1, 0});
            negotiated = true;
            log.debug("drdynvc: server offered version {}, negotiated version 1", version);
            return;
        }
        if (!negotiated) {
            throw invalid();
        }
        int id = readInteger(pdu, idWidth);
        switch (command) {
            case 1 -> create(pdu, id, idWidth);
            case 2, 3 -> {
                var channel = channels.get(id);
                if (channel == null) {
                    throw invalid();
                }
                channel.receive(pdu, command == 2 ? readInteger(pdu, (header >>> 2) & 3) : 0, command == 2);
            }
            case 4 -> {
                if (pdu.hasRemaining()) {
                    throw invalid();
                }
                release(id);
            }
            default -> throw invalid();
        }
    }

    /**
     * Accepts a registered listener or refuses the request without taking over its ID.
     * @param pdu remaining bytes containing the ANSI listener name
     * @param id server-assigned dynamic channel ID
     * @param idWidth encoding width echoed in the response
     * @throws IOException for an invalid name, duplicate ID or failed response
     */
    private void create(ByteBuffer pdu, int id, int idWidth) throws IOException {
        if (channels.containsKey(id) || pdu.remaining() < 2) {
            throw invalid();
        }
        byte[] name = new byte[pdu.remaining() - 1];
        pdu.get(name);
        if (pdu.get() != 0) {
            throw invalid();
        }
        for (byte character : name) {
            if (character == 0) {
                throw invalid();
            }
        }
        Listener listener = listeners.get(new String(name, StandardCharsets.ISO_8859_1));
        boolean accepted = listener != null && channels.values().stream().noneMatch(open -> open.listener == listener);
        var reply = ByteBuffer.allocate(5 + (1 << idWidth)).order(ByteOrder.LITTLE_ENDIAN);
        reply.put((byte) (0x10 | idWidth));
        writeInteger(reply, id, idWidth);
        reply.putInt(accepted ? 0 : STATUS_UNSUCCESSFUL);
        sendPdu(reply.array());
        log.debug("drdynvc: create request for channel {} accepted={}", Integer.toUnsignedLong(id), accepted);
        if (accepted) {
            var channel = new Channel(id, idWidth, listener);
            channels.put(id, channel);
            listener.opened(channel);
        }
    }

    /**
     * Sends one complete DVC PDU in a single static-channel chunk.
     * @param pdu DVC packet of at most 1,600 bytes
     * @throws IOException if sending is suspended or the transport fails
     */
    private void sendPdu(byte[] pdu) throws IOException {
        if (suspended) {
            throw invalid();
        }
        var chunk = ByteBuffer.allocate(HEADER_SIZE + pdu.length).order(ByteOrder.LITTLE_ENDIAN);
        sender.send(chunk.putInt(pdu.length).putInt(FIRST | LAST).put(pdu).array());
    }

    /**
     * Releases a channel, including any incomplete message.
     * @param id channel to release
     */
    private void release(int id) {
        var removed = channels.remove(id);
        if (removed != null) {
            removed.message = null;
            removed.listener.closed(removed);
        }
    }

    /** Releases open listeners when the desktop connection ends. */
    @Override
    public void close() {
        pending = null;
        for (int id : channels.keySet().stream().mapToInt(Integer::intValue).toArray()) {
            release(id);
        }
    }

    /**
     * Reads a DVC variable-width unsigned integer as raw bits.
     * @param packet source bytes
     * @param width DVC size code
     * @return value represented as an int
     * @throws IOException if the code is invalid
     */
    private static int readInteger(ByteBuffer packet, int width) throws IOException {
        return switch (width) {
            case 0 -> Byte.toUnsignedInt(packet.get());
            case 1 -> Short.toUnsignedInt(packet.getShort());
            case 2 -> packet.getInt();
            default -> throw invalid();
        };
    }

    /**
     * Writes an integer at its previously validated wire width.
     * @param packet target bytes
     * @param value value to encode
     * @param width DVC size code
     */
    private static void writeInteger(ByteBuffer packet, int value, int width) {
        switch (width) {
            case 0 -> packet.put((byte) value);
            case 1 -> packet.putShort((short) value);
            case 2 -> packet.putInt(value);
            default -> throw new IllegalArgumentException("Invalid DVC integer width");
        }
    }

    /**
     * Creates the protocol failure used for invalid dynamic channel messages.
     * @return an invalid dynamic channel protocol error
     */
    private static RdpFailure invalid() {
        return new RdpFailure(RdpEvent.Reason.PROTOCOL, OptionalLong.empty(), null);
    }

    /** Sends one chunk via the authenticated RDP connection. */
    @FunctionalInterface
    interface Sender {
        /**
         * Sends one encoded dynamic channel chunk to the underlying transport.
         * @param chunk complete static-channel fragment
         * @throws IOException if the transport is unavailable
         */
        void send(byte[] chunk) throws IOException;
    }

    /** An internal protocol listener, called in wire order on the RDP reader thread. */
    interface Listener {
        /**
         * Starts a channel after its creation response has been sent.
         * @param channel handle valid until the channel or session closes
         * @throws IOException if the listener cannot start
         */
        void opened(Channel channel) throws IOException;

        /**
         * Receives a complete application message.
         * @param channel current channel handle
         * @param data owned message bytes
         * @throws IOException if the message cannot be processed
         */
        void receive(Channel channel, byte[] data) throws IOException;

        /**
         * Releases listener state after the channel or session closes.
         * @param channel closed channel
         */
        void closed(Channel channel);
    }

    /** An open channel with independent message reassembly and reader-thread sends. */
    final class Channel {
        /** Server-allocated channel identifier. */
        private final int id;
        /** Wire size code for the identifier. */
        private final int idWidth;
        /** Consumer of messages for this channel. */
        private final Listener listener;
        /** Partial inbound message, or null between messages. */
        private ByteBuffer message;

        /**
         * Initializes a server-assigned dynamic channel and its listener.
         * @param id server channel ID
         * @param idWidth wire size code
         * @param listener owner of the channel
         */
        private Channel(int id, int idWidth, Listener listener) {
            this.id = id;
            this.idWidth = idWidth;
            this.listener = listener;
        }

        /**
         * Sends an application message, fragmenting the message at DVC packet boundaries.
         * @param data message to send on the reader thread
         * @throws IOException if the channel is closed, suspended, or the write fails
         */
        void send(byte[] data) throws IOException {
            if (channels.get(id) != this || data.length > MESSAGE_LIMIT) {
                throw invalid();
            }
            int idSize = 1 << idWidth;
            int offset = 0;
            if (data.length > SINGLE_DATA_LIMIT) {
                int lengthWidth = data.length <= 0xffff ? 1 : 2;
                int headerSize = 1 + idSize + (1 << lengthWidth);
                var first = ByteBuffer.allocate(Math.min(PDU_LIMIT, headerSize + data.length))
                        .order(ByteOrder.LITTLE_ENDIAN);
                first.put((byte) (0x20 | (lengthWidth << 2) | idWidth));
                writeInteger(first, id, idWidth);
                writeInteger(first, data.length, lengthWidth);
                offset = first.remaining();
                sendPdu(first.put(data, 0, offset).array());
                if (offset == data.length) {
                    return;
                }
            }
            do {
                int count = Math.min(data.length - offset, PDU_LIMIT - 1 - idSize);
                var next = ByteBuffer.allocate(1 + idSize + count).order(ByteOrder.LITTLE_ENDIAN);
                next.put((byte) (0x30 | idWidth));
                writeInteger(next, id, idWidth);
                sendPdu(next.put(data, offset, count).array());
                offset += count;
            } while (offset < data.length);
        }

        /**
         * Requests closure of this channel on the reader thread.
         * @throws IOException if the close notification cannot be sent
         */
        void close() throws IOException {
            if (channels.get(id) == this) {
                var pdu = ByteBuffer.allocate(1 + (1 << idWidth)).order(ByteOrder.LITTLE_ENDIAN);
                pdu.put((byte) (0x40 | idWidth));
                writeInteger(pdu, id, idWidth);
                sendPdu(pdu.array());
                release(id);
            }
        }

        /**
         * Delivers the next complete message or stores its new fragment.
         * @param fragment bytes from the current DVC PDU
         * @param total announced message size on data-first packets
         * @param first whether this packet announces a message size
         * @throws IOException for inconsistent fragments or downstream failure
         */
        private void receive(ByteBuffer fragment, int total, boolean first) throws IOException {
            if (first) {
                if (message != null || total < fragment.remaining() || total < 1 || total > MESSAGE_LIMIT) {
                    throw invalid();
                }
                message = ByteBuffer.allocate(total);
            }
            if (message == null) {
                byte[] data = new byte[fragment.remaining()];
                fragment.get(data);
                listener.receive(this, data);
            } else {
                if (!fragment.hasRemaining() || fragment.remaining() > message.remaining()) {
                    throw invalid();
                }
                message.put(fragment);
                if (!message.hasRemaining()) {
                    byte[] data = message.array();
                    message = null;
                    listener.receive(this, data);
                }
            }
        }
    }
}
