package de.neitzel.net.jmap.core;

import de.neitzel.net.jmap.JmapResponse;
import java.io.IOException;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.function.Supplier;

/** Java handle for one cancellable, asynchronous scan of Standard JMAP Core object methods. */
public final class JmapRead {
    /** Paged JMAP operation that can register cancellable exchanges. */
    @FunctionalInterface
    interface Work {
        /**
         * Executes one paged read using its cancellation handle.
         * @param read cancellation handle for the current read
         * @return confirmed pages and completion status
         * @throws IOException if reading or validating the wire data fails
         */
        JmapReadResult run(JmapRead read) throws IOException;
    }

    /** Completion stage publishing the read outcome. */
    private final CompletableFuture<JmapReadResult> result = new CompletableFuture<>();
    /** Current HTTP operation to cancel when the read is cancelled. */
    private CompletableFuture<JmapResponse> pending;
    /** Whether cancellation has been requested for this read. */
    private boolean cancelled;

    /**
     * Starts the supplied read on a virtual thread and publishes its outcome.
     * @param work read operation to run on the worker
     */
    JmapRead(Work work) {
        Thread.startVirtualThread(() -> {
            try {
                result.complete(work.run(this));
            } catch (CompletionException failure) {
                result.completeExceptionally(failure.getCause());
            } catch (Exception failure) {
                result.completeExceptionally(failure);
            }
        });
    }

    /**
     * Requests Java cancellation of the active HTTP exchange and prevents subsequent requests.
     * Previously validated pages remain available from {@link #result()}. Calls after completion
     * have no effect on the delivered result.
     */
    public synchronized void cancel() {
        cancelled = true;
        if (pending != null) pending.cancel(true);
    }

    /**
     * Observes the Java read operation. Use {@link #cancel()} to stop it.
     * Transport failures, invalid envelopes, invalid method responses and rejected requests
     * complete the stage exceptionally. A method error or cancellation returns a result with a status.
     * @return a read-only completion stage with the confirmed pages and their completion reason
     */
    public CompletionStage<JmapReadResult> result() { return result.minimalCompletionStage(); }

    /**
     * Registers one exchange for cancellation and clears it after completion.
     * @param sender factory that starts the next HTTP exchange
     * @return server response for this exchange
     */
    JmapResponse exchange(Supplier<CompletableFuture<JmapResponse>> sender) {
        CompletableFuture<JmapResponse> active;
        synchronized (this) {
            if (cancelled) throw new CancellationException();
            active = sender.get();
            pending = active;
        }
        try {
            return active.join();
        } finally {
            synchronized (this) { pending = null; }
        }
    }
}
