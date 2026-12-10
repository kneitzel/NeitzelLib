package de.neitzel.chess.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.neitzel.chess.Position;
import de.neitzel.chess.evaluation.EvaluationFeature;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;
import de.neitzel.chess.search.IterativeSearch;
import de.neitzel.chess.search.Negamax;
import de.neitzel.chess.search.SearchLimits;

/** Compares reproducible experimental fitting, held-out errors, motif values and paired match outcomes. */
final class TexelTuningTest {

    /** Creates the test suite. */
    TexelTuningTest() {
    }

    /**
     * Repeats a fixed fit using game-level splits and reloadable weights.
     *
     * @param temporary output directory for the trained weights
     * @throws IOException if the saved weights cannot be written or read
     */
    @Test
    void reproducesAWholeGameSplitAndPrediction(@TempDir Path temporary) throws IOException {
        var games = fixtures();
        var report = TexelTuning.fit(games, "constructed-pawn-results-v1", 42);
        assertEquals(report, TexelTuning.fit(games.reversed(), "constructed-pawn-results-v1", 42));
        assertEquals(6, report.training().size());
        assertEquals(2, report.heldOut().size());
        assertTrue(Collections.disjoint(report.training(), report.heldOut()));
        var all = new HashSet<>(report.training());
        all.addAll(report.heldOut());
        assertEquals(games.size(), all.size());
        assertTrue(report.fittedTraining() < report.baselineTraining());
        assertTrue(report.fittedHeldOut() < report.baselineHeldOut());
        Path file = temporary.resolve("texel.properties");
        report.weights().write(file);
        assertEquals(report.weights(), TexelTuning.Weights.read(file));

        Position illustrative = games.getFirst().positions().getFirst();
        double oldPawn = new TexelTuning.Weights("reference", 0, Map.of()).contributions(illustrative)
                .get(EvaluationFeature.PASSED_PAWN);
        double newPawn = report.weights().contributions(illustrative).get(EvaluationFeature.PASSED_PAWN);
        assertTrue(newPawn > oldPawn);
        System.out.printf(java.util.Locale.ROOT,
                "Texel seed=42 train=%.6f -> %.6f held-out=%.6f -> %.6f passed-pawn=%.2f -> %.2f%n",
                report.baselineTraining(), report.fittedTraining(), report.baselineHeldOut(), report.fittedHeldOut(),
                oldPawn, newPawn);
    }

    /** Measures the experiment with both color assignments and the same search instead of changing defaults. */
    @Test
    void comparesFittedWeightsInPairedGames() {
        var weights = TexelTuning.fit(fixtures(), "constructed-pawn-results-v1", 42).weights();
        var fitted = new IterativeSearch(new Negamax(weights::activeScore));
        var player = new EngineMatches.Player("Texel fitted", "features-v1", 1,
                Map.of("weightCorpus", weights.dataVersion(), "seed", Long.toString(weights.seed())),
                (history, limits) -> fitted.search(history, limits, () -> false, ignored -> { }));
        var match = new EngineMatches().run(player, EngineMatchesTest.player("Classical", Negamax.Horizon.STATIC, 0),
                new EngineMatches.Schedule("mate-and-e4-v1", List.of(
                        new EngineMatches.Opening("Mate on g7", Fen.parse("7k/8/5KQ1/8/8/8/8/8 w - - 0 1"), List.of()),
                        new EngineMatches.Opening("e4", Position.initial(), List.of(UciMove.parse("e2e4")))),
                        SearchLimits.depth(1), 2));
        assertEquals(new EngineMatches.Summary(1, 0, 1, 2, 0), match.summary());
        assertEquals(0.5, match.interval().orElseThrow().mean());
        System.out.println("Texel vs Classical " + match.summary());
    }

    /**
     * Builds independently named, artificial feature-fitting examples.
     *
     * @return eight synthetic game labels with mirrored pawn advantage
     */
    private static List<TexelTuning.TrainingGame> fixtures() {
        var examples = new ArrayList<TexelTuning.TrainingGame>();
        String[] pawnRows = {"P7", "1P6", "2P5", "3P4"};
        for (int index = 0; index < pawnRows.length; index++) {
            String whitePawn = pawnRows[index];
            String blackPawn = whitePawn.toLowerCase(java.util.Locale.ROOT);
            Position white = Fen.parse("7k/8/8/8/" + whitePawn + "/8/8/K7 w - - 0 1");
            Position black = Fen.parse("7k/8/8/" + blackPawn + "/8/8/8/K7 b - - 0 1");
            examples.add(new TexelTuning.TrainingGame("white-" + index, List.of(white), 1));
            examples.add(new TexelTuning.TrainingGame("black-" + index, List.of(black), 0));
        }
        return examples;
    }
}
