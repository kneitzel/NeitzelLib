package de.neitzel.net.jmap;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/** Arbitrates the final replacement of a downloaded file against timeout and cancellation. */
final class BlobPublication extends CompletableFuture<JmapBlob> {
    @FunctionalInterface
    interface Replacement {
        void run() throws IOException;
    }

    private final AtomicBoolean claimed = new AtomicBoolean();

    void publish(JmapBlob metadata, Replacement replace) {
        if (!claimed.compareAndSet(false, true)) return;
        try {
            replace.run();
            super.complete(metadata);
        } catch (IOException | RuntimeException failure) {
            super.completeExceptionally(failure);
        }
    }

    @Override public boolean cancel(boolean interrupt) {
        return claimed.compareAndSet(false, true) ? super.cancel(interrupt) : isCancelled();
    }

    @Override public boolean completeExceptionally(Throwable failure) {
        return claimed.compareAndSet(false, true) && super.completeExceptionally(failure);
    }
}
