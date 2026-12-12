package de.neitzel.grid;

import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

/** Explicit, typed candidate lookup. A session owns its snapshot and pending lookups. */
public final class FilterCandidates {
    /** Initializes the filter candidates. */
    private FilterCandidates() {}

    /** Defines the row set from which a candidate provider can derive choices. */
    public enum Scope {
        /** Limits candidate choices to the rows of the displayed result page. */
        CURRENT_PAGE,
        /** Requests candidates from all rows supported by the source. */
        SOURCE_WIDE
    }

    /** A null value explicitly represents missing; labels never determine equality.
     * @param value typed filter operand represented by this display choice
     * @param label display text corresponding to the stored value
     */
    public record Candidate(FilterValue value, String label) {
        /**
         * Initializes {@code Candidate} for {@code FilterCandidates}.
         *
         * @param value typed filter operand represented by this display choice
         * @param label display text corresponding to the stored value
         */
        public Candidate {
            Objects.requireNonNull(label);
        }
    }

    /**
     * Describes the column and surrounding filters for candidate enumeration.
     *
     * @param columnId identifier of the column in the query schema
     * @param scope extent of the data covered by this request
     * @param otherFilters conditions on other columns that constrain the candidate set
     */
    public record Context(String columnId, Scope scope, List<FilterCondition> otherFilters) {
        /**
         * Initializes {@code Context} for {@code FilterCandidates}.
         *
         * @param columnId identifier of the column in the query schema
         * @param scope extent of the data covered by this request
         * @param otherFilters conditions on other columns that constrain the candidate set
         */
        public Context {
            Checks.id(columnId);
            Objects.requireNonNull(scope);
            otherFilters = List.copyOf(otherFilters);
            if (otherFilters.stream().anyMatch(f -> f.columnId().equals(columnId)))
                throw new IllegalArgumentException("Candidate context must exclude its own filter");
        }
    }

    /**
     * Requests one bounded slice of matching filter candidates.
     *
     * @param context context in which the operation resolves its inputs
     * @param search search text applied to candidate values
     * @param offset zero-based position of the first requested entry
     * @param limit maximum number of entries to return
     */
    public record Request(Context context, String search, int offset, int limit) {
        /**
         * Initializes {@code Request} for {@code FilterCandidates}.
         *
         * @param context context in which the operation resolves its inputs
         * @param search search text applied to candidate values
         * @param offset zero-based position of the first requested entry
         * @param limit maximum number of entries to return
         */
        public Request {
            Objects.requireNonNull(context);
            Objects.requireNonNull(search);
            if (offset < 0 || limit < 1)
                throw new IllegalArgumentException("Invalid candidate batch");
        }
    }

    /**
     * Contains a slice of candidates and the indication that another slice is available.
     *
     * @param candidates candidate values available for selection
     * @param hasMore whether further candidates or rows are available
     */
    public record Batch(List<Candidate> candidates, boolean hasMore) {
        /**
         * Initializes {@code Batch} for {@code FilterCandidates}.
         *
         * @param candidates candidate values available for selection
         * @param hasMore whether further candidates or rows are available
         */
        public Batch {
            candidates = List.copyOf(candidates);
        }
    }

    /** Describes supported candidate scopes and opens a lookup session. */
    public interface Provider {
        /**
         * Declares the candidate sets this provider can enumerate.
         *
         * @return candidate lookup domains supported by this provider
         */
        Set<Scope> scopes();

        /**
         * Opens a candidate-lookup session for a column and filter context.
         *
         * @param context context in which the operation resolves its inputs
         * @return lookup session owned by the requesting filter editor
         */
        Session open(Context context);
    }

    /** Owns candidate lookups associated with an open filter editor. */
    public interface Session extends AutoCloseable {
        /**
         * Loads one bounded slice of candidate values for the requested search.
         *
         * @param request request describing the desired operation
         * @return one bounded slice of candidate values for the requested search
         */
        CompletionStage<Batch> load(Request request);

        /** {@inheritDoc} */
        @Override
        void close();
    }

    /** Captures current-page values at open, never claims source-wide completeness.
     * @param values values retained for the current comparison or presentation
     * @return current-page values at open, never claims source-wide completeness
     */
    public static Provider currentPage(Supplier<List<Candidate>> values) {
        return snapshot(
                Set.of(Scope.CURRENT_PAGE),
                c -> {
                    var copy = List.copyOf(values.get());
                    return () -> copy;
                },
                Runnable::run);
    }

    /** Capture on open's thread; evaluate the captured snapshot on the supplied executor.
     * @param scopes candidate lookup domains supported by this provider
     * @param capture captures the values eligible for the supplied lookup context
     * @param executor executor on which work is scheduled
     * @return provider capturing a stable candidate set when a session opens
     */
    public static Provider snapshot(
            Set<Scope> scopes,
            Function<Context, Supplier<List<Candidate>>> capture,
            Executor executor) {
        Set<Scope> supported = Set.copyOf(scopes);
        Objects.requireNonNull(capture);
        Objects.requireNonNull(executor);
        return new Provider() {
            /** {@inheritDoc} */
            public Set<Scope> scopes() {
                return supported;
            }

            /** {@inheritDoc} */
            public Session open(Context context) {
                if (!supported.contains(context.scope()))
                    throw new UnsupportedOperationException(
                            "Candidate scope unavailable: " + context.scope());
                var captured =
                        new java.util.concurrent.atomic.AtomicReference<>(
                                Objects.requireNonNull(capture.apply(context)));
                return new Session() {
                    /** Whether the candidate session has stopped accepting requests. */
                    private boolean closed;
                    /** Candidate requests awaiting completion or cancellation. */
                    private final Set<CompletableFuture<Batch>> pending = new HashSet<>();

                    /** {@inheritDoc} */
                    public synchronized CompletionStage<Batch> load(Request request) {
                        if (closed) throw new IllegalStateException("Candidate session closed");
                        if (!context.equals(request.context()))
                            throw new IllegalArgumentException("Wrong candidate context");
                        var future = new CompletableFuture<Batch>();
                        pending.add(future);
                        try {
                            executor.execute(
                                    () -> {
                                        try {
                                            if (future.isDone()) return;
                                            Map<FilterValue, Candidate> distinct =
                                                    new LinkedHashMap<>();
                                            var work = captured.get();
                                            if (work == null) {
                                                future.cancel(false);
                                                return;
                                            }
                                            for (var candidate : work.get()) {
                                                if (future.isDone()) return;
                                                if (candidate
                                                        .label()
                                                        .toLowerCase(Locale.ROOT)
                                                        .contains(
                                                                request.search()
                                                                        .toLowerCase(Locale.ROOT)))
                                                    distinct.putIfAbsent(
                                                            candidate.value(), candidate);
                                            }
                                            var found = new ArrayList<>(distinct.values());
                                            int from = Math.min(request.offset(), found.size());
                                            int to =
                                                    (int)
                                                            Math.min(
                                                                    (long) from + request.limit(),
                                                                    found.size());
                                            future.complete(
                                                    new Batch(
                                                            found.subList(from, to),
                                                            to < found.size()));
                                        } catch (RuntimeException error) {
                                            future.completeExceptionally(error);
                                        } finally {
                                            synchronized (this) {
                                                pending.remove(future);
                                            }
                                        }
                                    });
                        } catch (RuntimeException error) {
                            pending.remove(future);
                            future.completeExceptionally(error);
                        }
                        return future;
                    }

                    /** {@inheritDoc} */
                    public synchronized void close() {
                        closed = true;
                        captured.set(null);
                        for (var future : pending) future.cancel(false);
                        pending.clear();
                    }
                };
            }
        };
    }
}
