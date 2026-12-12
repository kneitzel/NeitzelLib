package de.neitzel.grid;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/**
 * Serial, owner-thread coordinator. Supply an executor that dispatches callbacks to the creating
 * thread, always enqueueing rather than invoking inline (for JavaFX, Platform::runLater). It never
 * owns/shuts down sources or executors.
 * @param <K> type of the stable lookup key
 * @param <T> element type handled by this operation
 */
public final class GridCoordinator<K, T> implements AutoCloseable {
    /** Distinguishes idle, in-flight and terminal query states. */
    public enum Phase {
        /** No operation is currently running. */
        IDLE,
        /** The edit guard has not yet resolved the proposed query change. */
        GUARD,
        /** A read is in progress. */
        LOADING,
        /** The source is waiting for consent to read all matching rows. */
        CONFIRMATION,
        /** The latest successful page is available for display. */
        READY,
        /** An operation failed and diagnostic information is available. */
        ERROR,
        /** The owner has released its resources and accepts no more work. */
        CLOSED
    }

    /**
     * Snapshots requested and displayed query state so failures can retain the previous result.
     *
     * @param <K> type of the stable lookup key
     * @param <T> element type handled by this operation
     * @param generation serial distinguishing the current operation from superseded work
     * @param requested query being submitted for evaluation
     * @param displayed query corresponding to the last published page
     * @param result outcome produced by the operation
     * @param phase current stage of the operation
     * @param error exception explaining the unsuccessful operation
     * @param sourceVersion revision of the data source underlying the displayed rows
     */
    public record State<K, T>(
            long generation,
            GridQuery requested,
            GridQuery displayed,
            PageResult<K, T> result,
            Phase phase,
            Throwable error,
            long sourceVersion) {}

    /** Thread that owns mutable coordinator state. */
    private final Thread owner = Thread.currentThread();
    /** Routes source completions to the owning thread. */
    private final Executor dispatch;
    /** Receives query-state transitions. */
    private final Consumer<State<K, T>> observer;
    /** Receives a successfully committed page. */
    private final Consumer<PageResult<K, T>> publisher;
    /** Source of the values used by the operation. */
    private GridSource<K, T> source;
    /** Source selected by an in-flight request. */
    private GridSource<K, T> requestedSource;
    /** Handle for the active source query and its cancellation. */
    private GridSource.QueryExecution<K, T> execution;
    /** Current immutable operation status. */
    private State<K, T> state = new State<>(0, null, null, null, Phase.IDLE, null, 0);
    /** Serial distinguishing the current operation from superseded work. */
    private long generation;
    /** Revision of the data source underlying the displayed rows. */
    private long sourceVersion;
    /** Matching row count above which unbounded materialization requires consent. */
    private long threshold = 1000;
    /** Set after the owner releases its resources. */
    private boolean closed;
    /** Guards state mutation during observer notification. */
    private boolean notifying;
    /** Indicates that a saved query is being reinstated. */
    private boolean restoring;
    /** Coordinator state retained before applying the restored setup. */
    private State<K, T> restoreBefore;
    /** Consumer of proposed query changes. */
    private Consumer<PageResult<K, T>> requestPublisher;
    /** Decision callback protecting pending edits before query changes. */
    private Function<GridQuery, CompletionStage<Boolean>> guard =
            q -> CompletableFuture.completedFuture(true);
    /** Decision callback for potentially expensive all-row reads. */
    private BiFunction<GridQuery, Long, CompletionStage<Boolean>> confirmation =
            (q, n) ->
                    CompletableFuture.failedFuture(
                            new IllegalStateException("No All confirmation handler configured"));

    /**
     * Creates the grid coordinator with source of the values used by the operation, routes source completions to the owning thread.
     *
     * @param source data source that executes grid queries
     * @param dispatch routes source completions to the owning thread
     * @param observer receives query-state transitions
     * @param publisher receives a successfully committed page
     */
    public GridCoordinator(
            GridSource<K, T> source,
            Executor dispatch,
            Consumer<State<K, T>> observer,
            Consumer<PageResult<K, T>> publisher) {
        this.source = Objects.requireNonNull(source);
        this.requestedSource = source;
        this.dispatch = Objects.requireNonNull(dispatch);
        this.observer = Objects.requireNonNull(observer);
        this.publisher = Objects.requireNonNull(publisher);
    }

    /**
     * Exposes current immutable operation status.
     *
     * @return current immutable operation status
     */
    public State<K, T> state() {
        return state;
    }

    /**
     * Describes the operations and typed conditions this source can execute.
     *
     * @return the operations and typed conditions this source can execute
     */
    public SourceCapabilities capabilities() {
        check();
        return requestedSource.capabilities();
    }

    /**
     * Identifies the filter evaluator used by the selected data source.
     *
     * @return stable identifier of the evaluator used to execute conditions
     */
    public String filterExecutionId() {
        check();
        return requestedSource.filterExecutionId();
    }

    /**
     * Validates each active condition against the source's capabilities.
     *
     * @param filters column conditions combined in the query
     */
    public void validateFilters(List<FilterCondition> filters) {
        check();
        filters.forEach(requestedSource::validateFilter);
    }

    /**
     * Installs the edit guard consulted before the active query changes.
     *
     * @param guard decision callback consulted before changing the active query
     */
    public void setGuard(Function<GridQuery, CompletionStage<Boolean>> guard) {
        check();
        this.guard = Objects.requireNonNull(guard);
    }

    /**
     * Installs the decision callback for potentially expensive all-row requests.
     *
     * @param confirmation decision callback for potentially expensive all-row reads
     */
    public void setConfirmation(
            BiFunction<GridQuery, Long, CompletionStage<Boolean>> confirmation) {
        check();
        this.confirmation = Objects.requireNonNull(confirmation);
    }

    /**
     * Sets the row count above which the source must request consent for an unbounded result.
     *
     * @param value row count above which requesting all results requires confirmation
     */
    public void setAllWarningThreshold(long value) {
        check();
        if (value < 0) throw new IllegalArgumentException("Negative warning threshold");
        threshold = value;
    }

    /**
     * Requests a query change through the edit and all-row confirmation guards.
     *
     * @param query requested filters, sort order and page selection
     */
    public void request(GridQuery query) {
        request(requestedSource, query);
    }

    /** A replacement source becomes committed only after its guarded query succeeds.
     * @param replacement new state taking the place of the previous value
     * @param query requested filters, sort order and page selection
     */
    public void request(GridSource<K, T> replacement, GridQuery query) {
        request(replacement, query, () -> {}, publisher, false);
    }

    /** A newer layout-only operation supersedes pending restoration without querying. */
    public void cancelRestore() {
        check();
        if (!restoring) return;
        if (notifying) {
            dispatch.execute(
                    () -> {
                        if (!closed) cancelRestore();
                    });
            return;
        }
        ++generation;
        cancelExecution();
        var before = restoreBefore;
        restore(before);
    }

    /**
     * Reports whether the coordinator is applying restored state.
     *
     * @return whether the coordinator is applying restored state
     */
    public boolean isRestoring() {
        return restoring;
    }

    /**
     * Validated restore: one guard, then one initial query, then atomic application publication.
     * @param query requested filters, sort order and page selection
     * @param afterGuard operation to run after the edit guard approves the transition
     * @param publish callback accepting the committed result
     */
    public void restoreSetup(
            GridQuery query, Runnable afterGuard, Consumer<PageResult<K, T>> publish) {
        request(
                requestedSource,
                query,
                Objects.requireNonNull(afterGuard),
                Objects.requireNonNull(publish),
                true);
    }

    /** Report decode/preparation failure without querying or discarding displayed data.
     * @param failure exception explaining the unsuccessful operation
     */
    public void rejectSetup(Throwable failure) {
        check();
        if (notifying) {
            dispatch.execute(
                    () -> {
                        if (!closed) rejectSetup(failure);
                    });
            return;
        }
        ++generation;
        cancelExecution();
        restoring = false;
        restoreBefore = null;
        requestPublisher = null;
        requestedSource = source;
        update(state.displayed(), Phase.ERROR, Objects.requireNonNull(failure));
    }

    /**
     * Requests a query change through the edit and all-row confirmation guards.
     *
     * @param replacement new state taking the place of the previous value
     * @param query requested filters, sort order and page selection
     * @param afterGuard operation to run after the edit guard approves the transition
     * @param publish callback accepting the committed result
     * @param transactional whether the old state must be restored if the new query fails
     */
    private void request(
            GridSource<K, T> replacement,
            GridQuery query,
            Runnable afterGuard,
            Consumer<PageResult<K, T>> publish,
            boolean transactional) {
        check();
        Objects.requireNonNull(replacement);
        Objects.requireNonNull(query);
        if (notifying) {
            dispatch.execute(
                    () -> {
                        if (!closed)
                            request(replacement, query, afterGuard, publish, transactional);
                    });
            return;
        }
        long token = ++generation;
        cancelExecution();
        requestedSource = replacement;
        var before =
                new State<K, T>(
                        token,
                        state.displayed() != null ? state.displayed() : state.requested(),
                        state.displayed(),
                        state.result(),
                        state.result() == null ? Phase.IDLE : Phase.READY,
                        null,
                        sourceVersion);
        restoring = transactional;
        restoreBefore = transactional ? before : null;
        requestPublisher = publish;
        update(query, Phase.GUARD, null);
        if (!current(token)) return;
        try {
            replacement.capabilities().validate(query.page());
            await(
                    Objects.requireNonNull(guard.apply(query)),
                    token,
                    (allowed, failure) -> {
                        if (failure != null) {
                            fail(query, failure);
                            return;
                        }
                        if (!Boolean.TRUE.equals(allowed)) {
                            restore(before);
                            return;
                        }
                        try {
                            afterGuard.run();
                            if (current(token))
                                execute(replacement, query, token, false, false, before, threshold);
                        } catch (RuntimeException error) {
                            if (current(token)) fail(query, error);
                        }
                    });
        } catch (RuntimeException failure) {
            fail(query, failure);
        }
    }

    /** Repeats the last requested operation after a failure. */
    public void retry() {
        check();
        if (state.requested() != null) request(state.requested());
    }

    /** Requests fresh rows for the current query. */
    public void refresh() {
        retry();
    }

    /**
     * Starts a source query once the edit and confirmation gates permit it.
     *
     * @param target requested destination for the operation
     * @param query requested filters, sort order and page selection
     * @param token identity used to recognize the pending operation
     * @param approved whether this execution already has all-row consent
     * @param corrected whether the query has already attempted a page correction
     * @param before state observed before applying the change
     * @param attemptThreshold confirmation threshold captured for this query attempt
     */
    private void execute(
            GridSource<K, T> target,
            GridQuery query,
            long token,
            boolean approved,
            boolean corrected,
            State<K, T> before,
            long attemptThreshold) {
        if (!current(token)) return;
        update(query, Phase.LOADING, null);
        if (!current(token)) return;
        try {
            execution =
                    Objects.requireNonNull(
                            target.query(query, new QueryOptions(attemptThreshold, approved)),
                            "Missing execution");
            await(
                    Objects.requireNonNull(execution.result()),
                    token,
                    (result, failure) -> {
                        execution = null;
                        if (failure != null) {
                            handleQueryFailure(target, query, token, approved, corrected, before, attemptThreshold, failure);
                        } else {
                            acceptPage(target, query, token, approved, corrected, before, attemptThreshold, result);
                        }
                    });
        } catch (RuntimeException failure) {
            execution = null;
            fail(query, failure);
        }
    }

    /** Handles confirmation and errors for the current request.
     * @param target data source that received the request
     * @param query requested page and filters
     * @param token generation used to reject superseded completions
     * @param approved whether the caller approved loading all rows
     * @param corrected whether a page correction has already been attempted
     * @param before state restored on refused confirmation
     * @param attemptThreshold row count requiring confirmation
     * @param failure source error
     */
    private void handleQueryFailure(GridSource<K, T> target, GridQuery query, long token,
            boolean approved, boolean corrected, State<K, T> before, long attemptThreshold, Throwable failure) {
        Throwable cause = unwrap(failure);
        if (cause instanceof AllRowsConfirmationRequired required
                && query.page() instanceof PageRequest.All
                && !approved) {
            update(query, Phase.CONFIRMATION, null);
            if (!current(token)) return;
            try {
                await(
                        Objects.requireNonNull(
                                confirmation.apply(query, required.count())),
                        token,
                        (allowed, error) -> {
                            if (error != null) fail(query, error);
                            else if (Boolean.TRUE.equals(allowed))
                                execute(
                                        target,
                                        query,
                                        token,
                                        true,
                                        corrected,
                                        before,
                                        attemptThreshold);
                            else restore(before);
                        });
            } catch (RuntimeException error) {
                fail(query, error);
            }
        } else fail(query, cause);
    }

    /** Validates and publishes a page, or starts one corrective request.
     * @param target data source that received the request
     * @param query requested page and filters
     * @param token generation used to reject superseded completions
     * @param approved whether the caller approved loading all rows
     * @param corrected whether a page correction has already been attempted
     * @param before state restored on refused confirmation
     * @param attemptThreshold row count requiring confirmation
     * @param result response from the current source
     */
    private void acceptPage(GridSource<K, T> target, GridQuery query, long token,
            boolean approved, boolean corrected, State<K, T> before, long attemptThreshold, PageResult<K, T> result) {
        try {
            Objects.requireNonNull(result, "Missing page result");
            if (!query.page().equals(result.request()))
                throw new IllegalArgumentException(
                        "Source returned a different page request");
            if (target.capabilities().exactTotal() && result.total().isEmpty())
                throw new IllegalArgumentException(
                        "Source promised an exact count");
            if (query.page() instanceof PageRequest.Paged page
                    && page.pageIndex() > 0
                    && result.rows().isEmpty()
                    && (result.total().isEmpty()
                            || result.total().getAsLong() > 0)) {
                if (corrected)
                    throw new IllegalStateException(
                            "Page changed again during recovery; retry");
                long last =
                        result.total().isPresent()
                                ? (result.total().getAsLong() - 1) / page.pageSize()
                                : 0;
                execute(
                        target,
                        new GridQuery(
                                query.filters(),
                                query.sort(),
                                new PageRequest.Paged(last, page.pageSize())),
                        token,
                        approved,
                        true,
                        before,
                        attemptThreshold);
                return;
            }
            notifying = true;
            try {
                requestPublisher.accept(result);
            } finally {
                notifying = false;
            }
            if (!current(token)) return;
            if (source != target) {
                source = target;
                sourceVersion++;
            }
            restoring = false;
            restoreBefore = null;
            requestPublisher = null;
            state =
                    new State<>(
                            generation,
                            query,
                            query,
                            result,
                            Phase.READY,
                            null,
                            sourceVersion);
            notifyState();
        } catch (RuntimeException invalid) {
            fail(query, invalid);
        }
    }

    /**
     * Observes completion of the guarded query decision or source result.
     *
     * @param <V> type of the associated value
     * @param stage asynchronous decision or source response to observe
     * @param token identity used to recognize the pending operation
     * @param callback callback invoked when the event occurs
     */
    private <V> void await(
            CompletionStage<V> stage, long token, BiConsumer<V, Throwable> callback) {
        stage.whenComplete(
                (value, failure) ->
                        dispatch.execute(
                                () -> {
                                    checkThread();
                                    if (current(token)) callback.accept(value, failure);
                                }));
    }

    /**
     * Restores requested query state through the normal coordinator lifecycle.
     *
     * @param before state observed before applying the change
     */
    private void restore(State<K, T> before) {
        restoring = false;
        restoreBefore = null;
        requestPublisher = null;
        requestedSource = source;
        state =
                new State<>(
                        generation,
                        before.requested(),
                        before.displayed(),
                        before.result(),
                        before.phase(),
                        null,
                        sourceVersion);
        notifyState();
    }

    /**
     * Replaces the current coordinator state and notifies its observer.
     *
     * @param query requested filters, sort order and page selection
     * @param phase current stage of the operation
     * @param error exception explaining the unsuccessful operation
     */
    private void update(GridQuery query, Phase phase, Throwable error) {
        state =
                new State<>(
                        generation,
                        query,
                        state.displayed(),
                        state.result(),
                        phase,
                        error,
                        sourceVersion);
        notifyState();
    }

    /** Delivers the latest immutable operation state to observers. */
    private void notifyState() {
        notifying = true;
        try {
            observer.accept(state);
        } finally {
            notifying = false;
        }
    }

    /**
     * Publishes the source or guard failure with the affected generation.
     *
     * @param query requested filters, sort order and page selection
     * @param error exception explaining the unsuccessful operation
     */
    private void fail(GridQuery query, Throwable error) {
        if (closed) return;
        if (restoring) {
            query = restoreBefore.requested();
            requestedSource = source;
            restoring = false;
            restoreBefore = null;
        }
        requestPublisher = null;
        update(query, Phase.ERROR, unwrap(error));
    }

    /**
     * Retrieves the underlying failure from a completion wrapper.
     *
     * @param failure exception explaining the unsuccessful operation
     * @return underlying cause of the asynchronous failure
     */
    private static Throwable unwrap(Throwable failure) {
        while ((failure instanceof CompletionException || failure instanceof ExecutionException)
                && failure.getCause() != null) failure = failure.getCause();
        return failure;
    }

    /**
     * Tests whether an asynchronous completion is still current.
     *
     * @param token identity used to recognize the pending operation
     * @return whether an asynchronous completion is still current
     */
    private boolean current(long token) {
        return !closed && generation == token;
    }

    /** Cancels the outstanding query execution before replacing it. */
    private void cancelExecution() {
        if (execution != null) {
            var old = execution;
            execution = null;
            try {
                old.cancel();
            } catch (RuntimeException ignored) {
                /* cancellation is advisory; identity still rejects stale completion */
            }
        }
    }

    /** Checks that the caller is on the owning thread. */
    private void checkThread() {
        if (Thread.currentThread() != owner)
            throw new IllegalStateException("Use the coordinator owner thread");
    }

    /** Checks that the operation still belongs to the current coordinator state. */
    private void check() {
        checkThread();
        if (closed) throw new IllegalStateException("Coordinator is closed");
    }

    /** Releases the resources owned by {@code GridCoordinator}. */
    public void close() {
        checkThread();
        if (closed) return;
        closed = true;
        restoring = false;
        restoreBefore = null;
        requestPublisher = null;
        generation++;
        cancelExecution();
        state =
                new State<>(
                        generation,
                        state.requested(),
                        null,
                        null,
                        Phase.CLOSED,
                        null,
                        sourceVersion);
        source = null;
        requestedSource = null;
        notifyState();
    }
}
