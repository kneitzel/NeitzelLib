package de.neitzel.net.jmap.stalwart.management;

import de.neitzel.net.jmap.core.JmapRead;
import de.neitzel.net.jmap.core.JmapReadResult;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import lombok.Getter;
import lombok.experimental.Accessors;

/**
 * Java handle for a Stalwart 1.2.1 {@code urn:stalwart:jmap} management read using
 * Standard JMAP Core paging (RFC 8620 §§5.1, 5.5).
 * @param <T> projected object or query result ID
 */
@Accessors(fluent = true)
public final class ManagementRead<T> {
    /**
     * Maps confirmed standard pages to the caller's projection.
     * @param <T> projected value type
     */
    @FunctionalInterface
    interface Decoder<T> {
        /**
         * Decodes values from successfully validated pages.
         * @param page standard JMAP read result
         * @return projected values in traversal order
         * @throws IOException on a registry type mismatch
         */
        List<T> decode(JmapReadResult page) throws IOException;
    }

    /** Underlying cancellable JMAP read. */
    private final JmapRead read;
    /**
     * Obtains the outcome of this Stalwart management read. Invalid field types or transport
     * failures complete exceptionally. Method errors carry a safe wire error code in the result.
     * @return read-only stage delivering the projected results and their completion reason
     */
    @Getter
    private final CompletionStage<Result<T>> result;

    /**
     * Attaches projection while preserving cancellation of the original read.
     * @param read running standard object operation
     * @param decoder projection for confirmed data
     */
    ManagementRead(JmapRead read, Decoder<T> decoder) {
        this.read = read;
        result = read.result().thenApply(page -> {
            try { return new Result<>(page, decoder.decode(page)); }
            catch (IOException invalid) { throw new CompletionException(invalid); }
        });
    }

    /** Requests Java cancellation of this read while preserving previously confirmed Stalwart pages. */
    public void cancel() { read.cancel(); }

    /**
     * Java projection of a Stalwart 1.2.1 management result including partial results and
     * Standard JMAP Core method errors (RFC 8620 §3.6.2).
     * @param <T> projected object type or query result ID
     */
    @Getter @Accessors(fluent = true)
    public static final class Result<T> {
        /**
         * Java classification of this independent Stalwart read operation.
         * @return complete, interrupted, inconsistent-page or method-error outcome
         */
        private final JmapReadResult.Status status;
        /**
         * Projected objects from wire {@code list}, or IDs from {@code ids}, in confirmed order
         * (Stalwart 1.2.1, {@code urn:stalwart:jmap}, Standard JMAP Core §§5.1, 5.5).
         * @return immutable confirmed values
         */
        private final List<T> values;
        /**
         * Standard JMAP Core {@code notFound} (RFC 8620 §5.1) from Stalwart 1.2.1 Get.
         * @return immutable missing IDs, empty for queries
         */
        private final List<String> notFound;
        /**
         * Standard JMAP Core {@code state} or {@code queryState} (RFC 8620 §§5.1, 5.5).
         * @return opaque revision or null when Stalwart omits it
         */
        private final String state;
        /**
         * Wire {@code error.type} from a rejected Stalwart management method using
         * Standard JMAP Core errors (RFC 8620 §3.6.2).
         * @return method error identifier, or null for other outcomes
         */
        private final String errorType;

        /**
         * Copies stop reason and evidence from the standard paging result.
         * @param page completed operation with its stop reason
         * @param values projected rows or query IDs
         */
        private Result(JmapReadResult page, List<T> values) {
            this.status = page.status();
            this.values = List.copyOf(values);
            this.notFound = page.notFound();
            this.state = page.state();
            this.errorType = page.methodError() == null ? null : (String) page.methodError().arguments().get("type");
        }
    }
}
