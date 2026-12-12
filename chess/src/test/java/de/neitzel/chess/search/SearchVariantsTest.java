package de.neitzel.chess.search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;
import java.util.function.ToIntFunction;

import org.junit.jupiter.api.Test;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.endgame.PawnEndgame;
import de.neitzel.chess.evaluation.PositionEvaluator;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;

/** Checks complete window methods and measures selective experiments on precise positions. */
final class SearchVariantsTest {

    /** White's queen sacrifice from the traditional finish of the Immortal Game. */
    private static final Position SACRIFICE = Fen.parse("r1bk2nr/p2p1pNp/n2B4/1p1NP2P/6P1/3P1Q2/P1P1K3/q5b1 w - - 1 22");
    /** A pawn ending in which the move obligation changes who has the opposition. */
    private static final Position ZUGZWANG = Fen.parse("8/8/4k3/8/4K3/4P3/8/8 w - - 0 1");

    /** Creates the test suite. */
    SearchVariantsTest() {
    }

    /** Compares complete PVS with alpha-beta at several fixed roots and depths. */
    @Test
    void fullResearchKeepsExactReferenceValues() {
        var baseline = engine(Negamax.Options.REFERENCE);
        var pvs = engine(new Negamax.Options(true, false, false, false));
        for (Position position : List.of(Position.initial(), SACRIFICE, ZUGZWANG)) {
            for (int depth = 1; depth <= 3; depth++) {
                var expected = baseline.search(List.of(position), depth);
                var actual = pvs.search(List.of(position), depth);
                assertEquals(expected.score(), actual.score());
                assertEquals(SearchResult.Bound.EXACT, actual.bound());
                assertFalse(actual.principalVariation().isEmpty());
                Position reached = position;
                for (Move move : actual.principalVariation()) {
                    reached = ChessRules.play(reached, move);
                }
            }
        }
    }

    /** Forces an aspiration failure and verifies that the full-width re-search replaces it. */
    @Test
    void expandsAnAspirationWindowOnAScoreJump() {
        ToIntFunction<Position> parity = position -> position.sideToMove() == Side.WHITE ? 250 : 0;
        var options = new Negamax.Options(false, true, false, false);
        var search = new IterativeSearch(new Negamax(parity, Negamax.Horizon.STATIC, 0, options));
        var result = search.search(List.of(Position.initial()), SearchLimits.depth(2), () -> false, ignored -> { });
        var reference = new Negamax(parity).search(List.of(Position.initial()), 2);
        assertEquals(250, reference.score());
        assertEquals(reference, result.completed().orElseThrow());
    }

    /** Compares LMR and null move separately on a queen sacrifice and a small opposition position. */
    @Test
    void measuresSelectiveSearchAndGuardsZugzwang() {
        assertFalse(Negamax.nullMoveEligible(ZUGZWANG));
        assertTrue(Negamax.nullMoveEligible(Position.initial()));
        assertTrue(PawnEndgame.analyze(List.of(ZUGZWANG), 0).find(PawnEndgame.Kind.OPPOSITION, Side.BLACK).isPresent());
        for (Position position : List.of(SACRIFICE, ZUGZWANG)) {
            var reference = run(position, Negamax.Options.REFERENCE);
            var reduced = run(position, new Negamax.Options(false, false, true, false));
            var nullTrial = run(position, new Negamax.Options(false, false, false, true));
            System.out.printf(Locale.ROOT, "%s ref=%d/%d lmr=%d/%d null=%d/%d%n", Fen.format(position),
                    score(reference), reference.visitedNodes(), score(reduced), reduced.visitedNodes(),
                    score(nullTrial), nullTrial.visitedNodes());
            assertEquals(score(reference), score(nullTrial));
            if (position == SACRIFICE) {
                assertEquals(Negamax.MATE - 3, score(reference));
                assertEquals(Negamax.MATE - 3, score(reduced));
                assertEquals("f3f6", UciMove.format(reduced.bestMove().orElseThrow()));
            }
        }
    }

    /**
     * Runs a measured four-half-move iteration comparison.
     *
     * @param position fixed root
     * @param options one selected experiment or baseline
     * @return complete report including visits
     */
    private static SearchReport run(Position position, Negamax.Options options) {
        return new IterativeSearch(engine(options)).search(List.of(position), SearchLimits.depth(4),
                () -> false, ignored -> { });
    }

    /**
     * Resolves the final completed score.
     *
     * @param report completed reference or experimental run
     * @return root-side score at its target depth
     */
    private static int score(SearchReport report) {
        assertEquals(4, report.depth());
        return report.completed().orElseThrow().score();
    }

    /**
     * Creates the same static evaluator for all window and selective variants.
     *
     * @param options exact or selective switches
     * @return configured engine
     */
    private static Negamax engine(Negamax.Options options) {
        return new Negamax(position -> PositionEvaluator.evaluate(position).activeScore(), Negamax.Horizon.STATIC, 0, options);
    }
}
