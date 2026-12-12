package de.neitzel.grid;

import java.util.concurrent.CompletionStage;

/**
 * Toolkit-independent source. Implementations validate mappings/semantics and own per-request
 * resources.
 * @param <K> type of the stable lookup key
 * @param <T> element type handled by this operation
 */
public interface GridSource<K, T> {
    /**
     * Describes the operations and typed conditions this source can execute.
     *
     * @return the operations and typed conditions this source can execute
     */
    SourceCapabilities capabilities();

    /**
     * Starts a source execution for the requested filtering, ordering and page.
     *
     * @param query requested filters, sort order and page selection
     * @return cancellable execution whose completion supplies the requested page or failure
     */
    QueryExecution<K, T> query(GridQuery query);

    /** Stable execution capability ID: "local" or an adapter-specific registration ID.
     * @return stable identifier of the evaluator used to execute conditions
     */
    default String filterExecutionId() {
        return "unspecified";
    }

    /** Validate concrete semantics before accepting an editor/programmatic draft.
     * @param condition predicate checked against each candidate value
     */
    default void validateFilter(FilterCondition condition) {
        throw new UnsupportedOperationException(
                "Source does not declare filter support: " + condition.typeId());
    }

    /**
     * Guarded execution. Sources supporting All must override and count in their execution snapshot
     * before materializing rows, failing with AllRowsConfirmationRequired when consent is needed.
     * The default deliberately rejects All rather than performing an unsafe fetch-first check.
     * @param query requested filters, sort order and page selection
     * @param options options controlling how the operation runs
     * @return cancellable execution whose completion supplies the requested page or failure
     */
    default QueryExecution<K, T> query(GridQuery query, QueryOptions options) {
        java.util.Objects.requireNonNull(options);
        if (query.page() instanceof PageRequest.All) {
            var failure =
                    java.util.concurrent.CompletableFuture.<PageResult<K, T>>failedFuture(
                            new UnsupportedOperationException(
                                    "Source does not support guarded All execution"));
            return new QueryExecution<>() {
                /** {@inheritDoc} */
                public CompletionStage<PageResult<K, T>> result() {
                    return failure;
                }

                /** {@inheritDoc} */
                public void cancel() {}
            };
        }
        return query(query);
    }

    /**
     * Cancellation is best-effort; coordinators must reject superseded completions independently.
     * @param <K> type of the stable lookup key
     * @param <T> element type handled by this operation
     */
    interface QueryExecution<K, T> {
        /**
         * Exposes asynchronous completion of the requested page read.
         *
         * @return asynchronous completion of the requested page read
         */
        CompletionStage<PageResult<K, T>> result();

        /** Asks the source to stop this execution and release its resources. */
        void cancel();
    }
}
