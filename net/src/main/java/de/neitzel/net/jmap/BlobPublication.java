package de.neitzel.net.jmap;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/** Arbitrates the final replacement of a downloaded file against timeout and cancellation. */
final class BlobPublication extends CompletableFuture<JmapBlob> {
    /** Starts with completion unclaimed by publication, failure or cancellation. */
    BlobPublication() {}

    /** File operation that publishes a completed temporary download. */
    @FunctionalInterface
    interface Replacement {
        /**
         * Replaces the requested destination with the completed download.
         * @throws IOException if moving the completed download fails
         */
        void run() throws IOException;
    }

    /** Whether publication, cancellation or failure owns final completion. */
    private final AtomicBoolean claimed = new AtomicBoolean();

    /**
     * Claims exclusive completion before replacing the download destination and publishing its metadata.
     * @param metadata validated metadata for the downloaded blob
     * @param replace action replacing the target with the completed download
     */
    void publish(JmapBlob metadata, Replacement replace) {
        if (!claimed.compareAndSet(false, true)) return;
        try {
            replace.run();
            super.complete(metadata);
        } catch (IOException | RuntimeException failure) {
            super.completeExceptionally(failure);
        }
    }

    /**
     * Cancels the transfer only while replacement has yet to claim completion.
     * @param interrupt whether interruption of a running task was requested
     * @return whether this transfer is cancelled
     */
    @Override public boolean cancel(boolean interrupt) {
        return claimed.compareAndSet(false, true) ? super.cancel(interrupt) : isCancelled();
    }

    /**
     * Reports a failure only while the replacement has yet to claim completion.
     * @param failure exception completing the transfer
     * @return whether this call completed the transfer exceptionally
     */
    @Override public boolean completeExceptionally(Throwable failure) {
        return claimed.compareAndSet(false, true) && super.completeExceptionally(failure);
    }
}
