package de.neitzel.net.jmap.core;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import lombok.Getter;
import lombok.experimental.Accessors;

/** Typed projection of confirmed Standard JMAP Get records, retaining the original partial/missing outcome (RFC 8620 §5.1).
 * @param <T> decoded JMAP object type
 */
@Accessors(fluent = true)
public final class JmapRecords<T> {
    /**
     * Reads the typed subset of confirmed Get records.
     * @return immutable records indexed by wire ID in request or server order
     */
    @Getter
    private final Map<String, T> records;
    /**
     * Provides Standard JMAP Get outcome metadata and the original wire records.
     * @return complete or partial result, including state, notFound, method error and unknown fields
     */
    @Getter
    private final JmapReadResult outcome;

    /**
     * Decodes confirmed wire records while preserving the original read outcome.
     * @param result validated pages and status returned by Get
     * @param decode converter for one confirmed row
     */
    private JmapRecords(JmapReadResult result, Function<Map<String, Object>, T> decode) {
        outcome = result;
        var typed = new LinkedHashMap<String, T>();
        result.objects().forEach((key, row) -> typed.put(key, decode.apply(row)));
        records = Collections.unmodifiableMap(typed);
    }

    /**
     * Converts confirmed wire records and preserves transport cancellation.
     * @param read account-scoped Standard JMAP Get operation
     * @param decode projection for one immutable JSON object
     * @param <T> projected record type
     * @return cancellable future carrying both decoded records and the unmodified wire result
     */
    public static <T> CompletableFuture<JmapRecords<T>> project(
            JmapRead read, Function<Map<String, Object>, T> decode) {
        var future =
                read.result()
                        .thenApply(result -> new JmapRecords<>(result, decode))
                        .toCompletableFuture();
        future.whenComplete(
                (value, error) -> {
                    if (future.isCancelled()) read.cancel();
                });
        return future;
    }
}
