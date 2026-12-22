package de.neitzel.chess.search;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.evaluation.EvaluationFeature;
import de.neitzel.chess.evaluation.PositionEvaluator;
import de.neitzel.chess.game.DrawClaim;
import de.neitzel.chess.game.GameResult;
import de.neitzel.chess.game.GameRules;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies the reference search against minimax, mate distances and the draw rules. */
class NegamaxTest {

    /** The static material-only evaluator shared by the search and its reference. */
    private static final Negamax SEARCH =
            new Negamax(position -> PositionEvaluator.evaluate(position, Set.of(EvaluationFeature.MATERIAL)).activeScore());

    /** Creates the test instance. */
    NegamaxTest() {
    }

    /** Finds current and announced repetitions only on the applicable history. */
    @Tag("CHESS-05")
    @Test
    void distinguishesCurrentAndAnnouncedRepetitionFromTheSameBoardAlone() {
        var losing = Fen.parse("4k3/7r/8/8/8/8/8/4K3 w - - 0 1");
        var path = new ArrayList<Position>();
        path.add(losing);
        for (String move : List.of("e1f1", "e8f8", "f1e1", "f8e8", "e1f1", "e8f8", "f1e1", "f8e8")) {
            path.add(ChessRules.play(path.getLast(), UciMove.parse(move)));
        }
        var search = new Negamax(position -> -100);
        var current = search.search(path, 0).claim().orElseThrow();
        assertEquals(DrawClaim.THREEFOLD_REPETITION, current.rule());
        assertTrue(current.announcedMove().isEmpty());
        assertTrue(search.search(List.of(path.getLast()), 0).claim().isEmpty());

        var announced = search.search(path.subList(0, 8), 0).claim().orElseThrow();
        assertEquals(DrawClaim.THREEFOLD_REPETITION, announced.rule());
        assertEquals(UciMove.parse("f8e8"), announced.announcedMove().orElseThrow());
    }

    /** Reuses an applicable table entry while respecting an incompatible history. */
    @Test
    void reusesTableOnlyWithMatchingSearchContext() {
        var position = Fen.parse("4k3/p7/8/8/3N4/8/8/4K3 w - - 0 1");
        var evaluations = new java.util.concurrent.atomic.AtomicInteger();
        var engine = new Negamax(board -> {
            evaluations.incrementAndGet();
            return PositionEvaluator.evaluate(board, Set.of(EvaluationFeature.MATERIAL)).activeScore();
        }, Negamax.Horizon.STATIC, 256);
        var table = engine.newTable();
        var incompatible = new ArrayList<Position>();
        incompatible.add(position);
        for (String move : List.of("d4f3", "e8f8", "f3d4", "f8e8")) {
            incompatible.add(ChessRules.play(incompatible.getLast(), UciMove.parse(move)));
        }
        var path = List.of(incompatible.getLast());
        var expected = engine.search(path, 2, -Negamax.INFINITY, Negamax.INFINITY, table, null);
        assertTrue(evaluations.getAndSet(0) > 0);
        assertEquals(expected, engine.search(path, 2, -Negamax.INFINITY, Negamax.INFINITY, table, null));
        assertEquals(0, evaluations.get());

        var expectedWithHistory = engine.search(incompatible, 2);
        evaluations.set(0);
        assertEquals(expectedWithHistory, engine.search(incompatible, 2, -Negamax.INFINITY, Negamax.INFINITY, table, null));
        assertTrue(evaluations.get() > 0);
    }

    /** Checks a fixed-window result with a null-move trial enabled. */
    @Test
    void nullMovePreservesAReferenceBoundInAnEqualMiddlegame() {
        var position = Fen.parse("r3k2r/ppp2ppp/2n5/3p4/3P4/2N5/PPP2PPP/R3K2R w KQkq - 0 12");
        var path = List.of(position);
        var engine = new Negamax(board -> PositionEvaluator.evaluate(board, Set.of(EvaluationFeature.MATERIAL)).activeScore(),
                Negamax.Horizon.STATIC, 0, new Negamax.Options(false, false, false, true));
        var exact = SEARCH.search(path, 4);
        var actual = engine.search(path, 4, exact.score(), exact.score() + 1);
        assertEquals(SearchResult.Bound.UPPER, actual.bound());
        assertEquals(exact.score(), actual.score());
    }

    /** Compares full-window negamax against explicit alternating max and min. */
    @Test
    void matchesMinimaxAndReportsWindowBounds() {
        Position position = Fen.parse("4k3/p7/8/8/3N4/8/8/4K3 w - - 0 1");
        int reference = minimax(List.of(position), 3, 0);
        assertEquals(reference, SEARCH.search(List.of(position), 3).score());
        SearchResult lowWindow = SEARCH.search(List.of(position), 3, reference - 20, reference - 10);
        assertEquals(SearchResult.Bound.LOWER, lowWindow.bound());
        assertTrue(lowWindow.score() <= reference);
        SearchResult highWindow = SEARCH.search(List.of(position), 3, reference + 10, reference + 20);
        assertEquals(SearchResult.Bound.UPPER, highWindow.bound());
        assertTrue(highWindow.score() >= reference);
    }

    /** Finds the shortest mates and prefers a win over a claimable draw. */
    @Test
    void scoresMateDistanceAndPrefersWinningOverClaiming() {
        Position one = Fen.parse("7k/8/5KQ1/8/8/8/8/8 w - - 100 80");
        SearchResult mateInOne = SEARCH.search(List.of(one), 1);
        assertEquals(Negamax.MATE - 1, mateInOne.score());
        assertEquals(List.of(UciMove.parse("g6g7")), mateInOne.principalVariation());
        assertTrue(mateInOne.claim().isEmpty());

        Position two = Fen.parse("7k/8/8/5K2/8/8/8/1Q6 w - - 0 1");
        assertTrue(SEARCH.search(List.of(two), 1).score() < Negamax.MATE - 100);
        SearchResult mateInTwo = SEARCH.search(List.of(two), 3);
        assertEquals(Negamax.MATE - 3, mateInTwo.score());
        assertEquals(3, mateInTwo.principalVariation().size());
        Position after = two;
        for (Move move : mateInTwo.principalVariation()) {
            after = ChessRules.play(after, move);
        }
        assertEquals(GameResult.Reason.CHECKMATE, GameRules.automaticResult(List.of(after)).orElseThrow().reason());
    }

    /** Resolves stalemate at the horizon and uses an announced draw when losing. */
    @Test
    void findsStalemateAndAnAnnouncedClaim() {
        Position stalemate = Fen.parse("7k/5K2/6Q1/8/8/8/8/8 b - - 0 1");
        assertEquals(0, SEARCH.search(List.of(stalemate), 0).score());
        Position losing = Fen.parse("4k3/8/8/8/8/8/8/R3K3 b - - 99 80");
        SearchResult result = SEARCH.search(List.of(losing), 1);
        assertEquals(0, result.score());
        SearchResult.Claim claim = result.claim().orElseThrow();
        assertEquals(DrawClaim.FIFTY_MOVE_RULE, claim.rule());
        assertFalse(claim.announcedMove().isEmpty());
        assertTrue(GameRules.canClaim(List.of(losing), claim.rule(), claim.announcedMove()));
    }

    /**
     * Computes an unpruned score from White's perspective on the claim-free test tree.
     *
     * @param path chronology to evaluate
     * @param depth remaining number of half-moves
     * @param ply distance from search root
     * @return the White-perspective minimax value
     */
    private static int minimax(List<Position> path, int depth, int ply) {
        Position position = path.getLast();
        var result = GameRules.automaticResult(path);
        if (result.isPresent()) {
            return result.get().winner().map(side -> side == Side.WHITE ? Negamax.MATE - ply : -Negamax.MATE + ply)
                    .orElse(0);
        }
        if (depth == 0) {
            return PositionEvaluator.evaluate(position, Set.of(EvaluationFeature.MATERIAL)).whiteScore();
        }
        boolean white = position.sideToMove() == Side.WHITE;
        int value = white ? -Negamax.INFINITY : Negamax.INFINITY;
        for (Move move : ChessRules.legalMoves(position)) {
            var next = new ArrayList<>(path);
            next.add(ChessRules.play(position, move));
            int child = minimax(next, depth - 1, ply + 1);
            value = white ? Math.max(value, child) : Math.min(value, child);
        }
        return value;
    }
}
