package de.neitzel.chess.tools;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongSupplier;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.game.Game;
import de.neitzel.chess.game.GameResult;
import de.neitzel.chess.search.SearchLimits;
import de.neitzel.chess.search.SearchReport;
import de.neitzel.chess.search.SearchResult;

/** Runs paired, bounded engine games and keeps outcomes separate from correctness and speed measurements. */
public final class EngineMatches {

    /** Time source used to measure per-move duration. */
    private final LongSupplier time;

    /** Uses the JVM's monotonic clock. */
    public EngineMatches() {
        this(System::nanoTime);
    }

    /**
     * Uses an injectable monotonic clock for reproducibility and flag tests.
     *
     * @param time nanosecond time source
     */
    public EngineMatches(LongSupplier time) {
        this.time = time;
    }

    /**
     * Plays each opening twice and exchanges the engine colors in the second game.
     *
     * @param first engine from whose perspective the results are reported
     * @param second opposing engine
     * @param schedule symmetric schedule and limits
     * @return all game records and aggregate uncertainty
     */
    public Report run(Player first, Player second, Schedule schedule) {
        var games = new ArrayList<Played>();
        var pairs = new ArrayList<Double>();
        for (Opening opening : schedule.openings()) {
            var white = play(opening, first, second, Side.WHITE, schedule);
            var black = play(opening, second, first, Side.BLACK, schedule);
            games.add(white);
            games.add(black);
            if (white.outcome().isPresent() && black.outcome().isPresent()) {
                pairs.add((points(white) + points(black)) / 2);
            }
        }
        long wins = games.stream().filter(game -> winner(game, game.firstSide())).count();
        long losses = games.stream().filter(game -> winner(game, game.firstSide().opposite())).count();
        long draws = games.stream().filter(game -> game.outcome().filter(result -> result.winner().isEmpty()).isPresent()).count();
        long flags = games.stream().filter(game -> game.outcome().filter(result -> result.reason() == GameResult.Reason.TIME_FORFEIT
                || result.reason() == GameResult.Reason.TIME_FORFEIT_DRAW).isPresent()).count();
        var summary = new Summary(wins, draws, losses, games.size() - wins - draws - losses, flags);
        return new Report(first, second, schedule, games, summary, interval(pairs));
    }

    /**
     * Plays one game with the prescribed color assignment and opening history.
     *
     * @param opening prescribed starting moves
     * @param white White engine
     * @param black Black engine
     * @param firstSide color assigned to the first engine in the overall match
     * @param schedule shared limits
     * @return detailed game outcome
     */
    private Played play(Opening opening, Player white, Player black, Side firstSide, Schedule schedule) {
        var game = new Game(opening.start());
        for (Move move : opening.moves()) {
            game.play(move);
        }
        long firstNanos = 0;
        long secondNanos = 0;
        for (int ply = 0; ply < schedule.maximumPlies() && game.result().isEmpty(); ply++) {
            Side active = game.position().sideToMove();
            Player player = active == Side.WHITE ? white : black;
            long started = time.getAsLong();
            SearchReport response = player.engine().search(game.positions(), schedule.limits());
            long elapsed = Math.max(0, time.getAsLong() - started);
            if (active == firstSide) {
                firstNanos = accumulate(firstNanos, elapsed);
            } else {
                secondNanos = accumulate(secondNanos, elapsed);
            }
            if (elapsed >= schedule.limits().time().toNanos()) {
                game.flagFell(active);
                break;
            }
            var claim = response.completed().flatMap(SearchResult::claim);
            if (claim.isPresent() && game.claimDraw(claim.get().rule(), claim.get().announcedMove())) {
                break;
            }
            var move = response.bestMove().or(response::fallback);
            if (move.isEmpty() || !ChessRules.isLegal(game.position(), move.orElseThrow())) {
                return new Played(opening.label(), firstSide, game.moves(), Optional.empty(), "Unusable move",
                        firstNanos, secondNanos);
            }
            game.play(move.orElseThrow());
        }
        return new Played(opening.label(), firstSide, game.moves(), game.result(),
                game.result().isPresent() ? "" : "Half-move cap", firstNanos, secondNanos);
    }

    /**
     * Adds observed elapsed time with saturation for extremely long runs.
     *
     * @param total previous time
     * @param elapsed additional time
     * @return combined duration in nanoseconds
     */
    private static long accumulate(long total, long elapsed) {
        return total + Math.min(elapsed, Long.MAX_VALUE - total);
    }

    /**
     * Checks whether a side won a completed game.
     *
     * @param game game outcome
     * @param side desired winner
     * @return whether the side won
     */
    private static boolean winner(Played game, Side side) {
        return game.outcome().flatMap(GameResult::winner).filter(side::equals).isPresent();
    }

    /**
     * Converts a completed game to the first engine's usual tournament points.
     *
     * @param game completed game
     * @return 0 for loss, one half for draw or 1 for win
     */
    private static double points(Played game) {
        return game.outcome().orElseThrow().winner().map(side -> side == game.firstSide() ? 1.0 : 0.0).orElse(0.5);
    }

    /**
     * Computes a conservative bounded-score interval using the opening pair as the sampling unit.
     *
     * @param pairs completed pair means
     * @return 95 percent Hoeffding interval when pairs are available
     */
    private static Optional<Interval> interval(List<Double> pairs) {
        return pairs.stream().mapToDouble(Double::doubleValue).average().stream().mapToObj(mean -> {
            double radius = Math.sqrt(Math.log(40) / (2 * pairs.size()));
            return new Interval(pairs.size(), mean, Math.max(0, mean - radius), Math.min(1, mean + radius));
        }).findFirst();
    }

    /** Supplies a move or a draw claim under a specified search limit. */
    @FunctionalInterface
    public interface Engine {

        /**
         * Searches the complete played path.
         *
         * @param history known game chronology
         * @param limits per-move budget
         * @return best available result
         */
        SearchReport search(List<Position> history, SearchLimits limits);
    }

    /**
     * Configured opponent and reproducibility information.
     *
     * @param name displayed name
     * @param revision implementation revision
     * @param threads engine thread setting
     * @param configuration switches and settings
     * @param engine configured search implementation
     */
    public record Player(String name, String revision, int threads, Map<String, String> configuration, Engine engine) {

        /** Copies configuration metadata and validates the thread count.
         * @param name displayed name
         * @param revision implementation revision
         * @param threads engine thread setting
         * @param configuration switches and settings
         * @param engine configured search implementation
         */
        public Player {
            configuration = Map.copyOf(configuration);
            if (threads < 1) {
                throw new IllegalArgumentException("Expected a positive engine thread count");
            }
        }
    }

    /**
     * Opening preset shared by the two color assignments.
     *
     * @param label named opening or regression position
     * @param start starting position
     * @param moves prescribed legal opening moves
     */
    public record Opening(String label, Position start, List<Move> moves) {

        /** Captures the prescribed moves in order.
         * @param label named opening or regression position
         * @param start starting position
         * @param moves prescribed legal opening moves
         */
        public Opening {
            moves = List.copyOf(moves);
        }
    }

    /**
     * Symmetric match parameters.
     *
     * @param dataVersion fixture or opening schedule version
     * @param openings openings in deterministic order
     * @param limits identical move limits for each engine
     * @param maximumPlies maximum searched moves after the opening
     */
    public record Schedule(String dataVersion, List<Opening> openings, SearchLimits limits, int maximumPlies) {

        /** Captures the openings and validates the nonnegative cap.
         * @param dataVersion fixture or opening schedule version
         * @param openings openings in deterministic order
         * @param limits identical move limits for each engine
         * @param maximumPlies maximum searched moves after the opening
         */
        public Schedule {
            openings = List.copyOf(openings);
            if (maximumPlies < 1) {
                throw new IllegalArgumentException("Expected a positive match cap");
            }
        }
    }

    /**
     * Individual finished or incomplete match game.
     *
     * @param opening opening label
     * @param firstSide color of the first engine
     * @param moves actual played moves, including prescribed opening
     * @param outcome official result, if reached
     * @param unfinished reason for an incomplete game
     * @param firstNanos observed time of the first engine
     * @param secondNanos observed time of the second engine
     */
    public record Played(String opening, Side firstSide, List<Move> moves, Optional<GameResult> outcome,
                         String unfinished, long firstNanos, long secondNanos) {

        /** Retains the exact chronological move list.
         * @param opening opening label
         * @param firstSide color of the first engine
         * @param moves actual played moves, including prescribed opening
         * @param outcome official result, if reached
         * @param unfinished reason for an incomplete game
         * @param firstNanos observed time of the first engine
         * @param secondNanos observed time of the second engine
         */
        public Played {
            moves = List.copyOf(moves);
        }
    }

    /**
     * Aggregate outcomes from the perspective of the first engine.
     *
     * @param wins finished wins
     * @param draws finished draws
     * @param losses finished losses
     * @param incomplete missing result or exhausted half-move cap
     * @param timeForfeits flag endings, including no-mate draws
     */
    public record Summary(long wins, long draws, long losses, long incomplete, long timeForfeits) {
    }

    /**
     * Conservative interval for the first engine's score on complete opening pairs.
     *
     * @param pairs number of complete pairs
     * @param mean observed score fraction
     * @param lower lower bound
     * @param upper upper bound
     */
    public record Interval(int pairs, double mean, double lower, double upper) {
    }

    /**
     * Reproducible match report.
     *
     * @param first reported engine
     * @param second opposing engine
     * @param schedule data and common limits
     * @param games outcomes in pair order
     * @param summary wins, draws, losses, missing outcomes and clock flags
     * @param interval uncertainty based on completed pairs
     */
    public record Report(Player first, Player second, Schedule schedule, List<Played> games, Summary summary,
                         Optional<Interval> interval) {

        /** Captures the immutable chronological game reports.
         * @param first reported engine
         * @param second opposing engine
         * @param schedule data and common limits
         * @param games outcomes in pair order
         * @param summary wins, draws, losses, missing outcomes and clock flags
         * @param interval uncertainty based on completed pairs
         */
        public Report {
            games = List.copyOf(games);
        }

        /**
         * Formats the metadata, WDL, timing and individual games for a reproducibility log.
         *
         * @return plain-text report
         */
        public String format() {
            var out = new StringBuilder();
            out.append(first.name()).append(" @ ").append(first.revision()).append(" threads=").append(first.threads())
                    .append(' ').append(first.configuration()).append('\n');
            out.append(second.name()).append(" @ ").append(second.revision()).append(" threads=").append(second.threads())
                    .append(' ').append(second.configuration()).append('\n');
            out.append("Data=").append(schedule.dataVersion()).append(" limits=").append(schedule.limits())
                    .append(" cap=").append(schedule.maximumPlies()).append('\n');
            out.append(summary).append('\n');
            out.append(interval.map(value -> String.format(Locale.ROOT, "Paired 95%% score %f [%f, %f] from %d pairs",
                    value.mean(), value.lower(), value.upper(), value.pairs())).orElse("No complete opening pairs")).append('\n');
            games.forEach(game -> out.append(game).append('\n'));
            return out.toString();
        }
    }
}
