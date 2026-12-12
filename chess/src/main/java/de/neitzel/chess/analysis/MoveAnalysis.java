package de.neitzel.chess.analysis;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.evaluation.Evaluation;
import de.neitzel.chess.evaluation.EvaluationFeature;
import de.neitzel.chess.notation.UciMove;
import de.neitzel.chess.search.IterativeSearch;
import de.neitzel.chess.search.Negamax;
import de.neitzel.chess.search.SearchLimits;
import de.neitzel.chess.search.SearchReport;
import de.neitzel.chess.search.SearchResult;

/** Analyzes competing root moves under separately repeatable per-move budgets. */
public final class MoveAnalysis {

    /** Runner used for each continuation from the root. */
    private final IterativeSearch search;
    /** Produces explanatory positional terms. */
    private final Function<Position, Evaluation> evaluator;

    /**
     * Creates an analyzer with a search and an explanatory evaluator.
     *
     * @param search search for each reply position
     * @param evaluator evaluation corresponding to the search configuration
     */
    public MoveAnalysis(IterativeSearch search, Function<Position, Evaluation> evaluator) {
        this.search = Objects.requireNonNull(search, "search");
        this.evaluator = Objects.requireNonNull(evaluator, "evaluator");
    }

    /**
     * Compares legal candidates and separately retains the requested played move.
     * Each candidate has the same independent budget for replies.
     *
     * @param history known path ending at the root
     * @param replies budget per candidate after its first move
     * @param maximum number of ranked candidates to return
     * @param played previously played move to analyze separately, if present
     * @param cancelled signal to stop the request
     * @return root-side candidates and optional assessment of the played move
     * @throws IllegalArgumentException if the history is empty, the limit is negative or the played move is illegal
     */
    public Report analyze(List<Position> history, SearchLimits replies, int maximum, Optional<Move> played,
                          BooleanSupplier cancelled) {
        if (history.isEmpty() || maximum < 0) {
            throw new IllegalArgumentException("Expected a root and a nonnegative candidate limit");
        }
        Position root = history.getLast();
        var legal = new ArrayList<>(ChessRules.legalMoves(root));
        if (played.isPresent() && !legal.remove(played.get())) {
            throw new IllegalArgumentException("Played move is illegal: " + UciMove.format(played.get()));
        }
        played.ifPresent(legal::addFirst);
        Evaluation before = evaluator.apply(root);
        var candidates = new ArrayList<Candidate>();
        for (Move move : legal) {
            if (cancelled.getAsBoolean()) {
                break;
            }
            Position child = ChessRules.play(root, move);
            var path = new ArrayList<>(history);
            path.add(child);
            SearchReport outcome = search.search(path, replies, cancelled, ignored -> { });
            Optional<Line> line = outcome.completed().map(result -> line(move, result, outcome.depth()));
            Evaluation after = evaluator.apply(child);
            candidates.add(new Candidate(move, line, difference(root.sideToMove(), before, after), outcome.reason()));
        }
        Optional<Candidate> playedCandidate = candidates.stream().filter(item -> played.filter(item.move()::equals).isPresent())
                .findFirst();
        List<Candidate> ranked = candidates.stream().sorted(Comparator.comparingInt(MoveAnalysis::ranking).reversed())
                .limit(maximum).toList();
        return new Report(root.sideToMove(), ranked, playedCandidate, candidates.size() == legal.size());
    }

    /**
     * Returns the root-perspective search line, including the candidate move.
     *
     * @param first analyzed move at the root
     * @param child reply search from the opponent's perspective
     * @param depth completed depth in the reply search
     * @return converted score, bound and continuation
     */
    private static Line line(Move first, SearchResult child, int depth) {
        int value = -child.score();
        var distance = child.mateDistance();
        Score score = distance.isPresent()
                ? new Mate(Integer.signum(value) * (distance.getAsInt() + 1))
                : new Centipawns(value);
        SearchResult.Bound bound = switch (child.bound()) {
            case EXACT -> SearchResult.Bound.EXACT;
            case LOWER -> SearchResult.Bound.UPPER;
            case UPPER -> SearchResult.Bound.LOWER;
        };
        var moves = new ArrayList<Move>();
        moves.add(first);
        moves.addAll(child.principalVariation());
        return new Line(score, bound, depth + 1, moves, child.claim());
    }

    /**
     * Computes the change in each feature weighted by the phase of each board.
     *
     * @param perspective original active side
     * @param before evaluation before the move
     * @param after evaluation after the move
     * @return changed contributions in feature order
     */
    private static List<FeatureDelta> difference(Side perspective, Evaluation before, Evaluation after) {
        var weighted = new EnumMap<EvaluationFeature, Long>(EvaluationFeature.class);
        accumulate(weighted, before, perspective == Side.WHITE ? -1 : 1);
        accumulate(weighted, after, perspective == Side.WHITE ? 1 : -1);
        return weighted.entrySet().stream().filter(entry -> entry.getValue() != 0)
                .map(entry -> new FeatureDelta(entry.getKey(), entry.getValue())).toList();
    }

    /**
     * Adds phase-weighted contribution numerators without per-feature rounding.
     *
     * @param totals feature totals in units of one twenty-fourth centipawn
     * @param evaluation position evaluation to accumulate
     * @param sign factor that accounts for perspective and before/after direction
     */
    private static void accumulate(Map<EvaluationFeature, Long> totals, Evaluation evaluation, int sign) {
        for (var term : evaluation.contributions()) {
            long weighted = (long) term.middleGame() * evaluation.middleGameWeight()
                    + (long) term.endgame() * evaluation.endgameWeight();
            totals.merge(term.feature(), sign * weighted, Long::sum);
        }
    }

    /**
     * Orders available search scores ahead of candidates with no completed iteration.
     *
     * @param candidate candidate to order
     * @return score in the engine's ordering range
     */
    private static int ranking(Candidate candidate) {
        return candidate.line().map(line -> switch (line.score()) {
            case Centipawns(var points) -> points;
            case Mate(var plies) -> Integer.signum(plies) * (Negamax.MATE - Math.abs(plies));
        }).orElse(-Negamax.INFINITY);
    }

    /**
     * A root analysis report.
     *
     * @param perspective side from whose point of view values are shown
     * @param ranked best examined candidates up to the requested count
     * @param played separately retained played move if analyzed
     * @param visitedAll whether every legal move was visited before cancellation
     */
    public record Report(Side perspective, List<Candidate> ranked, Optional<Candidate> played, boolean visitedAll) {

        /** Captures the ranked candidates in an immutable list.
         * @param perspective side from whose point of view values are shown
         * @param ranked best examined candidates up to the requested count
         * @param played separately retained played move if analyzed
         * @param visitedAll whether every legal move was visited before cancellation
         */
        public Report {
            ranked = List.copyOf(ranked);
        }
    }

    /**
     * Analysis for a single legal root move.
     *
     * @param move candidate move
     * @param line last completed search line, absent before a result is available
     * @param deltas static explanation before and immediately after the move
     * @param stopReason how the search of the reply position stopped
     * @param featureDeltasAvailable whether the engine provided feature evidence
     */
    public record Candidate(Move move, Optional<Line> line, List<FeatureDelta> deltas, SearchReport.Reason stopReason,
                            boolean featureDeltasAvailable) {

        /**
         * Creates an internal-engine candidate with feature evidence.
         *
         * @param move candidate move
         * @param line completed search line, if available
         * @param deltas contributions that changed after the move
         * @param stopReason how the reply search stopped
         */
        public Candidate(Move move, Optional<Line> line, List<FeatureDelta> deltas, SearchReport.Reason stopReason) {
            this(move, line, deltas, stopReason, true);
        }

        /** Copies the deltas into an immutable list.
         * @param move candidate move
         * @param line last completed search line, absent before a result is available
         * @param deltas static explanation before and immediately after the move
         * @param stopReason how the search of the reply position stopped
         * @param featureDeltasAvailable whether the engine provided feature evidence
         */
        public Candidate {
            deltas = List.copyOf(deltas);
        }
    }

    /**
     * Root-perspective search value and continuation.
     *
     * @param score ordinary or mate score
     * @param bound quality of the completed score
     * @param depth completed depth including the root move
     * @param variation examined continuation beginning with the candidate
     * @param replyClaim draw action found immediately after the candidate, if chosen
     */
    public record Line(Score score, SearchResult.Bound bound, int depth, List<Move> variation,
                       Optional<SearchResult.Claim> replyClaim) {

        /** Captures the examined variation in an immutable list.
         * @param score ordinary or mate score
         * @param bound quality of the completed score
         * @param depth completed depth including the root move
         * @param variation examined continuation beginning with the candidate
         * @param replyClaim draw action found immediately after the candidate, if chosen
         */
        public Line {
            variation = List.copyOf(variation);
        }
    }

    /** A search value type that distinguishes evaluation from mate. */
    public sealed interface Score permits Centipawns, Mate {
    }

    /**
     * An ordinary search score.
     *
     * @param points points in centipawns, positive for the original active side
     */
    public record Centipawns(int points) implements Score {
    }

    /**
     * A mate distance from the position before the candidate.
     *
     * @param plies signed distance, positive if the original active side wins
     */
    public record Mate(int plies) implements Score {
    }

    /**
     * Change in one phase-weighted positional feature.
     *
     * @param feature affected scoring term
     * @param numerator signed change measured in twenty-fourths of a centipawn
     */
    public record FeatureDelta(EvaluationFeature feature, long numerator) {
    }
}
