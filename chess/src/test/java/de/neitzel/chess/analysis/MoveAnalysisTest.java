package de.neitzel.chess.analysis;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.evaluation.EvaluationFeature;
import de.neitzel.chess.evaluation.PositionEvaluator;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;
import de.neitzel.chess.search.IterativeSearch;
import de.neitzel.chess.search.Negamax;
import de.neitzel.chess.search.SearchLimits;
import de.neitzel.chess.search.SearchReport;
import de.neitzel.chess.search.SearchResult;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Verifies candidate scores, tactical replies and positional explanations. */
class MoveAnalysisTest {

    /** Analyzer using material for search and full positional terms for explanations. */
    private static final MoveAnalysis ANALYZER = new MoveAnalysis(new IterativeSearch(new Negamax(
            position -> PositionEvaluator.evaluate(position, Set.of(EvaluationFeature.MATERIAL)).activeScore())),
            PositionEvaluator::evaluate);

    /** Creates the test instance. */
    MoveAnalysisTest() {
    }

    /** Retains the played move and explains its tactical refutation for either color. */
    @Test
    void explainsACaptureAndItsReplyFromTheMoverPerspective() {
        Position white = Fen.parse("4k3/8/2p5/3p4/8/8/8/3RK3 w - - 0 1");
        Position black = Fen.parse("3rk3/8/8/8/3P4/2P5/8/4K3 b - - 0 1");
        assertRefutation(white, "d1d5", "c6d5");
        assertRefutation(black, "d8d4", "c3d4");
    }

    /** Exposes a positive development term for a played knight move. */
    @Test
    void explainsAPositionalImprovement() {
        var report = ANALYZER.analyze(List.of(Position.initial()), SearchLimits.depth(1), 2,
                Optional.of(UciMove.parse("g1f3")), () -> false);
        var delta = report.played().orElseThrow().deltas().stream()
                .filter(difference -> difference.feature() == EvaluationFeature.DEVELOPMENT).findFirst().orElseThrow();
        assertTrue(delta.numerator() > 0);
    }

    /** Keeps mate typed separately and exposes absence of a completed score after a budget stop. */
    @Test
    void distinguishesMateAndMissingScores() {
        Position root = Fen.parse("7k/8/5KQ1/8/8/8/8/8 w - - 0 1");
        var mate = ANALYZER.analyze(List.of(root), SearchLimits.depth(1), 1, Optional.empty(), () -> false);
        assertEquals(new MoveAnalysis.Mate(1), mate.ranked().getFirst().line().orElseThrow().score());

        var noTime = new SearchLimits(1, 0, Duration.ZERO, Duration.ZERO);
        var partial = ANALYZER.analyze(List.of(Position.initial()), noTime, 1, Optional.empty(), () -> false);
        assertTrue(partial.ranked().getFirst().line().isEmpty());
        assertEquals(SearchReport.Reason.TIME_LIMIT, partial.ranked().getFirst().stopReason());
    }

    /**
     * Checks that an inferior played move has an explicit reply and negative score.
     *
     * @param position starting board
     * @param played played UCI move
     * @param reply refutation in UCI notation
     */
    private static void assertRefutation(Position position, String played, String reply) {
        Move move = UciMove.parse(played);
        var report = ANALYZER.analyze(List.of(position), SearchLimits.depth(1), 1, Optional.of(move), () -> false);
        assertEquals(position.sideToMove(), report.perspective());
        var line = report.played().orElseThrow().line().orElseThrow();
        assertEquals(List.of(move, UciMove.parse(reply)), line.variation());
        assertEquals(new MoveAnalysis.Centipawns(-100), line.score());
        assertEquals(2, line.depth());
        assertEquals(SearchResult.Bound.EXACT, line.bound());
        assertTrue(report.ranked().stream().noneMatch(candidate -> candidate.move().equals(move)));
    }
}
