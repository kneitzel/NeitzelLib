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
    @FunctionalInterface
    interface Work {
        JmapReadResult run(JmapRead read) throws IOException;
    }

    private final CompletableFuture<JmapReadResult> result = new CompletableFuture<>();
    private CompletableFuture<JmapResponse> pending;
    private boolean cancelled;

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
