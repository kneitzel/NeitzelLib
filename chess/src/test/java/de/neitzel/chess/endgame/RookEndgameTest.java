package de.neitzel.chess.endgame;

import org.junit.jupiter.api.Test;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.notation.UciMove;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies the two independently checked rook-endgame examples. */
class RookEndgameTest {

    /** Creates the test instance. */
    RookEndgameTest() {
    }

    /** Replays the bridge for the original, color-mirrored and file-mirrored boards. */
    @Test
    void explainsAndMirrorsLucena() {
        Position white = Fen.parse("6K1/4k1P1/8/8/8/7r/8/5R2 w - - 0 1");
        Position black = Fen.parse("5r2/8/7R/8/8/8/4K1p1/6k1 b - - 0 1");
        Position reflected = Fen.parse("1K6/1P1k4/8/8/8/r7/8/2R5 w - - 0 1");
        check(white, RookEndgame.Kind.LUCENA, RookEndgame.Outcome.PAWN_SIDE_WIN, "e4g4");
        check(black, RookEndgame.Kind.LUCENA, RookEndgame.Outcome.PAWN_SIDE_WIN, "e5g5");
        check(reflected, RookEndgame.Kind.LUCENA, RookEndgame.Outcome.PAWN_SIDE_WIN, "d4b4");
    }

    /** Replays the third-rank barrier and checks that near misses have no verified result. */
    @Test
    void explainsPhilidorAndDeclinesNearMisses() {
        Position defense = Fen.parse("1r2k3/R7/8/4PK2/8/8/8/8 b - - 0 1");
        check(defense, RookEndgame.Kind.PHILIDOR, RookEndgame.Outcome.DRAW, "f1g1");
        assertTrue(RookEndgame.analyze(Fen.parse("1r1k4/R7/8/4PK2/8/8/8/8 b - - 0 1")).isEmpty());
        assertTrue(RookEndgame.analyze(Fen.parse("6K1/6P1/5k2/8/8/7r/8/5R2 w - - 0 1")).isEmpty());
        assertTrue(RookEndgame.analyze(Fen.parse("6K1/4k1P1/8/8/8/7r/8/5R2 w - - 99 55"))
                .orElseThrow().evidence().isEmpty());
    }

    /**
     * Confirms the expected reference outcome and each move of the illustrative line.
     *
     * @param start starting arrangement
     * @param kind expected geometric pattern
     * @param outcome reference value verified independently
     * @param finalMove end of the demonstration line
     */
    private static void check(Position start, RookEndgame.Kind kind, RookEndgame.Outcome outcome, String finalMove) {
        RookEndgame.Plan plan = RookEndgame.analyze(start).orElseThrow();
        assertEquals(kind, plan.kind());
        assertTrue(!plan.keySquares().isEmpty());
        var evidence = plan.evidence().orElseThrow();
        assertEquals(outcome, evidence.outcome());
        Position position = start;
        for (Move move : evidence.line()) {
            position = ChessRules.play(position, move);
        }
        assertEquals(UciMove.parse(finalMove), evidence.line().getLast());
    }
}
