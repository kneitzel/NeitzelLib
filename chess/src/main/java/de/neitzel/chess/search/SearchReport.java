package de.neitzel.chess.search;

import java.util.Optional;

import de.neitzel.chess.Move;

/**
 * Outcome of iterative deepening, including a legal fallback when no iteration finishes.
 *
 * @param completed last fully searched iteration, if available
 * @param depth depth of the completed iteration, zero before the first
 * @param visitedNodes number of nodes entered during the entire request
 * @param elapsedNanos elapsed monotonic time
 * @param fallback deterministic legal move kept in reserve, if applicable
 * @param reason reason the request stopped
 */
public record SearchReport(Optional<SearchResult> completed, int depth, long visitedNodes, long elapsedNanos,
                           Optional<Move> fallback, Reason reason) {

    /**
     * Returns the completed first move or a legal fallback.
     *
     * @return selected move, empty when the result chooses a claim or the root is terminal
     */
    public Optional<Move> bestMove() {
        if (completed.isEmpty()) {
            return fallback;
        }
        return completed.orElseThrow().principalVariation().stream().findFirst();
    }

    /** The condition that ended iterative deepening. */
    public enum Reason {
        /** A progress notification after a complete depth. */
        ITERATION_COMPLETED,
        /** The depth limit was completed. */
        DEPTH_LIMIT,
        /** The node count reached the budget. */
        NODE_LIMIT,
        /** The remaining time fell into the configured reserve. */
        TIME_LIMIT,
        /** The caller requested cancellation. */
        STOP_REQUESTED,
        /** The quiescence traversal guard prevented a complete iteration. */
        TRAVERSAL_LIMIT,
        /** The position was already terminal. */
        TERMINAL,
        /** An external engine finalized its request without a wire-level stop reason. */
        EXTERNAL_COMPLETION
    }
}
