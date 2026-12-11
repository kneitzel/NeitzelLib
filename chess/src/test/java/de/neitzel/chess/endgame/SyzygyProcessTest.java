package de.neitzel.chess.endgame;

import static org.junit.jupiter.api.Assertions.*;

import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.notation.UciMove;
import de.neitzel.chess.search.IterativeSearch;
import de.neitzel.chess.search.Negamax;
import de.neitzel.chess.search.SearchLimits;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Exercises Syzygy against a deterministic local command across supported JVM platforms. */
final class SyzygyProcessTest {

    /** White mates in one. */
    private static final String WIN = "7k/8/5KQ1/8/8/8/8/8 w - - 0 1";

    /** Creates the test suite. */
    SyzygyProcessTest() {
    }

    /**
     * Reads actual process output and classifies bad or unsuccessful responses.
     *
     * @param directory local table directory stub
     */
    @Test
    void classifiesExecutableResponses(@TempDir Path directory) {
        var position = Fen.parse(WIN);
        var probe = source(directory, Duration.ofSeconds(10), "valid", new AtomicReference<>()).probe(position);
        assertEquals(Syzygy.Status.KNOWN, probe.status());
        assertEquals(Syzygy.Wdl.WIN, probe.wdl().orElseThrow());
        assertEquals(1, probe.dtz().orElseThrow());
        assertEquals(UciMove.parse("g6g7"), probe.move().orElseThrow());
        assertEquals(Syzygy.Status.INVALID_OUTPUT,
                source(directory, Duration.ofSeconds(10), "malformed", new AtomicReference<>()).probe(position).status());
        assertEquals(Syzygy.Status.INVALID_OUTPUT,
                source(directory, Duration.ofSeconds(10), "oversized", new AtomicReference<>()).probe(position).status());
        assertEquals(Syzygy.Status.NO_TABLE_RESULT,
                source(directory, Duration.ofSeconds(10), "exit", new AtomicReference<>()).probe(position).status());
        var missing = new Syzygy(javaExecutable(), directory, Duration.ofSeconds(1), command -> {
            throw new IOException("cannot start fixture");
        });
        assertEquals(Syzygy.Status.PROCESS_FAILED, missing.probe(position).status());
    }

    /**
     * Distinguishes cancellation from expiry and reaps each stalled command.
     *
     * @param directory local table directory stub
     * @throws Exception if a fixture does not terminate
     */
    @Test
    void terminatesCancelledAndTimedOutProbes(@TempDir Path directory) throws Exception {
        var child = new AtomicReference<Process>();
        var expires = source(directory, Duration.ofMillis(400), "stall", child);
        assertEquals(Syzygy.Status.TIMED_OUT, expires.probe(Fen.parse(WIN)).status());
        child.get().onExit().get(5, TimeUnit.SECONDS);

        child.set(null);
        var cancelled = source(directory, Duration.ofSeconds(10), "stall", child);
        var decision = cancelled.choose(List.of(Fen.parse(WIN)), new IterativeSearch(new Negamax(position -> 0)),
                SearchLimits.depth(1), () -> child.get() != null, ignored -> { });
        assertEquals(Syzygy.Status.CANCELLED, decision.probe().status());
        child.get().onExit().get(5, TimeUnit.SECONDS);
    }

    /**
     * Routes the configured command to a real Java subprocess with a fixed scenario.
     *
     * @param directory table directory checked by the probe
     * @param timeout maximum probe time
     * @param mode fixture scenario
     * @param child receives the started process
     * @return configured tablebase
     */
    private static Syzygy source(Path directory, Duration timeout, String mode, AtomicReference<Process> child) {
        var java = javaExecutable();
        return new Syzygy(java, directory, timeout, command -> {
            assertEquals(List.of(java.toString(), "--path=" + directory.toAbsolutePath(), WIN), command.command());
            command.command(java.toString(), "-cp", System.getProperty("java.class.path"),
                    Fixture.class.getName(), mode);
            var process = command.start();
            child.set(process);
            return process;
        });
    }

    /**
     * Resolves the JVM launcher on the test host.
     *
     * @return executable known to be present
     */
    private static Path javaExecutable() {
        var bin = Path.of(System.getProperty("java.home"), "bin");
        return bin.resolve(System.getProperty("os.name").startsWith("Windows") ? "java.exe" : "java");
    }

    /** Local process used in lieu of Fathom. */
    public static final class Fixture {

        /** Entry-point class only. */
        private Fixture() {
        }

        /**
         * Emits one response or waits for the caller to terminate the process.
         *
         * @param args fixture scenario
         * @throws InterruptedException if the fixture wait is interrupted
         */
        public static void main(String[] args) throws InterruptedException {
            switch (args[0]) {
                case "valid" -> System.out.println("[WDL \"Win\"]\n[DTZ \"1\"]\n\n1. Qg7#");
                case "malformed" -> System.out.println("unrecognized reply");
                case "oversized" -> System.out.println("x".repeat(128 * 1024));
                case "exit" -> System.exit(2);
                case "stall" -> Thread.sleep(30_000);
                default -> throw new IllegalArgumentException(args[0]);
            }
        }
    }
}
