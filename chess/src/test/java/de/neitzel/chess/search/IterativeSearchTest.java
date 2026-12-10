package de.neitzel.chess.search;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Piece;
import de.neitzel.chess.PieceType;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.Square;
import de.neitzel.chess.notation.Fen;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies the behavior of full, interrupted and time-limited iterations. */
class IterativeSearchTest {

    /** Creates the test instance. */
    IterativeSearchTest() {
    }

    /** Keeps one legal fallback when cancellation arrives before the first node. */
    @Test
    void returnsAFallbackBeforeTheFirstIteration() {
        Position root = Position.initial();
        var report = new IterativeSearch(new Negamax(position -> 0))
                .search(List.of(root), SearchLimits.depth(2), () -> true, progress -> { });
        assertEquals(SearchReport.Reason.STOP_REQUESTED, report.reason());
        assertEquals(0, report.visitedNodes());
        assertTrue(report.completed().isEmpty());
        assertTrue(ChessRules.isLegal(root, report.bestMove().orElseThrow()));
    }

    /** Uses one node allowance across iterations and reports the last completed result. */
    @Test
    void retainsCompletedDepthWhenTheNextIterationHitsTheNodeLimit() {
        Position root = Position.initial();
        var updates = new ArrayList<SearchReport>();
        var limits = new SearchLimits(3, 25, Duration.ofSeconds(1), Duration.ZERO);
        var report = new IterativeSearch(new Negamax(position -> 0), () -> 100)
                .search(List.of(root), limits, () -> false, updates::add);
        assertEquals(SearchReport.Reason.NODE_LIMIT, report.reason());
        assertEquals(25, report.visitedNodes());
        assertEquals(1, report.depth());
        assertEquals(1, updates.size());
        assertEquals(updates.getFirst().completed(), report.completed());
        assertTrue(ChessRules.isLegal(root, report.bestMove().orElseThrow()));
    }

    /** Reserves end-of-request time using a reproducible monotonic clock. */
    @Test
    void stopsInsideTheTimeAllowanceIncludingReserve() {
        Position root = Position.initial();
        AtomicLong clock = new AtomicLong();
        var runner = new IterativeSearch(new Negamax(position -> 0), () -> clock.getAndAdd(5));
        var limits = new SearchLimits(3, Long.MAX_VALUE, Duration.ofNanos(100), Duration.ofNanos(20));
        var report = runner.search(List.of(root), limits, () -> false, progress -> { });
        assertEquals(SearchReport.Reason.TIME_LIMIT, report.reason());
        assertTrue(report.elapsedNanos() >= 80 && report.elapsedNanos() < 100);
        assertTrue(ChessRules.isLegal(root, report.bestMove().orElseThrow()));
    }

    /** Cancels while evaluating an exchange at the quiescence horizon and then calls the engine again. */
    @Test
    void restoresThePathAfterCancellationInQuiescence() {
        Position root = Fen.parse("4k3/8/2p5/3p4/8/8/8/3RK3 w - - 0 1");
        var stop = new AtomicBoolean();
        Square d5 = Square.parse("d5");
        var runner = new IterativeSearch(new Negamax(position -> {
            if (new Piece(Side.WHITE, PieceType.ROOK).equals(position.pieces().get(d5))) {
                stop.set(true);
            }
            return 0;
        }, Negamax.Horizon.QUIESCENCE, 64));
        var history = new ArrayList<>(List.of(root));
        var cancelled = runner.search(history, SearchLimits.depth(2), stop::get, progress -> { });
        assertEquals(SearchReport.Reason.STOP_REQUESTED, cancelled.reason());
        assertTrue(cancelled.visitedNodes() > 1);
        assertEquals(List.of(root), history);
        assertTrue(ChessRules.isLegal(root, cancelled.bestMove().orElseThrow()));
        var completed = runner.search(history, SearchLimits.depth(2), () -> false, progress -> { });
        assertEquals(SearchReport.Reason.DEPTH_LIMIT, completed.reason());
        assertEquals(2, completed.depth());
        assertEquals(List.of(root), history);
    }
}
