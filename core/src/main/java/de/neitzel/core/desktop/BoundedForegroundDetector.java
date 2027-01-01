package de.neitzel.core.desktop;

import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** One daemon worker bounds caller wait and prevents overlapping or accumulating native queries. */
final class BoundedForegroundDetector implements ForegroundDetector {
    /** Single worker confining native detector calls. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "desktop-observation"); thread.setDaemon(true); return thread;
    });
    /** Creates the native detector lazily on the worker. */
    private final Supplier<ForegroundDetector> factory;
    /** Platform detector created on first use. */
    private @Nullable ForegroundDetector delegate;
    /** Pending native observation subject to the time limit. */
    private @Nullable Future<?> active;
    /** Set after the owner releases its resources. */
    private boolean closed;

    /**
     * Confines native desktop observations to one worker and creates the native backend there on first use.
     *
     * @param factory supplier invoked lazily on the native worker to create its detector
     */
    BoundedForegroundDetector(Supplier<ForegroundDetector> factory) { this.factory = factory; }

    /**
     * Samples focus on the native worker within its time limit. A busy, closed, failed or timed-out detector returns an unavailable snapshot with a diagnostic.
     *
     * @return observed focus, or a snapshot with no application or window and a diagnostic when unavailable
     */
    public synchronized Snapshot snapshot() {
        return query(() -> detector().snapshot(), new Snapshot(null, null, false, limitation()));
    }

    /**
     * Queries the native worker within its time limit. If the worker is busy, closed, fails or times out, the inventory is marked unavailable and both lists are empty.
     *
     * @return observed applications and windows, or empty lists and a diagnostic when unavailable
     */
    public synchronized Inventory inventory() {
        return query(() -> detector().inventory(), new Inventory(List.of(), List.of(), false, limitation()));
    }

    /**
     * Describes why the native observation could not be obtained.
     *
     * @return why the native observation could not be obtained
     */
    private String limitation() {
        return closed ? "Foreground detection is closed." : "Desktop observation is unavailable or timed out; use Manual mode.";
    }

    /**
     * Obtains the native detector on its dedicated worker.
     *
     * @return the native detector on its dedicated worker
     */
    private ForegroundDetector detector() {
        if (delegate == null) delegate = factory.get();
        return delegate;
    }

    /**
     * Runs a native observation within the detector's time limit.
     *
     * @param <T> element type handled by this operation
     * @param operation native observation to run on the detector worker
     * @param unavailable outcome to use if native observation cannot complete
     * @return native result, or the supplied unavailable value if observation cannot complete within the bound
     */
    private <T> T query(Callable<T> operation, T unavailable) {
        if (closed || (active != null && !active.isDone())) return unavailable;
        Future<T> next = worker.submit(operation); active = next;
        try { return next.get(1500, TimeUnit.MILLISECONDS); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); return unavailable; }
        catch (ExecutionException | TimeoutException failed) { return unavailable; }
    }

    /** Releases the resources owned by {@code BoundedForegroundDetector}. */
    public synchronized void close() {
        if (closed) return;
        closed = true;
        // Native queries own/release their per-call resources. A stuck native call cannot queue more work.
        worker.shutdownNow();
    }
}
