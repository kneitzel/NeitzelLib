package de.neitzel.rdp;

/**
 * One asynchronous desktop connection. Notifications are serialized off the UI thread.
 * A listener may call session methods and should return promptly.
 */
public interface RdpSession extends AutoCloseable {

    /** Result of submitting a local input event. */
    enum Submission {
        /** Accepted into the ordered send queue for the current desktop. */
        QUEUED,
        /** The desktop is inactive or the session has ended. */
        INACTIVE,
        /** The peer did not negotiate the required capability. */
        UNSUPPORTED,
        /** A pointer position is outside the current desktop. */
        OUTSIDE_DESKTOP,
        /** The pending input queue is full. */
        BUSY
    }

    /**
     * Queues input without waiting for network I/O. Consecutive committed text may be
     * combined in the queue and sent as a series of smaller Unicode packets. Input
     * queued for an old activation can be discarded if the peer suspends or closes the desktop.
     * A queued press reserves room for its matching release during the same activation.
     * @param input input to send
     * @return whether the event entered the queue
     */
    Submission send(RdpInput input);

    /**
     * Requests cancellation before activation or closes an established connection.
     * Calling this more than once has the same effect as calling it once.
     */
    @Override
    void close();
}
