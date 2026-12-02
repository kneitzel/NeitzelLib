package de.neitzel.rdp;

import java.util.Objects;
import java.util.function.Consumer;

/** Opens asynchronous direct RDP desktop sessions. */
public final class RdpClient {
    /** Utility class. */
    private RdpClient() {
    }

    /**
     * Starts a connection using the selected authentication mechanism and JVM TLS trust settings.
     * The listener runs on the protocol worker and may receive events before this method returns.
     * @param options endpoint, temporary credentials, keyboard and desktop settings
     * @param listener recipient of ordered session notifications
     * @return a closeable handle for this attempt
     */
    public static RdpSession connect(RdpOptions options, Consumer<RdpEvent> listener) {
        return SessionConnection.start(options, new DesktopProtocol(), listener);
    }

    /**
     * Requests the non-AVC graphics pipeline with a 32-bit desktop. Use the classic
     * connection method for endpoints requiring legacy bitmap output.
     * @param options endpoint, temporary credentials, keyboard and desktop settings
     * @param listener recipient of ordered session notifications on the protocol worker
     * @return a closeable handle for this attempt
     */
    public static RdpSession connectGraphics(RdpOptions options, Consumer<RdpEvent> listener) {
        return SessionConnection.start(options, new DesktopProtocol(true), listener);
    }

    /**
     * Offers H.264 AVC420 with the RDPGFX 8.1 small-cache profile.
     * The server can select baseline graphics and leave the decoder unused.
     * @param options endpoint, temporary credentials, keyboard and desktop settings
     * @param decoder supplies a decoder when a surface receives its first AVC420 update
     * @param listener recipient of ordered session notifications on the protocol worker
     * @return a closeable handle for this attempt
     */
    public static RdpSession connectAvc420(RdpOptions options, Avc420Decoder.Factory decoder,
                                          Consumer<RdpEvent> listener) {
        return SessionConnection.start(options,
                new DesktopProtocol(true, GraphicsChannel.Avc.AVC420, Objects.requireNonNull(decoder)), listener);
    }

    /**
     * Offers H.264 AVC444 and AVC444v2 with AVC420 and baseline graphics available as fallbacks.
     * @param options endpoint, temporary credentials, keyboard and desktop settings
     * @param decoder supplies one ordered YUV420 decoder per surface, including both AVC444 views
     * @param listener recipient of ordered session notifications on the protocol worker
     * @return a closeable handle for this attempt
     */
    public static RdpSession connectAvc444(RdpOptions options, Avc420Decoder.Factory decoder,
                                          Consumer<RdpEvent> listener) {
        return SessionConnection.start(options,
                new DesktopProtocol(true, GraphicsChannel.Avc.AVC444_V2, Objects.requireNonNull(decoder)), listener);
    }
}
