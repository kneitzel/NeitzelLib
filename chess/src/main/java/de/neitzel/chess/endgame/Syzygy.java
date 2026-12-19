package de.neitzel.chess.endgame;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.game.DrawClaim;
import de.neitzel.chess.notation.Fen;
import de.neitzel.chess.game.GameRules;
import de.neitzel.chess.search.IterativeSearch;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.notation.San;
import de.neitzel.chess.search.SearchLimits;
import de.neitzel.chess.search.SearchReport;

/** Probes user-supplied Syzygy tables through the local Fathom command-line program. */
public final class Syzygy {

    /** Fathom's side-to-move outcome header. */
    private static final Pattern WDL = Pattern.compile("^\\[WDL \"([A-Za-z]+)\"]$", Pattern.MULTILINE);
    /** Fathom reports the magnitude of the distance in half-moves. */
    private static final Pattern DTZ = Pattern.compile("^\\[DTZ \"([0-9]+)\"]$", Pattern.MULTILINE);
    /** The leading SAN move of the principal variation. */
    private static final Pattern FIRST_MOVE = Pattern.compile("^\\s*[0-9]+\\.(?:\\.\\.)?\\s+(\\S+)", Pattern.MULTILINE);
    /** Upper bound on bytes read from the process. */
    private static final int OUTPUT_LIMIT = 128 * 1024;
    /** Maximum interval between cancellation checks while the process runs. */
    private static final long POLL_NANOS = Duration.ofMillis(25).toNanos();

    /** Native probe executable. */
    private final Path executable;
    /** Directory of locally installed WDL and DTZ tables. */
    private final Path tables;
    /** Maximum wait for a standalone probe. */
    private final Duration timeout;
    /** Starts the local probe process. */
    private final Launcher launcher;

    /**
     * Configures a local source without opening files or launching a process.
     *
     * @param executable path to a Fathom command-line executable
     * @param tables directory containing compatible Syzygy data
     * @param timeout per-probe time allowance
     */
    public Syzygy(Path executable, Path tables, Duration timeout) {
        this(executable, tables, timeout, ProcessBuilder::start);
    }

    /**
     * Configures a probe with a supplied process starter.
     *
     * @param executable path to a probe executable
     * @param tables table directory
     * @param timeout per-probe allowance
     * @param launcher starter for the configured command
     */
    Syzygy(Path executable, Path tables, Duration timeout, Launcher launcher) {
        this.executable = executable.toAbsolutePath();
        this.tables = tables.toAbsolutePath();
        this.timeout = Objects.requireNonNull(timeout, "timeout");
        if (timeout.isNegative() || timeout.isZero()) {
            throw new IllegalArgumentException("Expected a positive probe timeout");
        }
        timeout.toNanos();
        this.launcher = Objects.requireNonNull(launcher, "launcher");
    }

    /**
     * Probes for a legal move, outcome and distance from the active player's perspective.
     *
     * @param position nonterminal standard chess position, including the half-move clock
     * @return outcome or a reason the source could not resolve the position
     */
    public Probe probe(Position position) {
        return probe(position, timeout.toNanos(), () -> false);
    }

    /**
     * Uses a verified table move when game history allows it, otherwise searches within the remaining budget.
     *
     * @param history positions leading to the root, including the root
     * @param search regular iterative search
     * @param limits total budget including the table probe
     * @param cancelled signal from the caller
     * @param progress consumer of completed regular-search iterations
     * @return move with its table or search provenance
     */
    public Decision choose(List<Position> history, IterativeSearch search, SearchLimits limits,
                           BooleanSupplier cancelled, Consumer<SearchReport> progress) {
        Position root = history.getLast();
        long started = System.nanoTime();
        long allowance = limits.time().minus(limits.reserve()).toNanos();
        Probe probe = hasDrawAction(history) ? unavailable(Status.HISTORY_REQUIRES_SEARCH)
                : probe(root, Math.min(allowance, timeout.toNanos()), cancelled);
        if (probe.move().isPresent() && !cancelled.getAsBoolean()) {
            var next = new ArrayList<>(history);
            next.add(ChessRules.play(root, probe.move().orElseThrow()));
            if (probe.wdl().orElseThrow() != Wdl.WIN || !hasDrawAction(next) && !hasForcedDraw(next)) {
                return new Decision(probe.move(), probe, Optional.empty());
            }
            probe = unavailable(Status.HISTORY_REQUIRES_SEARCH);
        }
        long remaining = Math.max(0, allowance - (System.nanoTime() - started));
        var adjusted = new SearchLimits(limits.maxDepth(), limits.maxNodes(),
                Duration.ofNanos(remaining).plus(limits.reserve()), limits.reserve());
        SearchReport result = search.search(history, adjusted, cancelled, progress);
        return new Decision(result.bestMove(), probe, Optional.of(result));
    }

    /**
     * Checks whether the history already offers any immediate or announced draw claim.
     *
     * @param history known game path
     * @return whether the active player can claim
     */
    private static boolean hasDrawAction(List<Position> history) {
        var legal = ChessRules.legalMoves(history.getLast());
        for (DrawClaim claim : DrawClaim.values()) {
            if (GameRules.canClaim(history, claim, Optional.empty()) || legal.stream()
                    .anyMatch(move -> GameRules.canClaim(history, claim, Optional.of(move)))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Tests for automatic draw rules after a recommended move.
     *
     * @param history game path including the recommended move
     * @return whether the move ended the game in a draw
     */
    private static boolean hasForcedDraw(List<Position> history) {
        return GameRules.automaticResult(history).filter(result -> result.winner().isEmpty()).isPresent();
    }

    /**
     * Starts one bounded native request after checking table eligibility.
     *
     * @param position root including its clock
     * @param allowance maximum time allowed in nanoseconds
     * @param cancelled signal from the caller
     * @return probe result including the failure class
     */
    private Probe probe(Position position, long allowance, BooleanSupplier cancelled) {
        if (!position.castlingRights().isEmpty() || position.pieces().size() > 7
                || GameRules.automaticResult(List.of(position)).isPresent()) {
            return unavailable(Status.UNSUPPORTED_POSITION);
        }
        if (cancelled.getAsBoolean()) {
            return unavailable(Status.CANCELLED);
        }
        if (allowance <= 0) {
            return unavailable(Status.TIMED_OUT);
        }
        if (!Files.isDirectory(tables) || !Files.isExecutable(executable)) {
            return unavailable(Status.MISSING_SOURCE);
        }
        Process process;
        long started = System.nanoTime();
        try {
            process = launcher.start(new ProcessBuilder(executable.toString(), "--path=" + tables, Fen.format(position))
                    .redirectErrorStream(true));
        } catch (IOException failure) {
            return unavailable(Status.PROCESS_FAILED);
        }
        var output = new FutureTask<>(() -> {
            try (var stream = process.getInputStream()) {
                return stream.readNBytes(OUTPUT_LIMIT + 1);
            }
        });
        Thread.ofVirtual().start(output);
        try {
            long remaining = allowance - (System.nanoTime() - started);
            while (!cancelled.getAsBoolean() && remaining > 0) {
                if (process.waitFor(Math.min(remaining, POLL_NANOS), TimeUnit.NANOSECONDS)) {
                    if (process.exitValue() != 0) {
                        return unavailable(Status.NO_TABLE_RESULT);
                    }
                    byte[] bytes = output.get(Math.max(0, allowance - (System.nanoTime() - started)),
                            TimeUnit.NANOSECONDS);
                    return bytes.length <= OUTPUT_LIMIT
                            ? decode(position, new String(bytes, StandardCharsets.UTF_8))
                            : unavailable(Status.INVALID_OUTPUT);
                }
                remaining = allowance - (System.nanoTime() - started);
            }
            return unavailable(cancelled.getAsBoolean() ? Status.CANCELLED : Status.TIMED_OUT);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return unavailable(Status.CANCELLED);
        } catch (TimeoutException expired) {
            return unavailable(Status.TIMED_OUT);
        } catch (ExecutionException failedRead) {
            return unavailable(Status.PROCESS_FAILED);
        } finally {
            process.destroyForcibly();
            output.cancel(true);
        }
    }

    /** Starts a configured local command. */
    @FunctionalInterface
    interface Launcher {
        /**
         * Starts the process with its configured streams and arguments.
         *
         * @param command configured probe command
         * @return running process
         * @throws IOException if the executable cannot start
         */
        Process start(ProcessBuilder command) throws IOException;
    }

    /**
     * Decodes a Fathom reply and validates the principal move against the root.
     *
     * @param position root to which the output belongs
     * @param output process output
     * @return verified probe or malformed-output status
     */
    static Probe decode(Position position, String output) {
        var outcome = WDL.matcher(output);
        var distance = DTZ.matcher(output);
        var move = FIRST_MOVE.matcher(output);
        if (!outcome.find() || !distance.find() || !move.find()) {
            return unavailable(Status.INVALID_OUTPUT);
        }
        try {
            Wdl wdl = switch (outcome.group(1)) {
                case "Win" -> Wdl.WIN;
                case "CursedWin" -> Wdl.CURSED_WIN;
                case "Draw" -> Wdl.DRAW;
                case "BlessedLoss" -> Wdl.BLESSED_LOSS;
                case "Loss" -> Wdl.LOSS;
                default -> throw new IllegalArgumentException("Unknown WDL");
            };
            return new Probe(Status.KNOWN, Optional.of(wdl), OptionalInt.of(Integer.parseInt(distance.group(1))),
                    Optional.of(San.parse(position, move.group(1))));
        } catch (IllegalArgumentException invalid) {
            return unavailable(Status.INVALID_OUTPUT);
        }
    }

    /**
     * Creates a result without table evidence.
     *
     * @param status reason the result is unavailable
     * @return empty probe values
     */
    private static Probe unavailable(Status status) {
        return new Probe(status, Optional.empty(), OptionalInt.empty(), Optional.empty());
    }

    /** Outcomes for the active player under the table's fifty-move assumptions. */
    public enum Wdl {
        /** Win. */
        WIN,
        /** Win without the fifty-move rule, draw with it. */
        CURSED_WIN,
        /** Draw. */
        DRAW,
        /** Loss without the fifty-move rule, draw with it. */
        BLESSED_LOSS,
        /** Loss. */
        LOSS
    }

    /** Availability and failure conditions of one table query. */
    public enum Status {
        /** A complete reply with a legal move. */
        KNOWN,
        /** Terminal position, castling rights or too many pieces. */
        UNSUPPORTED_POSITION,
        /** Executable or table directory unavailable. */
        MISSING_SOURCE,
        /** Native process or stream could not start or complete. */
        PROCESS_FAILED,
        /** Fathom returned no successful probe, for example when a material file was absent. */
        NO_TABLE_RESULT,
        /** Unexpected output or illegal principal move. */
        INVALID_OUTPUT,
        /** Request exceeded the allowed duration. */
        TIMED_OUT,
        /** Request was cancelled. */
        CANCELLED,
        /** Existing repetition or draw rights require normal search. */
        HISTORY_REQUIRES_SEARCH
    }

    /**
     * Evidence available from the local tables for one position.
     *
     * @param status availability
     * @param wdl outcome for the side to move
     * @param dtz distance-to-zero magnitude in half-moves as encoded by Fathom
     * @param move legal first move of the table's principal variation
     */
    public record Probe(Status status, Optional<Wdl> wdl, OptionalInt dtz, Optional<Move> move) {
    }

    /**
     * Move returned from a table query or its fallback regular search.
     *
     * @param move selected move, if any
     * @param probe table evidence or reason for bypassing it
     * @param search fallback report when regular search was needed
     */
    public record Decision(Optional<Move> move, Probe probe, Optional<SearchReport> search) {
    }
}
