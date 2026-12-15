package de.neitzel.chess.analysis;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.concurrent.CancellationException;

import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.San;
import org.junit.jupiter.api.Test;

/** Checks exact claims independently from centipawn scores. */
final class DecisionReviewTest {
    /** Test fixture. */
    DecisionReviewTest() {}

    /** A playable block can still allow a mating capture. */
    @Test
    void checksReply() {
        var p = Fen.parse("6k1/5ppp/8/8/8/8/4BPPP/r5K1 w - - 0 1");
        var bad = San.parse(p, "Bd1");
        var good = San.parse(p, "Bf1");
        var result = DecisionReview.analyze(List.of(p), bad, good, () -> false);
        assertEquals(DecisionReview.Goal.DEFEND, result.goal());
        assertEquals(List.of(good), result.answers());
        assertEquals("Rxd1#", San.format(de.neitzel.chess.ChessRules.play(p, bad), result.refutation().orElseThrow()));
    }

    /** Verifies color inversion, multiple answers and discarded interrupted work. */
    @Test
    void checksBlack() {
        var p = Fen.parse("8/8/8/8/5q2/6k1/8/7K b - - 0 2");
        var move = San.parse(p, "Qf1#");
        var result = DecisionReview.analyze(List.of(p), move, move, () -> false);
        assertEquals(Side.BLACK, result.report().perspective());
        assertEquals(DecisionReview.Goal.MATE, result.goal());
        assertEquals(2, result.answers().size());
        assertThrows(CancellationException.class,
                () -> DecisionReview.analyze(List.of(Position.initial()), San.parse(Position.initial(), "e4"),
                        San.parse(Position.initial(), "d4"), () -> true));
    }
}
