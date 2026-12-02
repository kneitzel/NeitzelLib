package de.neitzel.rdp;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.OptionalLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** MCS and GCC exchange for one RDP desktop and its dynamic channel carrier. */
final class Mcs {
    /** MCS channel negotiation and traffic diagnostics. */
    private static final Logger log = LoggerFactory.getLogger(Mcs.class);

    /** GCC T.124 identifier in its aligned PER representation. */
    private static final byte[] GCC = hex("000500147c0001");
    /** Conference Create Request for the fixed RDP conference name and client H.221 key. */
    private static final byte[] GCC_REQUEST = hex("000800100001c00044756361");
    /** MCS selectors and target, minimum and maximum domain parameters from the RDP profile. */
    private static final byte[] DOMAIN_PARAMETERS = hex(
            "0401010401010101ff"
            + "30190201220201020201000201010201000201010202ffff020102"
            + "301902010102010102010102010102010002010102020420020102"
            + "301c0202ffff0202fc170202ffff0201010201000201010202ffff020102");
    /** Client security for TLS and a single uncompressed drdynvc static channel. */
    private static final byte[] CLIENT_BLOCKS = hex(
            "02c00c00000000000000000003c0140001000000647264796e76630000000080");

    /** Authenticated inbound TLS stream. */
    private final DataInputStream input;
    /** Authenticated outbound TLS stream. */
    private final OutputStream output;
    /** Assigned global I/O channel. */
    private final int ioChannel;
    /** Assigned drdynvc channel, or zero when absent. */
    private final int dynamicChannel;
    /** MCS UserId offset from the PER minimum of 1001. */
    private final int userOffset;

    /**
     * Owns the channels used after the basic settings exchange.
     * @param input TLS input stream
     * @param output TLS output stream
     * @param network server channel assignments
     * @param userOffset encoded user ID
     */
    private Mcs(DataInputStream input, OutputStream output, Network network, int userOffset) {
        this.input = input;
        this.output = output;
        this.ioChannel = network.global();
        this.dynamicChannel = network.dynamic();
        this.userOffset = userOffset;
    }

    /**
     * Exchanges settings and joins the user, I/O and available static channel.
     * @param transport authenticated secure transport
     * @param options desktop and keyboard settings
     * @param graphics whether a graphics listener will be available
     * @return joined channels, ready to send Client Info
     * @throws IOException for an invalid response or connection failure
     */
    static Mcs join(SecureTransport.Connected transport, RdpOptions options, boolean graphics) throws IOException {
        int selectedProtocol = transport.mode() == SecureTransport.Mode.HYBRID_EX ? 8 : 2;
        return join(new DataInputStream(transport.socket().getInputStream()),
                transport.socket().getOutputStream(), options, selectedProtocol, graphics);
    }

    /**
     * Exchanges the MCS packets on the authenticated byte streams.
     * @param input TLS input
     * @param output TLS output
     * @param options desktop and keyboard settings
     * @param selectedProtocol peer selection to repeat under TLS
     * @param graphics whether a graphics listener will be available
     * @return the negotiated channels
     * @throws IOException if a reply is malformed or the transport fails
     */
    static Mcs join(DataInputStream input, OutputStream output, RdpOptions options, int selectedProtocol,
                    boolean graphics)
            throws IOException {
        send(output, connectInitial(options, selectedProtocol, graphics));
        var network = network(receive(input));
        send(output, hex("0401000100"));
        send(output, hex("28"));
        var attached = receive(input);
        if (attached.length != 4 || attached[0] != 0x2e || attached[1] != 0) {
            throw protocolError();
        }
        int userOffset = Short.toUnsignedInt(ByteBuffer.wrap(attached).getShort(2));
        int userId = userOffset + 1001;
        if (userId > 65535 || network.global() == userId || network.dynamic() == userId) {
            throw protocolError();
        }
        joinChannel(input, output, userOffset, userId);
        joinChannel(input, output, userOffset, network.global());
        if (network.dynamic() != 0) {
            joinChannel(input, output, userOffset, network.dynamic());
            log.debug("Joined drdynvc on MCS channel {}", network.dynamic());
        }
        return new Mcs(input, output, network, userOffset);
    }

    /**
     * Encodes the client Connect-Initial and embedded GCC request.
     * @param options desktop settings
     * @param selectedProtocol peer selection to repeat under TLS
     * @param graphics whether to announce dynamic graphics support
     * @return the MCS payload for X.224
     */
    static byte[] connectInitial(RdpOptions options, int selectedProtocol, boolean graphics) {
        var core = little(new byte[216]);
        core.putShort((short) 0xc001).putShort((short) 216).putInt(0x00080004);
        core.putShort((short) options.width()).putShort((short) options.height());
        core.putShort((short) 0xca01).putShort((short) 0xaa03).putInt(layout(options)).putInt(0);
        core.put("NeitzelLib".getBytes(StandardCharsets.UTF_16LE)).position(56);
        core.putInt(4).putInt(0).putInt(12).position(132);
        core.putShort((short) 0xca04).putShort((short) 1).putInt(0);
        // Graphics sessions request 32 bpp, with the required 24 bpp highColorDepth fallback.
        core.putShort((short) 24).putShort((short) (graphics ? 0x000b : 0x0003))
                .putShort((short) (graphics ? 0x0103 : 0x0001));
        core.position(212).putInt(selectedProtocol);
        byte[] conference = combine(GCC_REQUEST, perLength(core.capacity() + CLIENT_BLOCKS.length),
                core.array(), CLIENT_BLOCKS);
        byte[] gcc = combine(GCC, perLength(conference.length), conference);
        return combine(hex("7f"), Der.encode(0x65, DOMAIN_PARAMETERS, Der.encode(4, gcc)));
    }

    /**
     * Reads a server Connect-Response and validates its protected echo and channel assignments.
     * @param response MCS response message
     * @return the assigned MCS channels
     * @throws IOException if the response or protected data is invalid
     */
    static Network network(byte[] response) throws IOException {
        var packet = new Der(response);
        expect(packet, 0x7f);
        var outer = packet.nested(0x66);
        packet.end();
        if (!Arrays.equals(Der.read(outer, 10), new byte[] {0})) {
            throw protocolError();
        }
        Der.read(outer, 2);
        Der.read(outer, 0x30);
        byte[] gccBytes = Der.read(outer, 4);
        outer.end();
        var gcc = new Der(gccBytes);
        if (!Arrays.equals(gcc.readNBytes(GCC.length), GCC)) {
            throw protocolError();
        }
        readLength(gcc); // The outer T.124 connectPDU length is ignored by RDP.
        expect(gcc, 0x14);
        gcc.readUnsignedShort(); // Conference node ID.
        int tagBytes = readLength(gcc);
        gcc.skipNBytes(tagBytes);
        expect(gcc, 0); // Conference creation succeeded.
        if (!Arrays.equals(gcc.readNBytes(7), hex("01c0004d63446e"))) {
            throw protocolError();
        }
        int blockLength = readLength(gcc);
        if (blockLength != gcc.available()) {
            throw protocolError();
        }
        var blocks = little(gcc.readNBytes(blockLength));
        Network network = null;
        boolean coreSeen = false;
        boolean securitySeen = false;
        while (blocks.remaining() >= 4) {
            int type = Short.toUnsignedInt(blocks.getShort());
            int length = Short.toUnsignedInt(blocks.getShort());
            if (length < 4 || length - 4 > blocks.remaining()) {
                throw protocolError();
            }
            int next = blocks.position() + length - 4;
            switch (type) {
                case 0x0c01 -> {
                    if (coreSeen || length < 12 || blocks.getInt(blocks.position() + 4) != 11) {
                        throw protocolError();
                    }
                    coreSeen = true;
                }
                case 0x0c02 -> {
                    if (securitySeen || length != 12 || blocks.getLong(blocks.position()) != 0) {
                        throw protocolError();
                    }
                    securitySeen = true;
                }
                case 0x0c03 -> {
                    if (network != null || (length != 8 && length != 12)) {
                        throw protocolError();
                    }
                    int global = Short.toUnsignedInt(blocks.getShort());
                    int count = Short.toUnsignedInt(blocks.getShort());
                    int dynamic = length == 12 ? Short.toUnsignedInt(blocks.getShort()) : 0;
                    if (global < 1001 || count != (length - 8) / 4
                            || (count == 1 && (dynamic < 1001 || dynamic == global))) {
                        throw protocolError();
                    }
                    network = new Network(global, dynamic);
                }
                default -> { /* Other server data blocks use the shared length header. */ }
            }
            blocks.position(next);
        }
        if (blocks.hasRemaining() || network == null || !coreSeen || !securitySeen) {
            throw protocolError();
        }
        return network;
    }

    /**
     * Joins one negotiated MCS channel and verifies the returned IDs.
     * @param input authenticated peer stream
     * @param output authenticated outbound stream
     * @param initiator encoded user ID
     * @param channel requested channel
     * @throws IOException for a rejected or mismatched join
     */
    private static void joinChannel(DataInputStream input, OutputStream output, int initiator, int channel)
            throws IOException {
        send(output, ByteBuffer.allocate(5).put((byte) 0x38).putShort((short) initiator)
                .putShort((short) channel).array());
        var reply = ByteBuffer.wrap(receive(input));
        if (reply.remaining() != 8 || reply.get() != 0x3e || reply.get() != 0
                || Short.toUnsignedInt(reply.getShort()) != initiator
                || Short.toUnsignedInt(reply.getShort()) != channel
                || Short.toUnsignedInt(reply.getShort()) != channel) {
            throw protocolError();
        }
    }

    /**
     * Sends Client Info after CredSSP. The delegated password stays in CredSSP.
     * @param options Windows account and keyboard settings
     * @throws IOException for an invalid info field or transport error
     */
    void sendInfo(RdpOptions options) throws IOException {
        byte[] domain = options.domain().getBytes(StandardCharsets.UTF_16LE);
        byte[] user = options.user().getBytes(StandardCharsets.UTF_16LE);
        if (domain.length > 510 || user.length > 510) {
            throw protocolError();
        }
        var message = little(new byte[32 + domain.length + user.length]);
        message.putInt(0x40); // SEC_INFO_PKT, with no Standard RDP encryption.
        message.putInt(layout(options)).putInt(0x000a0133); // Unicode, mouse wheel, shell and Windows key, with audio redirection disabled.
        message.putShort((short) domain.length).putShort((short) user.length).putShort((short) 0)
                .putShort((short) 0).putShort((short) 0);
        message.put(domain).putShort((short) 0).put(user).putShort((short) 0);
        sendData(message.array());
    }

    /**
     * Parses a license error alert and recognizes the valid-client completion.
     * @param payload MCS user data beginning with the security header
     * @throws IOException if the server did not complete baseline licensing
     */
    static void checkLicense(byte[] payload) throws IOException {
        var packet = little(payload);
        if (packet.remaining() < 8 || (packet.getInt() & 0x80) == 0) {
            throw protocolError();
        }
        int type = Byte.toUnsignedInt(packet.get());
        packet.get(); // Licensing version and flags.
        int length = Short.toUnsignedInt(packet.getShort());
        if (length != payload.length - 4) {
            throw protocolError();
        }
        if (type != 0xff) {
            throw new RdpFailure(RdpEvent.Reason.LICENSING, OptionalLong.empty(), null);
        }
        if (packet.remaining() < 12) {
            throw protocolError();
        }
        long status = Integer.toUnsignedLong(packet.getInt());
        int transition = packet.getInt();
        packet.getShort(); // Blob type.
        int blobLength = Short.toUnsignedInt(packet.getShort());
        if (blobLength != packet.remaining()) {
            throw protocolError();
        }
        if (status != 7 || transition != 2) {
            throw new RdpFailure(RdpEvent.Reason.LICENSING, OptionalLong.of(status), null);
        }
    }

    /**
     * Sends one user data message to the global channel.
     * @param payload RDP data
     * @throws IOException if the message cannot be written
     */
    void sendData(byte[] payload) throws IOException {
        sendData(ioChannel, payload);
    }

    /**
     * Sends a framed static-channel chunk on the negotiated dynamic carrier.
     * @param payload channel header and chunk
     * @throws IOException if the carrier is unavailable or the write fails
     */
    void sendDynamic(byte[] payload) throws IOException {
        if (dynamicChannel == 0) {
            throw protocolError();
        }
        sendData(dynamicChannel, payload);
    }

    /**
     * Serializes data from the reader and input writer onto the TLS stream.
     * @param channel negotiated MCS channel ID
     * @param payload user data
     * @throws IOException if the message cannot be written
     */
    private synchronized void sendData(int channel, byte[] payload) throws IOException {
        byte[] header = ByteBuffer.allocate(6).put((byte) 0x64).putShort((short) userOffset)
                .putShort((short) channel).put((byte) 0x70).array();
        send(output, combine(header, perLength(payload.length), payload));
    }

    /**
     * Receives a global, static-channel or fast-path packet.
     * @return the bounded update
     * @throws IOException for malformed or incomplete output
     */
    Output receiveOutput() throws IOException {
        int header = input.readUnsignedByte();
        if (header == 3) {
            return userData(receive(input, header));
        }
        if (header != 0) {
            throw protocolError();
        }
        int first = input.readUnsignedByte();
        boolean extended = (first & 128) != 0;
        int length = extended ? ((first & 127) << 8) | input.readUnsignedByte() : first;
        int size = length - (extended ? 3 : 2);
        if (size < 3) {
            throw protocolError();
        }
        byte[] body = input.readNBytes(size);
        if (body.length != size) {
            throw new EOFException("Incomplete fast-path output");
        }
        return new Output(Lane.FAST, body);
    }

    /**
     * Separates the user payload from an MCS Send Data Indication.
     * @param message MCS message
     * @return channel and user payload
     * @throws IOException if the channel or payload is invalid
     */
    private Output userData(byte[] message) throws IOException {
        var packet = new Der(message);
        int type = packet.readUnsignedByte();
        if ((type & 0xfc) == 0x20) {
            throw new RdpFailure(RdpEvent.Reason.SERVER_DISCONNECTED, OptionalLong.empty(), null);
        }
        if (type != 0x68) {
            throw protocolError();
        }
        packet.readUnsignedShort(); // Server's user ID.
        int channel = packet.readUnsignedShort();
        Lane lane;
        if (channel == ioChannel) {
            lane = Lane.GLOBAL;
        } else if (dynamicChannel != 0 && channel == dynamicChannel) {
            lane = Lane.DYNAMIC;
        } else {
            throw protocolError();
        }
        if ((packet.readUnsignedByte() & 0x30) != 0x30) {
            throw protocolError();
        }
        int length = readLength(packet);
        if (length != packet.available()) {
            throw protocolError();
        }
        return new Output(lane, packet.readNBytes(length));
    }

    /**
     * Returns the user channel identifier established during MCS attachment.
     * @return joined user channel ID
     */
    int userId() {
        return userOffset + 1001;
    }

    /**
     * Writes one X.224 Data TPDU with a TPKT header.
     * @param output transport stream
     * @param message MCS message
     * @throws IOException for an oversized packet or write failure
     */
    private static void send(OutputStream output, byte[] message) throws IOException {
        int length = 7 + message.length;
        if (length > 65535) {
            throw protocolError();
        }
        output.write(ByteBuffer.allocate(length).putShort((short) 0x0300).putShort((short) length)
                .put(hex("02f080")).put(message).array());
        output.flush();
    }

    /**
     * Parses one bounded X.224 Data TPDU.
     * @param input transport stream
     * @return MCS message
     * @throws IOException for malformed or truncated framing
     */
    private static byte[] receive(DataInputStream input) throws IOException {
        return receive(input, input.readUnsignedByte());
    }

    /**
     * Parses a Data TPDU once its first byte has been consumed.
     * @param input transport stream
     * @param first TPKT version
     * @return payload for MCS
     * @throws IOException if framing is invalid
     */
    private static byte[] receive(DataInputStream input, int first) throws IOException {
        if (first != 3 || input.readUnsignedByte() != 0) {
            throw protocolError();
        }
        int length = input.readUnsignedShort();
        if (length < 8 || !Arrays.equals(input.readNBytes(3), hex("02f080"))) {
            throw protocolError();
        }
        byte[] body = input.readNBytes(length - 7);
        if (body.length != length - 7) {
            throw new EOFException("Incomplete X.224 Data TPDU");
        }
        return body;
    }

    /**
     * Reads the RDP profile's one- or two-octet PER length.
     * @param input encoded message
     * @return bounded length
     * @throws IOException for a fragmented length or failed read
     */
    private static int readLength(DataInputStream input) throws IOException {
        int first = input.readUnsignedByte();
        if ((first & 0xc0) == 0xc0) {
            throw protocolError();
        }
        return (first & 0x80) != 0 ? ((first & 0x3f) << 8) | input.readUnsignedByte() : first;
    }

    /**
     * Encodes a Packed Encoding Rules length determinant.
     * @param length length below the ALIGNED PER fragmentation threshold
     * @return encoded determinant
     */
    private static byte[] perLength(int length) {
        if (length < 0 || length >= 16384) {
            throw new IllegalArgumentException("MCS payload exceeds the supported PER determinant");
        }
        return length < 128 ? new byte[] {(byte) length}
                : new byte[] {(byte) (0x80 | (length >>> 8)), (byte) length};
    }

    /**
     * Maps the configured remote keyboard layout to its wire identifier.
     * @param options keyboard selection
     * @return Windows keyboard layout identifier
     */
    static int layout(RdpOptions options) {
        return options.layout() == RdpOptions.Layout.GERMAN ? 0x0407 : 0x0409;
    }

    /**
     * Verifies the next byte against an expected protocol marker.
     * @param input byte source
     * @param expected expected byte value
     * @throws IOException for a different byte or failed read
     */
    private static void expect(DataInputStream input, int expected) throws IOException {
        if (input.readUnsignedByte() != expected) {
            throw protocolError();
        }
    }

    /**
     * Wraps wire bytes in a little-endian buffer.
     * @param bytes backing array
     * @return little-endian wrapper
     */
    private static ByteBuffer little(byte[] bytes) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Concatenates the supplied byte sequences in order.
     * @param parts byte arrays to concatenate
     * @return the joined bytes
     */
    private static byte[] combine(byte[]... parts) {
        var result = ByteBuffer.allocate(Arrays.stream(parts).mapToInt(p -> p.length).sum());
        for (byte[] part : parts) {
            result.put(part);
        }
        return result.array();
    }

    /**
     * Decodes the hexadecimal representation of a wire fixture.
     * @param literal hexadecimal encoding
     * @return decoded bytes
     */
    private static byte[] hex(String literal) {
        return HexFormat.of().parseHex(literal);
    }

    /** Framing used by an inbound packet. */
    enum Lane {
        /** Share Control and licensing on the global channel. */
        GLOBAL,
        /** Graphics or pointer fast-path framing. */
        FAST,
        /** Static virtual channel carrying DVC packets. */
        DYNAMIC
    }

    /**
     * Static channel identifiers allocated for this connection.
     * @param global global I/O channel
     * @param dynamic drdynvc carrier, or zero when absent
     */
    record Network(int global, int dynamic) {
    }

    /**
     * Output received on the authenticated transport.
     * @param lane packet framing and destination
     * @param data framed payload
     */
    record Output(Lane lane, byte[] data) {
    }

    /**
     * Creates the protocol failure used for malformed MCS or RDP messages.
     * @return an invalid MCS or RDP message error
     */
    private static RdpFailure protocolError() {
        return new RdpFailure(RdpEvent.Reason.PROTOCOL, OptionalLong.empty(), null);
    }
}
