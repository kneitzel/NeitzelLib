package de.neitzel.chess.evaluation;

import java.util.Set;

import org.junit.jupiter.api.Test;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.Position;
import de.neitzel.chess.notation.UciMove;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Verifies the phase blend and both score perspectives. */
class PositionEvaluatorTest {

    /** Creates the test instance. */
    PositionEvaluatorTest() {
    }

    /** Reproduces a hand calculation and mirrors color and active side. */
    @Test
    void blendsTheTermsAndMirrorsColors() {
        var base = Set.of(EvaluationFeature.MATERIAL, EvaluationFeature.PIECE_SQUARE);
        var original = PositionEvaluator.evaluate(Fen.parse("4k3/p7/8/8/3N4/8/8/4K3 w - - 0 1"), base);
        var mirrored = PositionEvaluator.evaluate(Fen.parse("4k3/8/8/3n4/8/8/P7/4K3 b - - 0 1"), base);
        assertEquals(1, original.middleGameWeight());
        assertEquals(23, original.endgameWeight());
        assertEquals(232, original.whiteScore());
        assertEquals(-232, mirrored.whiteScore());
        assertEquals(original.activeScore(), mirrored.activeScore());
        assertEquals(0, PositionEvaluator.evaluate(Position.initial()).whiteScore());
    }

    /** Caps the blend when promotion adds more phase units than the starting material. */
    @Test
    void promotionCannotExceedTheMiddleGameWeight() {
        String fen = "rnbqkb1r/Pppppppp/8/8/8/8/1PPPPPPP/RNBQKBNR w KQkq - 0 1";
        Position position = Fen.parse(fen);
        Position promoted = ChessRules.play(position, UciMove.parse("a7b8q"));
        var value = PositionEvaluator.evaluate(promoted);
        assertEquals(24, value.middleGameWeight());
        assertEquals(0, value.endgameWeight());
    }

    /** Disables all positional terms without changing the piece values. */
    @Test
    void materialOnlyReturnsTheUnblendedMaterialDifference() {
        Position position = Fen.parse("4k3/p7/8/8/3N4/8/8/4K3 w - - 0 1");
        var evaluation = PositionEvaluator.evaluate(position, Set.of(EvaluationFeature.MATERIAL));
        assertEquals(220, evaluation.whiteScore());
        assertEquals(4, evaluation.contributions().size());
        assertEquals(0, PositionEvaluator.evaluate(position, Set.of()).whiteScore());
    }
}
