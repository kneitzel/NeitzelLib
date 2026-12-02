package de.neitzel.rdp;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.BitSet;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import de.neitzel.rdp.RdpEvent.Activated;
import de.neitzel.rdp.RdpEvent.Desktop;
import de.neitzel.rdp.RdpEvent.Ended;
import de.neitzel.rdp.RdpEvent.Progress;
import de.neitzel.rdp.RdpEvent.Reason;
import de.neitzel.rdp.RdpEvent.Stage;

/** Coordinates an attempt, its ordered notifications, and its input queue. */
final class SessionConnection implements RdpSession {

    /** Maximum combined count of queued input and slots reserved for releases. */
    private static final int MAX_PENDING_INPUT = 256;
    /** Number of distinct scan codes available for each prefix. */
    private static final int SCAN_CODES_PER_PREFIX = 256;
    /** First reservation index for pointer buttons, after the scan code reservations. */
    private static final int BUTTON_RESERVATION = SCAN_CODES_PER_PREFIX * RdpInput.KeyPrefix.values().length;
    /** Maximum Unicode payload per write, in UTF-16 code units. */
    private static final int MAX_TEXT_UNITS = 16;
    /** Minimum interval between Unicode writes to give Windows time to consume injected text. */
    private static final long TEXT_WRITE_INTERVAL = Duration.ofMillis(20).toNanos();

    /** Protocol implementation for this attempt. */
    private final Driver driver;
    /** Recipient of the protocol worker's ordered notifications. */
    private final Consumer<RdpEvent> listener;
    /** Pending input for the current desktop, guarded by this session's monitor. */
    private final ArrayDeque<RdpInput> pending = new ArrayDeque<>();
    /** Reservations for accepted key and pointer presses, guarded by this session's monitor. */
    private final BitSet held = new BitSet();
    /** Worker that reads protocol messages and owns notification delivery. */
    private final Thread protocol;
    /** Worker that writes queued input. */
    private final Thread writer;
    /** Worker that enforces the time to first activation. */
    private final Thread deadline;
    /** Earliest next Unicode write according to the writer's monotonic clock. */
    private long nextTextWrite = System.nanoTime();

    /** Latest protocol stage, guarded by this session's monitor. */
    private Stage stage = Stage.CONNECTING;
    /** Current desktop. Mutated under the session monitor and read by the wire serializer. */
    private volatile Activated active;
    /** Whether the session has activated at least once, guarded by this session's monitor. */
    private boolean activated;
    /** Selected terminal notification, guarded by this session's monitor. */
    private Ended ended;

    /**
     * Creates workers for one attempt.
     * @param options connection options
     * @param driver protocol driver
     * @param listener session event listener
     */
    private SessionConnection(RdpOptions options, Driver driver, Consumer<RdpEvent> listener) {
        this.driver = Objects.requireNonNull(driver);
        this.listener = Objects.requireNonNull(listener);
        protocol = Thread.ofVirtual().name("rdp-protocol").unstarted(() -> run(options));
        writer = Thread.ofVirtual().name("rdp-input").unstarted(this::write);
        deadline = Thread.ofVirtual().name("rdp-deadline").unstarted(() -> awaitDeadline(options));
    }

    /**
     * Starts one attempt against a driver.
     * @param options connection options
     * @param driver protocol driver
     * @param listener session event listener
     * @return the connection handle
     */
    static RdpSession start(RdpOptions options, Driver driver, Consumer<RdpEvent> listener) {
        var connection = new SessionConnection(Objects.requireNonNull(options), driver, listener);
        connection.writer.start();
        connection.deadline.start();
        connection.protocol.start();
        return connection;
    }

    /** {@inheritDoc} */
    @Override
    public synchronized Submission send(RdpInput input) {
        Objects.requireNonNull(input);
        if (ended != null || active == null) {
            return Submission.INACTIVE;
        }
        if (input instanceof RdpInput.Text && !active.unicodeInput()) {
            return Submission.UNSUPPORTED;
        }
        if (outside(input, active.desktop())) {
            return Submission.OUTSIDE_DESKTOP;
        }
        boolean replace = false;
        if (input instanceof RdpInput.Move && pending.peekLast() instanceof RdpInput.Move) {
            replace = true;
        } else if (input instanceof RdpInput.Text text && pending.peekLast() instanceof RdpInput.Text previous
                && previous.text().length() + text.text().length() <= RdpInput.Text.MAX_CODE_UNITS) {
            replace = true;
            input = new RdpInput.Text(previous.text() + text.text());
        }
        int reservation = reservation(input);
        boolean pressed = input instanceof RdpInput.Key key ? key.pressed()
                : input instanceof RdpInput.Click click && click.pressed();
        int cost = replace ? 0 : 1;
        if (reservation >= 0 && held.get(reservation) != pressed) {
            cost += pressed ? 1 : -1;
        }
        if (pending.size() + held.cardinality() + cost > MAX_PENDING_INPUT) {
            return Submission.BUSY;
        }
        if (reservation >= 0) {
            held.set(reservation, pressed);
        }
        if (replace) {
            pending.removeLast();
        }
        pending.addLast(input);
        notifyAll();
        return Submission.QUEUED;
    }

    /**
     * Uses the physical key identity or button independently of its press coordinates.
     * @param input submitted input
     * @return the input's release reservation index, or -1 for momentary input
     */
    private static int reservation(RdpInput input) {
        return switch (input) {
            case RdpInput.Key key -> key.prefix().ordinal() * SCAN_CODES_PER_PREFIX + key.code();
            case RdpInput.Click click -> BUTTON_RESERVATION + click.button().ordinal();
            default -> -1;
        };
    }

    /** {@inheritDoc} */
    @Override
    public synchronized void close() {
        stop(activated ? Reason.CLOSED : Reason.CANCELLED, OptionalLong.empty());
    }

    /**
     * Delivers a protocol notification on the protocol worker.
     * @param event a stage, desktop update or pointer update
     */
    void publish(RdpEvent event) {
        synchronized (this) {
            if (ended != null) {
                return;
            }
            switch (event) {
                case Activated desktop -> {
                    stage = Stage.ACTIVE;
                    pending.clear();
                    held.clear();
                    active = desktop;
                    activated = true;
                    deadline.interrupt();
                }
                case Progress progress -> {
                    stage = progress.stage();
                    active = null;
                    pending.clear();
                    held.clear();
                }
                case RdpEvent.Pixels pixels -> {
                    if (active == null || (long) pixels.x() + pixels.width() > active.desktop().width()
                            || (long) pixels.y() + pixels.height() > active.desktop().height()) {
                        throw new IllegalStateException("Pixel update outside the active desktop");
                    }
                }
                case RdpEvent.Pointer ignored -> {
                    if (active == null) {
                        throw new IllegalStateException("Pointer update without an active desktop");
                    }
                }
                case Ended ignored -> throw new IllegalArgumentException("Use stop to report a terminal event");
            }
        }
        listener.accept(event);
    }

    /**
     * Selects the terminal result, aborts I/O and wakes the workers. The protocol worker
     * delivers the result after it leaves the driver.
     * @param reason outcome category
     * @param serverCode unsigned peer status, if available
     */
    synchronized void stop(Reason reason, OptionalLong serverCode) {
        if (ended != null) {
            return;
        }
        active = null;
        ended = new Ended(stage, reason, serverCode);
        pending.clear();
        held.clear();
        try {
            driver.abort();
        } finally {
            if (Thread.currentThread() != protocol) {
                protocol.interrupt();
            }
            writer.interrupt();
            deadline.interrupt();
            notifyAll();
        }
    }

    /**
     * Runs the reader and delivers the single terminal event.
     * @param options attempt options
     */
    private void run(RdpOptions options) {
        try {
            publish(new Progress(Stage.CONNECTING));
            if (running()) {
                driver.run(options, this);
            }
            stop(Reason.SERVER_DISCONNECTED, OptionalLong.empty());
        } catch (RdpFailure failure) {
            stop(failure.reason, failure.serverCode);
        } catch (IOException failure) {
            stop(Reason.TRANSPORT, OptionalLong.empty());
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            stop(Reason.LOCAL_FAILURE, OptionalLong.empty());
        } catch (RuntimeException failure) {
            stop(Reason.LOCAL_FAILURE, OptionalLong.empty());
        } finally {
            stop(Reason.LOCAL_FAILURE, OptionalLong.empty());
            listener.accept(terminalResult());
        }
    }

    /** Writes input in admission order until the session ends. */
    private void write() {
        try {
            PendingWrite write;
            while ((write = takeInput()) != null) {
                var desktop = write.desktop();
                if (write.input() instanceof RdpInput.Text text) {
                    writeText(text.text(), desktop);
                } else {
                    driver.writeIfCurrent(write.input(), () -> active == desktop);
                }
            }
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
            stop(Reason.LOCAL_FAILURE, OptionalLong.empty());
        } catch (IOException failure) {
            stop(Reason.TRANSPORT, OptionalLong.empty());
        } catch (RuntimeException failure) {
            stop(Reason.LOCAL_FAILURE, OptionalLong.empty());
        }
    }

    /**
     * Waits for queued input or termination.
     * @return the next input, or null after termination
     * @throws InterruptedException if interrupted while waiting
     */
    private synchronized PendingWrite takeInput() throws InterruptedException {
        while (pending.isEmpty() && ended == null) {
            wait();
        }
        return ended == null ? new PendingWrite(pending.removeFirst(), active) : null;
    }

    /**
     * Paces large or consecutive Unicode input batches on the writer. Each chunk finishes
     * before the writer starts the next queued action, including a following physical key.
     * @param text committed text
     * @param desktop activation that accepted the input
     * @throws IOException if a packet cannot be sent
     * @throws InterruptedException if cancellation interrupts the writer
     */
    private void writeText(String text, Activated desktop) throws IOException, InterruptedException {
        for (int offset = 0; offset < text.length(); ) {
            long remaining;
            while ((remaining = nextTextWrite - System.nanoTime()) > 0) {
                Thread.sleep(Duration.ofNanos(remaining));
            }
            int end = Math.min(offset + MAX_TEXT_UNITS, text.length());
            if (end < text.length() && Character.isSurrogatePair(text.charAt(end - 1), text.charAt(end))) {
                end--;
            }
            if (!driver.writeIfCurrent(new RdpInput.Text(text.substring(offset, end)), () -> active == desktop)) {
                return;
            }
            nextTextWrite = System.nanoTime() + TEXT_WRITE_INTERVAL;
            offset = end;
        }
    }

    /**
     * Input dequeued for a particular activation.
     * @param input accepted input action
     * @param desktop active desktop when the action was dequeued
     */
    private record PendingWrite(RdpInput input, Activated desktop) {}

    /**
     * Enforces the deadline until activation or cancellation interrupts the worker.
     * @param options attempt options holding the timeout
     */
    private void awaitDeadline(RdpOptions options) {
        try {
            Thread.sleep(options.timeout());
            synchronized (this) {
                if (!activated) {
                    stop(Reason.TIMEOUT, OptionalLong.empty());
                }
            }
        } catch (InterruptedException failure) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Reports whether the session is still eligible to process work.
     * @return whether the driver can still start
     */
    private synchronized boolean running() {
        return ended == null;
    }

    /**
     * Returns the recorded terminal outcome.
     * @return the recorded outcome once the attempt has ended
     */
    private synchronized Ended terminalResult() {
        return ended;
    }

    /**
     * Checks absolute input against the negotiated desktop.
     * @param input submitted input
     * @param desktop active geometry
     * @return whether an absolute position is outside the desktop
     */
    private static boolean outside(RdpInput input, Desktop desktop) {
        return switch (input) {
            case RdpInput.Move move -> outside(move.x(), move.y(), desktop);
            case RdpInput.Click click -> outside(click.x(), click.y(), desktop);
            default -> false;
        };
    }

    /**
     * Tests a remote desktop coordinate.
     * @param x horizontal coordinate
     * @param y vertical coordinate
     * @param desktop active geometry
     * @return whether the position is outside the desktop
     */
    private static boolean outside(int x, int y, Desktop desktop) {
        return x < 0 || y < 0 || x >= desktop.width() || y >= desktop.height();
    }

    /** Internal seam used by the wire implementation and controlled session tests. */
    interface Driver {
        /**
         * Runs the protocol on the reader worker, including driver-owned cleanup on exit.
         * @param options connection options
         * @param connection session accepting notifications
         * @throws IOException when reading or writing protocol control messages fails
         * @throws InterruptedException if cancelled while waiting
         */
        void run(RdpOptions options, SessionConnection connection) throws IOException, InterruptedException;

        /**
         * Writes input on the input worker. Serialize this write with protocol control writes.
         * @param input admitted input
         * @throws IOException when writing fails
         */
        void write(RdpInput input) throws IOException;

        /**
         * Checks the queued input's activation under the same monitor that serializes
         * share changes and input writes. The check must never acquire the session monitor.
         * @param input admitted input
         * @param current lock-free check for the original activation
         * @return whether the driver received this input to write
         * @throws IOException when writing fails
         */
        default boolean writeIfCurrent(RdpInput input, BooleanSupplier current) throws IOException {
            synchronized (this) {
                if (!current.getAsBoolean()) {
                    return false;
                }
                write(input);
                return true;
            }
        }

        /**
         * Aborts pending I/O without waiting for either worker. This can run before
         * {@link #run} starts. Any subsequently acquired resources must be closed.
         */
        void abort();
    }
}
