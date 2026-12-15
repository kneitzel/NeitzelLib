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
        Position white = Fen.parse("5K2/1k3P2/8/8/8/7r/2R5/8 w - - 0 1");
        Position black = Fen.parse("8/2r5/7R/8/8/8/1K3p2/5k2 b - - 0 1");
        Position reflected = Fen.parse("2K5/2P3k1/8/8/8/r7/5R2/8 w - - 0 1");
        check(white, RookEndgame.Kind.LUCENA, RookEndgame.Outcome.PAWN_SIDE_WIN, "c4f4");
        check(black, RookEndgame.Kind.LUCENA, RookEndgame.Outcome.PAWN_SIDE_WIN, "c5f5");
        check(reflected, RookEndgame.Kind.LUCENA, RookEndgame.Outcome.PAWN_SIDE_WIN, "f4c4");
    }

    /** Replays the switch from the third rank to rear checks in both orientations. */
    @Test
    void explainsAndMirrorsPhilidor() {
        Position white = Fen.parse("5k2/4R3/r7/5PK1/8/8/8/8 w - - 0 1");
        Position black = Fen.parse("8/8/8/8/5pk1/R7/4r3/5K2 b - - 0 1");
        Position reflected = Fen.parse("2k5/3R4/7r/1KP5/8/8/8/8 w - - 0 1");
        check(white, RookEndgame.Kind.PHILIDOR, RookEndgame.Outcome.DRAW, "f1e1");
        check(black, RookEndgame.Kind.PHILIDOR, RookEndgame.Outcome.DRAW, "f8e8");
        check(reflected, RookEndgame.Kind.PHILIDOR, RookEndgame.Outcome.DRAW, "c1d1");
    }

    /** Rejects misplaced kings and withholds evidence for a different clock or rook placement. */
    @Test
    void declinesNearMisses() {
        assertTrue(RookEndgame.analyze(Fen.parse("3k4/4R3/r7/5PK1/8/8/8/8 w - - 0 1")).isEmpty());
        assertTrue(RookEndgame.analyze(Fen.parse("5K2/5P2/4k3/8/8/7r/2R5/8 w - - 0 1")).isEmpty());
        assertTrue(RookEndgame.analyze(Fen.parse("5K2/1k3P2/8/8/8/7r/2R5/8 w - - 99 55"))
                .orElseThrow().evidence().isEmpty());
        assertTrue(RookEndgame.analyze(Fen.parse("5k2/4R3/1r6/5PK1/8/8/8/8 w - - 0 1"))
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
        assertEquals(kind == RookEndgame.Kind.PHILIDOR, ChessRules.isInCheck(position, position.sideToMove()));
        assertEquals(UciMove.parse(finalMove), evidence.line().getLast());
    }
}
