package de.neitzel.chess.endgame;

import java.util.List;

import org.junit.jupiter.api.Test;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.Square;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies the scope of geometric pawn motifs and the associated legal lines. */
class PawnEndgameTest {

    /** Creates the test instance. */
    PawnEndgameTest() {
    }

    /** Opposite active sides give different waiting kings and searched continuations. */
    @Test
    void explainsOppositionAndKeySquaresForBothMoveOrders() {
        Position white = Fen.parse("8/8/4k3/8/4K3/4P3/8/8 w - - 0 1");
        Position black = Fen.parse("8/8/4k3/8/4K3/4P3/8/8 b - - 0 1");
        var whiteToMove = PawnEndgame.analyze(List.of(white), 2);
        var blackToMove = PawnEndgame.analyze(List.of(black), 2);
        assertTrue(whiteToMove.find(PawnEndgame.Kind.OPPOSITION, Side.BLACK).isPresent());
        assertTrue(blackToMove.find(PawnEndgame.Kind.OPPOSITION, Side.WHITE).isPresent());
        assertTrue(blackToMove.find(PawnEndgame.Kind.ZUGZWANG_PRESSURE, Side.BLACK).isPresent());
        assertEquals(List.of(Square.parse("d5"), Square.parse("e5"), Square.parse("f5")),
                whiteToMove.find(PawnEndgame.Kind.KEY_SQUARES, Side.WHITE).orElseThrow().squares());
        assertNotEquals(whiteToMove.variation().getFirst(), blackToMove.variation().getFirst());
        checkLine(white, whiteToMove.variation());
        checkLine(black, blackToMove.variation());
    }

    /** Takes a double step on an unobstructed path and abstains when a king interferes. */
    @Test
    void handlesDoubleStepAndWithholdsTheSquareRuleForInterference() {
        var clear = PawnEndgame.analyze(List.of(Fen.parse("8/8/8/8/8/8/4P3/k6K w - - 0 1")), 1);
        var race = clear.find(PawnEndgame.Kind.OUTSIDE_PAWN_SQUARE, Side.WHITE).orElseThrow();
        assertEquals(List.of(Square.parse("e4"), Square.parse("e5"), Square.parse("e6"),
                Square.parse("e7"), Square.parse("e8")), race.squares());

        Position blocked = Fen.parse("8/8/8/8/8/4K3/4P3/k7 w - - 0 1");
        var obstructed = PawnEndgame.analyze(List.of(blocked), 1);
        assertTrue(obstructed.find(PawnEndgame.Kind.SQUARE_RULE_INCONCLUSIVE, Side.WHITE).isPresent());
        assertTrue(obstructed.find(PawnEndgame.Kind.OUTSIDE_PAWN_SQUARE, Side.WHITE).isEmpty());
    }

    /**
     * Replays every move in the illustrated line.
     *
     * @param position starting snapshot
     * @param variation moves to check
     */
    private static void checkLine(Position position, List<Move> variation) {
        Position current = position;
        for (Move move : variation) {
            assertTrue(ChessRules.isLegal(current, move));
            current = ChessRules.play(current, move);
        }
    }
}
