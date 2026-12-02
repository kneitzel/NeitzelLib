package de.neitzel.rdp;

import java.io.ByteArrayOutputStream;
import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.function.Consumer;

/** Fast-path envelope for the same classic bitmap and pointer updates used by slow-path output. */
final class FastOutput {
    /** Maximum assembled payload declared in the multifragment capability. */
    static final int MAX_UPDATE = 1 << 20;
    /** Bitmap and pointer state for this activation. */
    private final DesktopUpdates desktop;
    /** Pending fragmented update, if any. */
    private ByteArrayOutputStream fragments;
    /** Update code for the pending fragments. */
    private int fragmentedCode;

    /**
     * Routes output to the current desktop's classic decoders.
     * @param desktop active desktop
     */
    FastOutput(DesktopUpdates desktop) {
        this.desktop = desktop;
    }

    /**
     * Receives an authenticated, unencrypted-by-RDP fast-path packet.
     * @param bytes packet body after the fast-path header
     * @param connection recipient of resolved updates
     * @throws RdpFailure if lengths, fragments or update codes are invalid
     */
    void receive(byte[] bytes, Consumer<RdpEvent> connection) throws RdpFailure {
        try {
            var input = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
            while (input.hasRemaining()) {
                int header = Byte.toUnsignedInt(input.get());
                int code = header & 15;
                int fragmentation = (header >>> 4) & 3;
                int compression = header >>> 6;
                if (compression != 0 && (compression != 2 || (input.get() & 0x20) != 0)) {
                    throw BitmapDecoder.invalid();
                }
                int length = Short.toUnsignedInt(input.getShort());
                if (length > input.remaining()) {
                    throw BitmapDecoder.invalid();
                }
                byte[] update = new byte[length];
                input.get(update);
                accept(code, fragmentation, update, connection);
            }
        } catch (BufferUnderflowException error) {
            throw BitmapDecoder.invalid();
        }
    }

    /**
     * Reassembles consecutive fragments of a single update.
     * @param code wire update code
     * @param flag single, first, next or last fragment
     * @param payload fragment content
     * @param connection destination for resolved output
     * @throws RdpFailure if the sequence or content is invalid
     */
    private void accept(int code, int flag, byte[] payload, Consumer<RdpEvent> connection) throws RdpFailure {
        if (flag == 0) {
            if (fragments != null) {
                throw BitmapDecoder.invalid();
            }
            dispatch(code, payload, connection);
            return;
        }
        if (flag == 2) {
            if (fragments != null) {
                throw BitmapDecoder.invalid();
            }
            fragments = new ByteArrayOutputStream(payload.length);
            fragmentedCode = code;
        }
        if (fragments == null || code != fragmentedCode || payload.length > MAX_UPDATE - fragments.size()) {
            throw BitmapDecoder.invalid();
        }
        fragments.writeBytes(payload);
        if (flag == 1) {
            byte[] complete = fragments.toByteArray();
            fragments = null;
            dispatch(code, complete, connection);
        }
    }

    /**
     * Dispatches a complete bitmap, pointer or synchronize update.
     * @param code fast-path update code
     * @param data update payload
     * @param connection recipient of resolved events
     * @throws RdpFailure if the peer sends an unsupported update
     */
    private void dispatch(int code, byte[] data, Consumer<RdpEvent> connection) throws RdpFailure {
        switch (code) {
            case 1 -> desktop.bitmap(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)).forEach(connection);
            case 3 -> {
                if (data.length != 0 && data.length != 2) {
                    throw BitmapDecoder.invalid();
                }
            }
            case 5, 6 -> {
                if (data.length != 0) {
                    throw BitmapDecoder.invalid();
                }
                connection.accept(new RdpEvent.Pointer.SystemPointer(code == 6));
            }
            case 8, 9, 10 -> {
                int slowType = code == 8 ? 3 : code == 9 ? 6 : 7;
                var wrapped = ByteBuffer.allocate(4 + data.length).order(ByteOrder.LITTLE_ENDIAN)
                        .putShort((short) slowType).putShort((short) 0).put(data);
                connection.accept(desktop.pointer(wrapped.flip()));
            }
            default -> throw BitmapDecoder.invalid();
        }
    }
}
