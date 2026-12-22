package de.neitzel.chess.uci;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import de.neitzel.chess.Position;
import de.neitzel.chess.analysis.MoveAnalysis;
import de.neitzel.chess.notation.UciMove;

/** Exercises the external protocol against an independent controllable test JVM. */
final class ExternalUciEngineTest {

    /** Creates the test suite. */
    ExternalUciEngineTest() {
    }

    /**
     * Discards unusable analysis lines and refuses unadvertised or out-of-range options.
     *
     * @param directory automatic test workspace
     * @throws Exception if the engine cannot run or the wait is interrupted
     */
    @Test
    void ignoresUnsupportedOptionsAndMalformedLines(@TempDir Path directory) throws Exception {
        var pid = directory.resolve("pid");
        var engine = engine("noisy", pid, Duration.ofSeconds(5),
                Map.of("Hash", "999", "unsupported", "value"));
        var analysis = engine.analyze(Position.initial(), List.of(), 2, 2, Optional.empty());
        var lines = analysis.report().ranked();
        assertEquals(List.of(UciMove.parse("e2e4"), UciMove.parse("d2d4")),
                lines.stream().map(line -> line.line().orElseThrow().variation().getFirst()).toList());
        assertEquals(new MoveAnalysis.Centipawns(17), lines.getFirst().line().orElseThrow().score());
        assertEquals(de.neitzel.chess.search.SearchResult.Bound.LOWER, lines.getFirst().line().orElseThrow().bound());
        assertEquals(UciMove.parse("e2e4"), analysis.bestMove().orElseThrow());
        assertExited(pid);
    }

    /**
     * Negotiates two lines and retains a complete shared-depth group.
     *
     * @param directory automatic test workspace
     * @throws Exception if the process or its streams fail
     */
    @Test
    void negotiatesMultiPv(@TempDir Path directory) throws Exception {
        Path pid = directory.resolve("pid");
        var analysis = engine("multi", pid, Duration.ofSeconds(5)).analyze(Position.initial(), List.of(), 3, 2,
                Optional.of(UciMove.parse("d2d4")));
        assertEquals(4, analysis.engine().maxVariations());
        assertTrue(analysis.engine().options().get("hash").accepts("32"));
        assertFalse(analysis.engine().options().get("hash").accepts("10000"));
        assertEquals("e2e4", UciMove.format(analysis.bestMove().orElseThrow()));
        assertEquals(2, analysis.report().ranked().size());
        assertEquals(new MoveAnalysis.Centipawns(33), analysis.report().ranked().getFirst().line().orElseThrow().score());
        assertEquals(new MoveAnalysis.Mate(-4), analysis.report().played().orElseThrow().line().orElseThrow().score());
        assertFalse(analysis.report().ranked().getFirst().featureDeltasAvailable());
        assertExited(pid);
    }

    /**
     * Handles a slow but responsive engine without MultiPV.
     *
     * @param directory automatic test workspace
     * @throws Exception if the process or its streams fail
     */
    @Test
    void acceptsDelayedSingleLine(@TempDir Path directory) throws Exception {
        Path pid = directory.resolve("pid");
        var analysis = engine("single", pid, Duration.ofSeconds(5)).analyze(Position.initial(), List.of(), 1, 3,
                Optional.empty());
        assertEquals(1, analysis.engine().maxVariations());
        assertEquals(1, analysis.report().ranked().size());
        assertEquals(List.of(UciMove.parse("e2e4"), UciMove.parse("e7e5")),
                analysis.report().ranked().getFirst().line().orElseThrow().variation());
        assertExited(pid);
    }

    /**
     * Rejects illegal final moves and terminates an engine that never responds.
     *
     * @param directory automatic test workspace
     * @throws IOException if a test PID cannot be read
     */
    @Tag("CHESS-06")
    @Test
    void reclaimsIllegalAndSilentEngines(@TempDir Path directory) throws IOException {
        Path illegal = directory.resolve("illegal");
        IOException invalid = assertThrows(IOException.class, () -> engine("illegal", illegal, Duration.ofSeconds(5))
                .analyze(Position.initial(), List.of(), 1, 1, Optional.empty()));
        assertTrue(invalid.getMessage().contains("illegal bestmove"));
        assertExited(illegal);
        Path silent = directory.resolve("silent");
        assertThrows(IOException.class, () -> engine("silent", silent, Duration.ofSeconds(1))
                .analyze(Position.initial(), List.of(), 1, 1, Optional.empty()));
        assertExited(silent);
    }

    /**
     * Constructs a client pointed at the specified fixture mode.
     *
     * @param mode scenario to run
     * @param pid path where the fixture will report its process ID
     * @param timeout allowed duration
     * @return configured client
     */
    private static ExternalUciEngine engine(String mode, Path pid, Duration timeout) {
        return engine(mode, pid, timeout, Map.of("hAsH", "32", "unsupported", "value"));
    }

    /**
     * Starts the test engine with a selected option set.
     *
     * @param mode scenario to run
     * @param pid test process identity file
     * @param timeout allowed duration
     * @param options options requested by the caller
     * @return configured external engine
     */
    private static ExternalUciEngine engine(String mode, Path pid, Duration timeout, Map<String, String> options) {
        String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
        return new ExternalUciEngine(List.of(java, "-cp", System.getProperty("java.class.path"),
                Fixture.class.getName(), mode, pid.toString()), timeout, options);
    }

    /**
     * Verifies that the launched helper is no longer alive.
     *
     * @param pid file written after starting the helper
     * @throws IOException if the fixture failed to write its PID
     */
    private static void assertExited(Path pid) throws IOException {
        assertFalse(ProcessHandle.of(Long.parseLong(Files.readString(pid))).map(ProcessHandle::isAlive).orElse(false));
    }

    /** Test engine with predetermined output for each scenario. */
    public static final class Fixture {

        /** Entry-point class only. */
        private Fixture() {
        }

        /**
         * Responds to UCI commands using the requested fixture.
         *
         * @param arguments mode and file in which to record the PID
         * @throws Exception if the fixture cannot perform its scenario
         */
        public static void main(String[] arguments) throws Exception {
            String mode = arguments[0];
            Files.writeString(Path.of(arguments[1]), Long.toString(ProcessHandle.current().pid()));
            var output = new PrintWriter(System.out, true, StandardCharsets.UTF_8);
            var input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            boolean negotiated = false;
            boolean hashSet = false;
            String line;
            while ((line = input.readLine()) != null) {
                if (line.equals("uci") && !mode.equals("silent")) {
                    output.println("id name Test UCI engine");
                    output.println("id author NeitzelLib");
                    if (mode.equals("multi") || mode.equals("noisy")) {
                        output.println("option name MultiPV type spin default 1 min 1 max 4");
                        output.println("option name Hash type spin default 16 min 1 max 256");
                    }
                    output.println("uciok");
                } else if (line.equals("setoption name MultiPV value 2")) {
                    negotiated = true;
                } else if (line.equals("setoption name Hash value 32")) {
                    hashSet = true;
                } else if (line.startsWith("setoption ")) {
                    throw new IllegalStateException("Received an unsupported or invalid option");
                } else if (line.equals("isready")) {
                    output.println("readyok");
                } else if (line.startsWith("go ")) {
                    respond(mode, negotiated && (mode.equals("noisy") ? !hashSet : hashSet), output);
                } else if (line.equals("quit")) {
                    return;
                }
            }
        }

        /**
         * Emits one response sequence for the chosen mode.
         *
         * @param mode fixture scenario
         * @param negotiated whether the client selected two lines
         * @param output standard protocol output
         * @throws InterruptedException if the delayed test is cancelled
         */
        private static void respond(String mode, boolean negotiated, PrintWriter output) throws InterruptedException {
            switch (mode) {
                case "noisy" -> {
                    if (!negotiated) {
                        throw new IllegalStateException("Expected only the MultiPV option");
                    }
                    output.println("info depth bad multipv 1 score cp 999 pv e2e4");
                    output.println("info depth 2 multipv 2 score cp");
                    output.println("info depth 2 multipv 1 score cp 999 pv e2e5");
                    output.println("info depth 2 multipv 2 score cp -4 pv d2d4");
                    output.println("info depth 2 multipv 1 score cp 17 lowerbound pv e2e4 e7e5");
                    output.println("bestmove e2e4");
                }
                case "multi" -> {
                    if (!negotiated) {
                        throw new IllegalStateException("Expected a MultiPV option");
                    }
                    output.println("info depth 2 multipv 2 score mate -2 upperbound pv d2d4 d7d5");
                    output.println("info depth 2 multipv 1 score cp 33 pv e2e4 e7e5");
                    output.println("info depth 3 multipv 1 score cp 49 pv e2e4 c7c5");
                    output.println("bestmove e2e4 ponder e7e5");
                }
                case "single" -> {
                    Thread.sleep(100);
                    output.println("info string Checking diagnostics while searching");
                    System.err.println("Separate diagnostic stream");
                    output.println("info depth 1 score cp 20 pv e2e4 e7e5");
                    output.println("bestmove e2e4");
                }
                case "illegal" -> output.println("bestmove e2e5");
                default -> { }
            }
        }
    }
}
