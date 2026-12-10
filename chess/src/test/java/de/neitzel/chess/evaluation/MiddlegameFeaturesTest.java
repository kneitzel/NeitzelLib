package de.neitzel.chess.evaluation;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.Position;
import de.neitzel.chess.Square;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies isolated feature differences and explanation arithmetic. */
class MiddlegameFeaturesTest {

    /** Creates the test instance. */
    MiddlegameFeaturesTest() {
    }

    /**
     * Compares a feature contribution at one square between two positions.
     *
     * @param feature selected feature name
     * @param origin contributing square
     * @param favorable position expected to produce a different term
     * @param comparison position with the feature changed
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "MOBILITY | a1 | 4k3/8/8/8/8/8/8/R3K3 w - - 0 1 | 4k3/8/8/8/8/8/P7/R3K3 w - - 0 1",
            "DEVELOPMENT | c3 | 4k3/8/8/8/8/2N5/8/4K3 w - - 0 1 | 4k3/8/8/8/8/8/8/1N2K3 w - - 0 1",
            "CENTER_CONTROL | c2 | 4k3/8/8/8/8/8/2B5/4K3 w - - 0 1 | 4k3/8/8/8/8/3P4/2B5/4K3 w - - 0 1",
            "ROOK_FILE | d1 | 4k3/8/8/8/8/8/8/3RK3 w - - 0 1 | 4k3/8/8/8/8/8/3P4/3RK3 w - - 0 1",
            "BISHOP_PAIR | c1 | 4k3/8/8/8/8/8/8/2B1KB2 w - - 0 1 | 4k3/8/8/8/8/4B3/8/2B1K3 w - - 0 1",
            "KING_ATTACK | c4 | 7k/8/8/8/2B5/8/8/4K1R1 w - - 0 1 | 7k/8/8/3P4/2B5/8/8/4K1R1 w - - 0 1",
            "PAWN_SHIELD | g1 | 4k3/8/8/8/8/8/5PP1/6K1 w - - 0 1 | 4k3/8/8/8/8/6P1/5P2/6K1 w - - 0 1",
            "ISOLATED_PAWN | d4 | 4k3/8/8/8/3P4/8/8/4K3 w - - 0 1 | 4k3/8/8/8/3P4/4P3/8/4K3 w - - 0 1",
            "DOUBLED_PAWN | d2 | 4k3/8/8/8/3P4/8/3P4/4K3 w - - 0 1 | 4k3/8/8/8/4P3/8/3P4/4K3 w - - 0 1",
            "PASSED_PAWN | d5 | 4k3/8/3n4/3P4/8/8/8/4K3 w - - 0 1 | 4k3/8/n7/3P4/8/8/8/4K3 w - - 0 1"
    })
    void isolatesEachFeature(EvaluationFeature feature, String origin, String favorable, String comparison) {
        Square square = Square.parse(origin);
        assertNotEquals(termAt(favorable, feature, square), termAt(comparison, feature, square));
    }

    /** Links the king attack to both attackers and exposes the passed pawn's blocked square. */
    @Test
    void explainsKingZoneAndPassedPawnAndReconstructsTheTotal() {
        var attack = PositionEvaluator.evaluate(Fen.parse("7k/8/8/8/2B5/8/8/4K1R1 w - - 0 1"),
                Set.of(EvaluationFeature.KING_ATTACK));
        assertEquals(2, attack.contributions().size());
        assertTrue(attack.contributions().stream().allMatch(term -> term.relatedSquares().contains(Square.parse("g8"))));

        Position block = Fen.parse("4k3/8/3n4/3P4/8/8/8/4K3 w - - 0 1");
        Evaluation result = PositionEvaluator.evaluate(block);
        var passed = result.contributions().stream().filter(term -> term.feature() == EvaluationFeature.PASSED_PAWN)
                .findFirst().orElseThrow();
        assertEquals(List.of(Square.parse("d6")), passed.relatedSquares());
        assertEquals(20, passed.endgame());
        int weighted = result.contributions().stream()
                .mapToInt(term -> term.middleGame() * result.middleGameWeight() + term.endgame() * result.endgameWeight())
                .sum();
        assertEquals(weighted / 24, result.whiteScore());
    }

    /**
     * Finds the middle-game term at one origin.
     *
     * @param fen source position
     * @param feature selected feature
     * @param square location to inspect
     * @return the sum for that feature and square
     */
    private static int termAt(String fen, EvaluationFeature feature, Square square) {
        return PositionEvaluator.evaluate(Fen.parse(fen), Set.of(feature)).contributions().stream()
                .filter(term -> term.square().equals(square)).mapToInt(Evaluation.Contribution::middleGame).sum();
    }
}
