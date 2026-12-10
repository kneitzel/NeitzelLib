package de.neitzel.chess.search;

import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/** Tracks time, cancellation and visited nodes within a single search request. */
final class SearchBudget {

    /** Limits selected for this invocation. */
    private final SearchLimits limits;
    /** Monotonic nanosecond clock. */
    private final LongSupplier clock;
    /** Caller-owned cancellation signal. */
    private final BooleanSupplier cancelled;
    /** Timestamp at the beginning of the request. */
    private final long started;
    /** Maximum time available for traversal, excluding the reserve. */
    private final long traversalNanos;
    /** Number of visited nodes in completed and partial iterations. */
    private long nodes;

    /**
     * Starts the time and node budget for a new search.
     *
     * @param limits selected limits
     * @param clock monotonic time source
     * @param cancelled signal checked during traversal
     */
    SearchBudget(SearchLimits limits, LongSupplier clock, BooleanSupplier cancelled) {
        this.limits = limits;
        this.clock = clock;
        this.cancelled = cancelled;
        started = clock.getAsLong();
        traversalNanos = limits.time().toNanos() - limits.reserve().toNanos();
    }

    /** Checks whether the search may continue a potentially expensive operation. */
    void checkpoint() {
        if (cancelled.getAsBoolean()) {
            throw new Abort(SearchReport.Reason.STOP_REQUESTED);
        }
        if (elapsed() >= traversalNanos) {
            throw new Abort(SearchReport.Reason.TIME_LIMIT);
        }
    }

    /** Checks the limits and records one visited node. */
    void visit() {
        checkpoint();
        if (nodes >= limits.maxNodes()) {
            throw new Abort(SearchReport.Reason.NODE_LIMIT);
        }
        nodes++;
    }

    /**
     * Gets the number of visited nodes.
     *
     * @return nodes admitted by the budget
     */
    long nodes() {
        return nodes;
    }

    /**
     * Gets elapsed time since the request began.
     *
     * @return monotonic elapsed nanoseconds
     */
    long elapsed() {
        return clock.getAsLong() - started;
    }

    /** Internal signal that unwinds an incomplete iteration without publishing a value. */
    static final class Abort extends RuntimeException {

        /** Java serialization version. */
        private static final long serialVersionUID = 1L;
        /** Condition that stopped the search. */
        private final SearchReport.Reason reason;

        /**
         * Creates an abort with a reason and no stack trace.
         *
         * @param reason condition that ended the request
         */
        Abort(SearchReport.Reason reason) {
            super(null, null, false, false);
            this.reason = reason;
        }

        /**
         * Returns the condition reported to the caller.
         *
         * @return the stop reason
         */
        SearchReport.Reason reason() {
            return reason;
        }
    }
}
