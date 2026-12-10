package de.neitzel.chess.uci;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Position;
import de.neitzel.chess.game.Game;
import de.neitzel.chess.notation.UciMove;
import de.neitzel.chess.search.Negamax;
import de.neitzel.chess.search.SearchResult;

/** Checks UCI on a separate JVM with real standard streams. */
final class UciEngineTest {

    /** Creates the test suite. */
    UciEngineTest() {
    }

    /**
     * Plays four legal half-moves and checks that every command uses the recorded path.
     *
     * @throws Exception if the process or its streams fail
     */
    @Test
    void playsThroughStandardStreams() throws Exception {
        try (var engine = new EngineProcess()) {
            engine.send("uci");
            engine.await("uciok"::equals);
            engine.send("setoption name Quiescence value false", "isready");
            engine.await("readyok"::equals);
            Game game = new Game(Position.initial());
            for (int ply = 0; ply < 4; ply++) {
                engine.send(UciProtocol.positionCommand(Position.initial(), game.moves()), "go depth 1");
                assertTrue(engine.await(line -> line.startsWith("info depth 1 ")).contains(" pv "));
                String best = engine.await(line -> line.startsWith("bestmove "));
                game.play(UciMove.parseLegal(game.position(), best.split(" ")[1]));
            }
            assertEquals(5, game.positions().size());
        }
    }

    /**
     * Requires one stopped result, followed by an independently scored replacement request.
     *
     * @throws Exception if the process or its streams fail
     */
    @Test
    void remainsReadyAndKeepsSequentialSearchesSeparate() throws Exception {
        try (var engine = new EngineProcess()) {
            engine.send("position startpos moves e2e4", "go infinite", "isready");
            engine.await("readyok"::equals);
            engine.send("stop", "stop", "position fen 7k/8/5KQ1/8/8/8/8/8 w - - 0 1", "go depth 1");
            var first = engine.await(line -> line.startsWith("bestmove "));
            Position afterE4 = ChessRules.play(Position.initial(), UciMove.parse("e2e4"));
            UciMove.parseLegal(afterE4, first.split(" ")[1]);
            assertTrue(engine.await(line -> line.startsWith("info depth 1 ")).contains("score mate 1 pv g6g7"));
            assertEquals("bestmove g6g7", engine.await(line -> line.startsWith("bestmove ")));
            engine.send("isready");
            assertEquals("readyok", engine.next());
        }
    }

    /** Converts search scores in half-moves to signed UCI mate distances in moves. */
    @Test
    void writesMateAndBoundFromActivePerspective() {
        assertEquals("mate 2 lowerbound", UciProtocol.score(new SearchResult(Negamax.MATE - 3,
                SearchResult.Bound.LOWER, List.of(), Optional.empty())));
        assertEquals("mate -2 upperbound", UciProtocol.score(new SearchResult(-Negamax.MATE + 4,
                SearchResult.Bound.UPPER, List.of(), Optional.empty())));
        assertEquals("cp -25", UciProtocol.score(new SearchResult(-25,
                SearchResult.Bound.EXACT, List.of(), Optional.empty())));
    }

    /** Bounded test client for the standalone JVM. */
    private static final class EngineProcess implements AutoCloseable {

        /** Marker placed on the line queue after end of stream. */
        private static final String EOF = "\\0";
        /** Test JVM under control. */
        private final Process process;
        /** Live standard input of the engine. */
        private final PrintWriter input;
        /** Output lines read independently of test assertions. */
        private final LinkedBlockingQueue<String> lines = new LinkedBlockingQueue<>();

        /**
         * Starts a JVM using the test runtime class path.
         *
         * @throws IOException if the JVM cannot be started
         */
        EngineProcess() throws IOException {
            String java = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            process = new ProcessBuilder(java, "-cp", System.getProperty("java.class.path"),
                    UciEngine.class.getName()).redirectErrorStream(true).start();
            input = new PrintWriter(process.getOutputStream(), true, StandardCharsets.UTF_8);
            Thread.ofVirtual().start(this::read);
        }

        /** Pumps process output until exit. */
        private void read() {
            try (var output = new BufferedReader(new InputStreamReader(process.getInputStream(),
                    StandardCharsets.UTF_8))) {
                output.lines().forEach(lines::add);
            } catch (IOException failure) {
                lines.add(failure.toString());
            } finally {
                lines.add(EOF);
            }
        }

        /**
         * Writes complete input commands.
         *
         * @param commands commands to flush one by one
         */
        void send(String... commands) {
            for (String command : commands) {
                input.println(command);
            }
        }

        /**
         * Gets the next response within a test timeout.
         *
         * @return line read from standard output
         * @throws InterruptedException if the test is interrupted
         */
        String next() throws InterruptedException {
            String line = lines.poll(5, TimeUnit.SECONDS);
            assertTrue(line != null && !line.equals(EOF), "Engine closed or did not respond");
            return line;
        }

        /**
         * Reads until the requested line, keeping unexpected lines for diagnostics.
         *
         * @param expected predicate matching the requested reply
         * @return matching reply
         * @throws InterruptedException if the test is interrupted
         */
        String await(Predicate<String> expected) throws InterruptedException {
            var received = new ArrayList<String>();
            for (int attempt = 0; attempt < 150; attempt++) {
                String line = next();
                if (expected.test(line)) {
                    return line;
                }
                received.add(line);
            }
            throw new AssertionError(received);
        }

        /** Requests quit and bounds cleanup even if an assertion fails. */
        @Override
        public void close() {
            send("quit");
            input.close();
            try {
                assertTrue(process.waitFor(5, TimeUnit.SECONDS), "Engine did not quit");
                assertEquals(0, process.exitValue());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError(interrupted);
            } finally {
                process.destroyForcibly();
            }
        }
    }
}
