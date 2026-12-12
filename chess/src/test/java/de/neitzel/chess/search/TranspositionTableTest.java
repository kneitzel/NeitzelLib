package de.neitzel.chess.search;

import java.util.List;

import org.junit.jupiter.api.Test;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Position;
import de.neitzel.chess.Zobrist;
import de.neitzel.chess.evaluation.PositionEvaluator;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies conservative cache reuse independent of the raw board-state key. */
class TranspositionTableTest {

    /** Creates the test instance. */
    TranspositionTableTest() {
    }

    /** Rejects a different board on a colliding key and an invalid first move. */
    @Test
    void rejectsCollisionsAndInvalidHashMoves() {
        Position root = Position.initial();
        Position child = ChessRules.play(root, UciMove.parse("e2e4"));
        var table = new TranspositionTable(1);
        long key = Zobrist.key(root);
        table.store(key, List.of(child), 1, 0, 0, SearchResult.Bound.EXACT, List.of(UciMove.parse("e7e5")));
        assertTrue(table.probe(key, root, ChessRules.legalMoves(root)).isEmpty());
        table.store(key, List.of(root), 1, 0, 0, SearchResult.Bound.EXACT, List.of(UciMove.parse("e2e5")));
        assertTrue(table.probe(key, root, ChessRules.legalMoves(root)).isEmpty());
    }

    /** Normalizes mate scores and protects depths and rule context. */
    @Test
    void checksRuleHistoryAndNormalizesMates() {
        Position root = Fen.parse("4k3/8/8/8/8/8/8/R3K3 w - - 8 20");
        Position changedClock = Fen.parse("4k3/8/8/8/8/8/8/R3K3 w - - 99 20");
        Position prior = Fen.parse("8/4k3/8/8/8/8/8/R3K3 b - - 7 19");
        var table = new TranspositionTable(64);
        long key = Zobrist.key(root);
        table.store(key, List.of(prior, root), 2, 4, Negamax.MATE - 7, SearchResult.Bound.EXACT,
                List.of(UciMove.parse("a1a2")));
        var value = table.probe(key, root, ChessRules.legalMoves(root)).orElseThrow();
        assertEquals(Negamax.MATE - 11, value.scoreAt(8));
        assertTrue(value.matchesContext(List.of(prior, root), 2));
        assertFalse(value.matchesContext(List.of(prior, root), 3));
        assertFalse(value.matchesContext(List.of(root), 2));
        assertEquals(key, Zobrist.key(changedClock));
        assertFalse(value.matchesContext(List.of(prior, changedClock), 2));
    }

    /** Checks agreement between cached and uncached fixed-depth root values. */
    @Test
    void preservesScoresWithCacheEnabled() {
        Position position = Fen.parse("4k3/p7/8/8/3N4/8/8/4K3 w - - 0 1");
        var reference = new Negamax(p -> PositionEvaluator.evaluate(p).activeScore());
        var cached = new Negamax(p -> PositionEvaluator.evaluate(p).activeScore(), Negamax.Horizon.STATIC, 256);
        assertEquals(reference.search(List.of(position), 3).score(), cached.search(List.of(position), 3).score());
    }
    /** Reuses exact scores and inclusive window cutoffs only at matching depth and history. */
    @Test
    void cachesOnlyProvenWindowResults() {
        var history = List.of(Position.initial());
        for (var bound : SearchResult.Bound.values()) {
            var entry = new TranspositionTable.Entry(0, history, 2, 10, bound, List.of());
            for (int score : List.of(9, 10, 11, 12, 13)) {
                boolean expected = bound == SearchResult.Bound.EXACT
                        || bound == SearchResult.Bound.UPPER && score <= 10
                        || bound == SearchResult.Bound.LOWER && score >= 12;
                assertEquals(expected, entry.canReuse(history, 2, score, 10, 12));
                assertFalse(entry.canReuse(history, 3, score, 10, 12));
            }
        }
    }

}
