package de.neitzel.rdp;

import java.util.Objects;
import java.util.OptionalLong;

/** Ordered session notifications. Desktop and pointer data are independent of any UI toolkit. */
public sealed interface RdpEvent {

    /**
     * Desktop geometry in remote pixels.
     * @param width width in pixels
     * @param height height in pixels
     */
    record Desktop(int width, int height) {
        /** Validates the geometry against the unsigned RDP field widths.
         * @param width width in pixels
         * @param height height in pixels
         */
        public Desktop {
            if (width < 1 || width > 65535 || height < 1 || height > 65535) {
                throw new IllegalArgumentException("Invalid remote desktop dimensions");
            }
        }
    }

    /** Observable protocol milestones and the current cause of a connection deadline. */
    enum Stage {
        /** Connecting the TCP stream. */
        CONNECTING,
        /** Selecting an RDP security mode. */
        NEGOTIATING_SECURITY,
        /** Verifying the TLS peer. */
        TLS,
        /** Performing the CredSSP exchange. */
        AUTHENTICATING,
        /** Completing MCS and channel joins. */
        AUTHENTICATED,
        /** Processing the Windows licensing exchange. */
        LICENSING,
        /** Negotiating capabilities and finalizing activation. */
        ACTIVATING,
        /** Accepting input and rendering output. */
        ACTIVE,
        /** Waiting for the peer to reactivate the desktop. */
        SUSPENDED
    }

    /**
     * A milestone without desktop data. Active geometry arrives in an {@link Activated} event.
     * @param stage milestone reached
     */
    record Progress(Stage stage) implements RdpEvent {
        /** Requires a stage.
         * @param stage milestone reached
         */
        public Progress {
            Objects.requireNonNull(stage);
        }
    }

    /**
     * Starts a desktop or replaces it after reactivation. Subsequent pixels refer to this desktop.
     * @param desktop negotiated geometry
     * @param unicodeInput whether the peer accepts Unicode keyboard events
     */
    record Activated(Desktop desktop, boolean unicodeInput) implements RdpEvent {
        /** Requires negotiated geometry.
         * @param desktop negotiated geometry
         * @param unicodeInput whether the peer accepts Unicode keyboard events
         */
        public Activated {
            Objects.requireNonNull(desktop);
        }
    }

    /**
     * Stable update with top-down, tightly packed opaque ARGB pixels.
     * @param x left coordinate in remote pixels
     * @param y top coordinate in remote pixels
     * @param width update width
     * @param height update height
     * @param argb pixels copied at construction and on access
     */
    record Pixels(int x, int y, int width, int height, int[] argb) implements RdpEvent {
        /** Validates shape and copies the pixel array.
         * @param x left coordinate in remote pixels
         * @param y top coordinate in remote pixels
         * @param width update width
         * @param height update height
         * @param argb pixels copied at construction and on access
         */
        public Pixels {
            if (x < 0 || y < 0 || width < 1 || height < 1 || (long) width * height != argb.length) {
                throw new IllegalArgumentException("Invalid pixel update dimensions");
            }
            argb = argb.clone();
        }

        /**
         * Supplies a copy in row-major order.
         * @return a copy in row-major order
         */
        @Override
        public int[] argb() {
            return argb.clone();
        }
    }

    /** Resolved remote pointer notifications. The session owns wire cache indices. */
    sealed interface Pointer extends RdpEvent {

        /**
         * A pointer position in remote desktop pixels.
         * @param x horizontal coordinate
         * @param y vertical coordinate
         */
        record Position(int x, int y) implements Pointer {
        }

        /**
         * A system pointer appearance.
         * @param visible whether to show the default pointer
         */
        record SystemPointer(boolean visible) implements Pointer {
        }

        /**
         * A color pointer shape, with per-pixel AND and XOR operations in top-down order.
         * Apply {@code (backgroundRgb & andMask) ^ xorRgb} to the underlying pixel.
         * @param width shape width
         * @param height shape height
         * @param hotX hotspot column within the shape
         * @param hotY hotspot row within the shape
         * @param andMask a 24-bit RGB mask per pixel
         * @param xorRgb a 24-bit RGB value per pixel
         */
        record Shape(int width, int height, int hotX, int hotY, int[] andMask, int[] xorRgb)
                implements Pointer {
            /** Validates the shape and copies both masks.
             * @param width shape width
             * @param height shape height
             * @param hotX hotspot column within the shape
             * @param hotY hotspot row within the shape
             * @param andMask a 24-bit RGB mask per pixel
             * @param xorRgb a 24-bit RGB value per pixel
             */
            public Shape {
                if (width < 1 || height < 1 || hotX < 0 || hotY < 0 || hotX >= width || hotY >= height
                        || (long) width * height != andMask.length || andMask.length != xorRgb.length) {
                    throw new IllegalArgumentException("Invalid pointer shape");
                }
                andMask = andMask.clone();
                xorRgb = xorRgb.clone();
            }

            /**
             * Supplies a copy of the AND masks.
             * @return a copy of the AND masks
             */
            @Override
            public int[] andMask() {
                return andMask.clone();
            }

            /**
             * Supplies a copy of the XOR values.
             * @return a copy of the XOR values
             */
            @Override
            public int[] xorRgb() {
                return xorRgb.clone();
            }
        }
    }

    /** Result categories available to a consumer without inspecting wire data. */
    enum Reason {
        /** The application cancelled an attempt before activation. */
        CANCELLED,
        /** The connection deadline expired before activation. */
        TIMEOUT,
        /** The application closed a previously activated connection. */
        CLOSED,
        /** The server ended the session. */
        SERVER_DISCONNECTED,
        /** The connection failed at the transport layer. */
        TRANSPORT,
        /** The server certificate or endpoint identity could not be verified. */
        CERTIFICATE,
        /** The peer selected a security protocol or authentication mechanism outside the profile. */
        UNSUPPORTED_SECURITY,
        /** CredSSP did not authenticate the supplied identity. */
        AUTHENTICATION,
        /** The peer reported that the account may not use this session. */
        AUTHORIZATION,
        /** Licensing failed or required a flow outside the profile. */
        LICENSING,
        /** The negotiated session parameters were outside the profile. */
        INCOMPATIBLE_DESKTOP,
        /** The peer sent an inconsistent message for this session. */
        PROTOCOL,
        /** The local driver or listener failed. */
        LOCAL_FAILURE
    }

    /**
     * Final notification, emitted once after the transport is closed.
     * @param stage stage at which the attempt ended
     * @param reason outcome category
     * @param serverCode unsigned peer status code, when one was available
     */
    record Ended(Stage stage, Reason reason, OptionalLong serverCode) implements RdpEvent {
        /** Requires a stage, reason and a code container.
         * @param stage stage at which the attempt ended
         * @param reason outcome category
         * @param serverCode unsigned peer status code, when one was available
         */
        public Ended {
            Objects.requireNonNull(stage);
            Objects.requireNonNull(reason);
            Objects.requireNonNull(serverCode);
        }
    }
}
