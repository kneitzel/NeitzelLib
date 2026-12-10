package de.neitzel.chess.search;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.evaluation.EvaluationFeature;
import de.neitzel.chess.evaluation.PositionEvaluator;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies tactical horizon behavior and the difference between exchange and search values. */
class QuiescenceTest {

    /** Quieting search with a simple material estimate. */
    private static final Negamax SEARCH = new Negamax(
            position -> PositionEvaluator.evaluate(position, Set.of(EvaluationFeature.MATERIAL)).activeScore(),
            Negamax.Horizon.QUIESCENCE);

    /** Creates the test instance. */
    QuiescenceTest() {
    }

    /** Scores a specified pawn move without testing unrelated moves before the counter resets. */
    @Test
    void scoresPawnMoveAtTheHalfmoveCounterLimit() {
        Position root = Fen.parse("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 2147483647 1");
        assertEquals(0, StaticExchange.score(root, UciMove.parse("e2e4")));
    }

    /** Refutes a rook taking a pawn defended by another pawn. */
    @Test
    void searchesTheRecaptureBeyondTheDepthBoundary() {
        Position root = Fen.parse("4k3/8/2p5/3p4/8/8/8/3RK3 w - - 0 1");
        Move capture = UciMove.parse("d1d5");
        assertEquals(-400, StaticExchange.score(root, capture));
        Position after = ChessRules.play(root, capture);
        SearchResult reply = SEARCH.search(List.of(root, after), 0);
        assertEquals(100, reply.score());
        assertEquals(UciMove.parse("c6d5"), reply.principalVariation().getFirst());
        assertFalse(SEARCH.search(List.of(root), 1).principalVariation().getFirst().equals(capture));
    }

    /** Searches quiet check evasions and reports stalemate without stand-pat. */
    @Test
    void handlesCheckAndStalemateAtTheHorizon() {
        Position check = Fen.parse("k3r3/8/8/8/8/8/8/2B1K3 w - - 0 1");
        Move evasion = SEARCH.search(List.of(check), 0).principalVariation().getFirst();
        assertTrue(ChessRules.isLegal(check, evasion));
        assertFalse(StaticExchange.isTactical(check, evasion));
        Position stalemate = Fen.parse("7k/5K2/6Q1/8/8/8/8/8 b - - 0 1");
        assertEquals(0, SEARCH.search(List.of(stalemate), 0).score());
    }

    /** Includes quiet promotions and keeps a losing local exchange that forces mate. */
    @Test
    void searchesPromotionAndDoesNotPruneSacrifices() {
        Position promotion = Fen.parse("4k3/P7/8/8/8/8/8/4K3 w - - 0 1");
        assertEquals(UciMove.parse("a7a8q"), SEARCH.search(List.of(promotion), 0).principalVariation().getFirst());
        Position root = Fen.parse("8/8/5pR1/1Q4r1/5p2/5K1k/1p6/8 w - - 0 1");
        Move sacrifice = UciMove.parse("b5g5");
        assertTrue(StaticExchange.score(root, sacrifice) < 0);
        var result = SEARCH.search(List.of(root), 3);
        assertEquals(Negamax.MATE - 3, result.score());
        assertEquals(sacrifice, result.principalVariation().getFirst());
    }
}
