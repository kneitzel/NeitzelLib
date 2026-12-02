package de.neitzel.rdp;

import java.io.IOException;
import java.util.OptionalLong;

/** Peer or protocol failure with a diagnostic category and optional Windows status. */
final class RdpFailure extends IOException {

    /** Terminal category for the attempt. */
    final RdpEvent.Reason reason;

    /** Server status when the peer supplied one. */
    final OptionalLong serverCode;

    /**
     * Creates an exception without embedding peer data in its diagnostic string.
     * @param reason failure category
     * @param serverCode unsigned Windows code, if present
     * @param cause underlying local exception, if present
     */
    RdpFailure(RdpEvent.Reason reason, OptionalLong serverCode, Throwable cause) {
        super(reason.name(), cause);
        this.reason = reason;
        this.serverCode = serverCode;
    }
}
