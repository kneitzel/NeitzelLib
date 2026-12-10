package de.neitzel.chess.uci;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

import de.neitzel.chess.Position;
import de.neitzel.chess.evaluation.PositionEvaluator;
import de.neitzel.chess.notation.UciMove;
import de.neitzel.chess.search.IterativeSearch;
import de.neitzel.chess.search.Negamax;
import de.neitzel.chess.search.SearchReport;
import de.neitzel.chess.search.SearchResult;

/** Console entry point exposing the reference engine through the UCI text protocol. */
public final class UciEngine {

    /** Serializes entire outgoing protocol lines from the command and search threads. */
    private final PrintWriter output;
    /** Last accepted root and move history, owned by the command thread. */
    private List<Position> history = List.of(Position.initial());
    /** Whether to extend leaves with forcing captures and check evasions. */
    private boolean quiescence = true;
    /** Request currently allowed to send search output, if present. */
    private ActiveSearch active;

    /**
     * Creates a protocol session around an existing line writer.
     *
     * @param output stream receiving UCI responses
     */
    private UciEngine(PrintWriter output) {
        this.output = output;
    }

    /**
     * Reads commands on standard input and writes responses on standard output.
     *
     * @param arguments unused program arguments
     * @throws IOException if the input stream fails
     * @throws InterruptedException if command processing is interrupted
     */
    public static void main(String[] arguments) throws IOException, InterruptedException {
        var input = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
        var output = new PrintWriter(System.out, true, StandardCharsets.UTF_8);
        new UciEngine(output).run(input);
    }

    /**
     * Dispatches commands in sequence, joining an earlier request before switching roots.
     *
     * @param input UCI commands
     * @throws IOException if the reader fails
     * @throws InterruptedException if waiting for a worker is interrupted
     */
    private void run(BufferedReader input) throws IOException, InterruptedException {
        try {
            String line;
            while ((line = input.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                List<String> tokens = List.of(line.strip().split("\\s+"));
                try {
                    switch (tokens.getFirst()) {
                        case "uci" -> identify();
                        case "isready" -> send("readyok");
                        case "setoption" -> setOption(tokens);
                        case "ucinewgame" -> {
                            finish();
                            history = List.of(Position.initial());
                        }
                        case "position" -> {
                            List<Position> replacement = UciProtocol.parsePosition(tokens);
                            finish();
                            history = replacement;
                        }
                        case "go" -> {
                            UciSearchRequest request = UciSearchRequest.parse(tokens, history.getLast().sideToMove());
                            finish();
                            active = new ActiveSearch(history, request, quiescence);
                        }
                        case "stop" -> finish();
                        case "quit" -> {
                            return;
                        }
                        default -> { }
                    }
                } catch (IllegalArgumentException | ArithmeticException invalid) {
                    send("info string " + invalid.getMessage());
                }
            }
        } finally {
            finish();
        }
    }

    /** Announces the name, author and supported settings. */
    private void identify() {
        send("id name NeitzelLib Reference");
        send("id author NeitzelLib contributors");
        send("option name Quiescence type check default true");
        send("uciok");
    }

    /**
     * Updates the option snapshotted for the next search.
     *
     * @param tokens entire option command
     */
    private void setOption(List<String> tokens) {
        if (tokens.size() == 5 && tokens.get(1).equals("name") && tokens.get(2).equalsIgnoreCase("Quiescence")
                && tokens.get(3).equals("value")) {
            String value = tokens.getLast();
            if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false")) {
                throw new IllegalArgumentException("Quiescence expects true or false");
            }
            quiescence = Boolean.parseBoolean(value);
        }
    }

    /**
     * Signals stop and waits for the worker's sole bestmove before starting another request.
     *
     * @throws InterruptedException if command processing is interrupted
     */
    private void finish() throws InterruptedException {
        if (active != null) {
            active.stop();
            active = null;
        }
    }

    /**
     * Writes and flushes one full protocol line.
     *
     * @param line response text
     */
    private synchronized void send(String line) {
        output.println(line);
        output.flush();
    }

    /** Owns the root snapshot, cancellation signal and terminal response of one request. */
    private final class ActiveSearch {

        /** Checked by the search engine and set before releasing the infinite wait. */
        private final AtomicBoolean cancelled = new AtomicBoolean();
        /** Releases a completed infinite search when stopped. */
        private final CountDownLatch stopped = new CountDownLatch(1);
        /** Worker that alone emits this request's bestmove. */
        private final Thread worker;

        /**
         * Starts searching an immutable root and option snapshot.
         *
         * @param path known immutable position history
         * @param request limits and completion mode
         * @param useQuiescence horizon choice
         */
        ActiveSearch(List<Position> path, UciSearchRequest request, boolean useQuiescence) {
            worker = Thread.ofVirtual().name("uci-search").start(() -> search(path, request, useQuiescence));
        }

        /**
         * Stops calculation or releases an already completed infinite search.
         *
         * @throws InterruptedException if command processing is interrupted
         */
        void stop() throws InterruptedException {
            cancelled.set(true);
            stopped.countDown();
            worker.join();
        }

        /**
         * Reports completed iterations and the single terminal move.
         *
         * @param path search root and its history
         * @param request current limits and stop mode
         * @param useQuiescence whether to extend tactical leaves
         */
        private void search(List<Position> path, UciSearchRequest request, boolean useQuiescence) {
            Negamax.Horizon horizon = useQuiescence ? Negamax.Horizon.QUIESCENCE : Negamax.Horizon.STATIC;
            var search = new IterativeSearch(new Negamax(position -> PositionEvaluator.evaluate(position).activeScore(),
                    horizon, 4096));
            SearchReport report = search.search(path, request.limits(), cancelled::get,
                    iteration -> send(UciProtocol.info(iteration)));
            if (request.infinite()) {
                try {
                    stopped.await();
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
            var move = report.bestMove().or(() -> report.completed().flatMap(SearchResult::claim)
                    .flatMap(SearchResult.Claim::announcedMove)).or(report::fallback);
            send("bestmove " + move.map(UciMove::format).orElse("0000"));
        }
    }
}
