package de.neitzel.chess.tools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import de.neitzel.chess.Perft;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.evaluation.PositionEvaluator;
import de.neitzel.chess.game.GameRules;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;
import de.neitzel.chess.search.IterativeSearch;
import de.neitzel.chess.search.Negamax;
import de.neitzel.chess.search.SearchLimits;

/** Checks reference regressions, symmetric timing, and paired match report provenance. */
final class EngineMatchesTest {

    /** Creates the test suite. */
    EngineMatchesTest() {
    }

    /**
     * Checks versioned legal move, tactical, quiet and endgame fixtures.
     *
     * @throws IOException if the fixture list cannot be read
     */
    @Test
    void checksPositionSuite() throws IOException {
        var engine = new Negamax(position -> PositionEvaluator.evaluate(position).activeScore());
        try (var reader = new BufferedReader(new InputStreamReader(
                getClass().getResourceAsStream("regression-v1.tsv"), StandardCharsets.UTF_8))) {
            for (String line : reader.lines().filter(row -> !row.startsWith("#")).toList()) {
                String[] columns = line.split("\\|", 5);
                Position position = Fen.parse(columns[4]);
                int depth = Integer.parseInt(columns[2]);
                String actual = switch (columns[1]) {
                    case "perft" -> Long.toString(Perft.count(position, depth));
                    case "bestmove" -> UciMove.format(engine.search(List.of(position), depth).principalVariation().getFirst());
                    case "evaluation" -> Integer.toString(PositionEvaluator.evaluate(position).activeScore());
                    case "result" -> GameRules.automaticResult(List.of(position)).orElseThrow().reason().name();
                    default -> throw new AssertionError(columns[1]);
                };
                assertEquals(columns[3], actual, columns[0]);
            }
        }
    }

    /** Runs an engine versus an independent horizon setup on paired positions. */
    @Tag("CHESS-11")
    @Test
    void pairsColorsAndReportsUncertainty() {
        var positions = List.of(new EngineMatches.Opening("Mate on g7", Fen.parse("7k/8/5KQ1/8/8/8/8/8 w - - 0 1"), List.of()),
                new EngineMatches.Opening("Opening after e4", Position.initial(), List.of(UciMove.parse("e2e4"))));
        var limits = new SearchLimits(1, 1500, Duration.ofSeconds(30), Duration.ZERO);
        var report = new EngineMatches().run(player("Reference", Negamax.Horizon.STATIC, 0),
                player("Quiescence", Negamax.Horizon.QUIESCENCE, 64),
                new EngineMatches.Schedule("regression-v1", positions, limits, 2));
        assertEquals(List.of(Side.WHITE, Side.BLACK, Side.WHITE, Side.BLACK),
                report.games().stream().map(EngineMatches.Played::firstSide).toList());
        assertEquals(new EngineMatches.Summary(1, 0, 1, 2, 0), report.summary());
        assertEquals(0.5, report.interval().orElseThrow().mean());
        assertEquals(1, report.interval().orElseThrow().pairs());
        assertEquals(UciMove.parse("e2e4"), report.games().getLast().moves().getFirst());
        String text = report.format();
        assertTrue(text.contains("revision-1 threads=1"));
        assertTrue(text.contains("regression-v1"));
        assertTrue(text.contains("maxNodes=1500"));
        assertTrue(text.contains("Paired 95%"));
    }

    /** Uses an injected time source to distinguish real flag endings from move caps. */
    @Test
    void recordsTimeForfeits() {
        var clock = new AtomicLong();
        var report = new EngineMatches(() -> clock.getAndAdd(10)).run(
                player("One", Negamax.Horizon.STATIC, 0), player("Two", Negamax.Horizon.STATIC, 0),
                new EngineMatches.Schedule("flag-v1",
                        List.of(new EngineMatches.Opening("Start", Position.initial(), List.of())),
                        new SearchLimits(1, 10, Duration.ofNanos(5), Duration.ZERO), 2));
        assertEquals(new EngineMatches.Summary(1, 0, 1, 0, 2), report.summary());
    }

    /**
     * Creates a measured engine with independently configurable horizon and cache.
     *
     * @param name displayed name
     * @param horizon static or quiescence setting
     * @param cache transposition capacity
     * @return player with explicit reproducibility metadata
     */
    static EngineMatches.Player player(String name, Negamax.Horizon horizon, int cache) {
        var search = new IterativeSearch(new Negamax(position -> PositionEvaluator.evaluate(position).activeScore(), horizon, cache));
        return new EngineMatches.Player(name, "revision-1", 1,
                Map.of("horizon", horizon.name(), "cache", Integer.toString(cache)),
                (path, limits) -> search.search(path, limits, () -> false, ignored -> { }));
    }
}
