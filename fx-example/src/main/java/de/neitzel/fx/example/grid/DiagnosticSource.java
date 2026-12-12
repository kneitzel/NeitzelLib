package de.neitzel.fx.example.grid;

import de.neitzel.grid.*;

import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

/**
 * Demo-only controlled completion delays. No sleeps, driver interruption or altered SQL semantics.
 */
public final class DiagnosticSource implements GridSource<Long, Product> {
    /** Real source wrapped by the diagnostic behavior. */
    private final GridSource<Long, Product> delegate;
    /** Scheduler for delayed fixture or demo operations. */
    private final ScheduledExecutorService clock;
    /** Recipient or record of observed operations. */
    private final Consumer<String> log;
    /** Validation supplied by the underlying source. */
    private final Consumer<FilterCondition> domainValidation;
    /** Serial used to distinguish simulated queries. */
    private final AtomicLong ids = new AtomicLong();
    /** Scheduled work that can be canceled when a later change supersedes it. */
    private volatile long delay;
    /** Requests failure of the next simulated query. */
    private volatile boolean fail;
    /** Allows the simulated result to arrive after supersession. */
    private volatile boolean late;

    /**
     * Creates the diagnostic source with underlying implementation used for the actual request, scheduler for delayed fixture or demo operations.
     *
     * @param delegate underlying implementation used for the actual request
     * @param clock scheduler for delayed fixture or demo operations
     * @param log recipient or record of observed operations
     * @param domainValidation validation supplied by the underlying source
     */
    public DiagnosticSource(
            GridSource<Long, Product> delegate,
            ScheduledExecutorService clock,
            Consumer<String> log,
            Consumer<FilterCondition> domainValidation) {
        this.delegate = delegate;
        this.clock = clock;
        this.log = log;
        this.domainValidation = domainValidation;
    }

    /**
     * Chooses the behavior simulated by the next source query.
     *
     * @param milliseconds duration in milliseconds
     * @param failure exception explaining the unsuccessful operation
     * @param deliverAfterCancel whether the simulated query may complete after cancellation
     */
    public void next(long milliseconds, boolean failure, boolean deliverAfterCancel) {
        delay = milliseconds;
        fail = failure;
        late = deliverAfterCancel;
    }

    /**
     * Describes the operations and typed conditions this source can execute.
     *
     * @return the operations and typed conditions this source can execute
     */
    public SourceCapabilities capabilities() {
        return delegate.capabilities();
    }

    /**
     * Identifies the filter evaluator used by the selected data source.
     *
     * @return stable identifier of the evaluator used to execute conditions
     */
    public String filterExecutionId() {
        return delegate.filterExecutionId();
    }

    /**
     * Checks the requested condition against the source's supported semantics before execution.
     *
     * @param condition predicate checked against each candidate value
     */
    public void validateFilter(FilterCondition condition) {
        domainValidation.accept(condition);
        delegate.validateFilter(condition);
    }

    /**
     * Runs the requested example query with the configured diagnostic behavior.
     *
     * @param query requested filters, sort order and page selection
     * @return cancellable execution whose completion supplies the requested page or failure
     */
    public QueryExecution<Long, Product> query(GridQuery query) {
        return query(query, QueryOptions.defaults());
    }

    /**
     * Runs the requested example query with the configured diagnostic behavior.
     *
     * @param query requested filters, sort order and page selection
     * @param options options controlling how the operation runs
     * @return cancellable execution whose completion supplies the requested page or failure
     */
    public QueryExecution<Long, Product> query(GridQuery query, QueryOptions options) {
        long id = ids.incrementAndGet(), started = System.nanoTime(), wait = delay;
        boolean failure = fail, ignoreCancel = late;
        next(0, false, false);
        var result = new CompletableFuture<PageResult<Long, Product>>();
        var cancelled = new AtomicBoolean();
        log.accept("Request " + id + " requested " + query.page());
        try {
            query.filters().forEach(this::validateFilter);
        } catch (RuntimeException error) {
            result.completeExceptionally(error);
            return new QueryExecution<>() {
                /** {@inheritDoc} */
                public CompletionStage<PageResult<Long, Product>> result() {
                    return result;
                }

                /** {@inheritDoc} */
                public void cancel() {
                    result.cancel(false);
                }
            };
        }
        var execution = delegate.query(query, options);
        execution
                .result()
                .whenComplete(
                        (page, error) -> {
                            try {
                                clock.schedule(
                                        () -> {
                                            if (error != null) result.completeExceptionally(error);
                                            else if (failure)
                                                result.completeExceptionally(
                                                        new IllegalStateException(
                                                                "Injected query failure; Retry runs"
                                                                        + " normally"));
                                            else result.complete(page);
                                            // Completion handlers are dispatched before the diagnostic is published.
                                            log.accept(
                                                    "Request "
                                                            + id
                                                            + " "
                                                            + (cancelled.get()
                                                                    ? "obsolete completion"
                                                                            + " (coordinator must"
                                                                            + " ignore)"
                                                                    : "completion")
                                                            + " "
                                                            + ((System.nanoTime() - started)
                                                                    / 1_000_000)
                                                            + " ms; rows="
                                                            + (page == null
                                                                    ? 0
                                                                    : page.rows().size()));
                                        },
                                        wait,
                                        TimeUnit.MILLISECONDS);
                            } catch (RejectedExecutionException rejected) {
                                result.completeExceptionally(rejected);
                            }
                        });
        return new QueryExecution<>() {
            /** {@inheritDoc} */
            public CompletionStage<PageResult<Long, Product>> result() {
                return result;
            }

            /** {@inheritDoc} */
            public void cancel() {
                cancelled.set(true);
                log.accept("Request " + id + " cancellation requested");
                if (!ignoreCancel) {
                    execution.cancel();
                    result.cancel(false);
                }
            }
        };
    }
}
