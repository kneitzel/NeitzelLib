package de.neitzel.chess.search;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.game.GameRules;

/** Repeats fixed-depth search while retaining only fully searched iterations. */
public final class IterativeSearch {

    /** Half-width in centipawns for the first aspiration trial. */
    private static final int ASPIRATION = 40;
    /** Fixed-depth engine configuration, shared across invocations. */
    private final Negamax engine;
    /** Clock used for each independent request. */
    private final LongSupplier clock;

    /**
     * Creates an iterative search using the JVM monotonic clock.
     *
     * @param engine configured search engine
     */
    public IterativeSearch(Negamax engine) {
        this(engine, System::nanoTime);
    }

    /**
     * Creates an iterative search using an injectable monotonic clock.
     *
     * @param engine configured search engine
     * @param clock clock in nanoseconds
     */
    public IterativeSearch(Negamax engine, LongSupplier clock) {
        this.engine = Objects.requireNonNull(engine, "engine");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Searches until the first limit or stop request.
     * The listener receives only fully completed iterations on the search thread.
     *
     * @param path known chronology of the root
     * @param limits search limits
     * @param cancelled caller-defined cancellation signal
     * @param progress consumer of completed iteration reports
     * @return final report with the last completed result or a legal fallback
     * @throws IllegalArgumentException if the path is empty
     */
    public SearchReport search(List<Position> path, SearchLimits limits, BooleanSupplier cancelled,
                               Consumer<SearchReport> progress) {
        if (path.isEmpty()) {
            throw new IllegalArgumentException("Search requires a root position");
        }
        var budget = new SearchBudget(limits, clock, cancelled);
        List<Position> history = List.copyOf(path);
        ChessRules.LegalMoves legal = ChessRules.legalMoveSet(history.getLast());
        if (GameRules.automaticResult(history, legal).isPresent()) {
            SearchResult terminal = engine.search(history, 0);
            return new SearchReport(Optional.of(terminal), 0, budget.nodes(), budget.elapsed(), Optional.empty(),
                    SearchReport.Reason.TERMINAL);
        }

        Optional<Move> fallback = legal.moves().stream().findFirst();
        Optional<SearchResult> completed = Optional.empty();
        int lastDepth = 0;
        var table = engine.newTable();
        SearchReport.Reason reason = SearchReport.Reason.DEPTH_LIMIT;
        try {
            for (int depth = 1; depth <= limits.maxDepth(); depth++) {
                SearchResult result = searchDepth(history, depth, completed, table, budget);
                budget.checkpoint();
                completed = Optional.of(result);
                lastDepth = depth;
                progress.accept(new SearchReport(completed, lastDepth, budget.nodes(), budget.elapsed(), fallback,
                        SearchReport.Reason.ITERATION_COMPLETED));
            }
        } catch (SearchBudget.Abort abort) {
            reason = abort.reason();
        }
        return new SearchReport(completed, lastDepth, budget.nodes(), budget.elapsed(), fallback, reason);
    }

    /**
     * Tries a narrow root window and completes a full re-search when its value lies outside.
     *
     * @param history known root path
     * @param depth current target depth
     * @param previous completed prior iteration
     * @param table request-scoped transposition table, if enabled
     * @param budget common remaining time and node allowance
     * @return a completed result with a full-width equivalent bound
     */
    private SearchResult searchDepth(List<Position> history, int depth, Optional<SearchResult> previous,
                                     TranspositionTable table, SearchBudget budget) {
        if (engine.usesAspiration() && previous.isPresent()) {
            int estimate = previous.orElseThrow().score();
            if (Math.abs(estimate) < Negamax.MATE - Negamax.MAX_PLY) {
                SearchResult trial = engine.search(history, depth, estimate - ASPIRATION, estimate + ASPIRATION,
                        table, budget);
                if (trial.bound() == SearchResult.Bound.EXACT) {
                    return trial;
                }
            }
        }
        return engine.search(history, depth, -Negamax.INFINITY, Negamax.INFINITY, table, budget);
    }
}
