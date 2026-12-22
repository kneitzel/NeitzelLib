package de.neitzel.chess.analysis;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;
import de.neitzel.chess.evaluation.PositionEvaluator;
import de.neitzel.chess.game.GameRules;
import de.neitzel.chess.search.IterativeSearch;
import de.neitzel.chess.search.Negamax;
import de.neitzel.chess.search.SearchLimits;
import de.neitzel.chess.search.SearchReport;
import de.neitzel.chess.search.SearchResult;

/**
 * Separates immediate tactical evidence from bounded engine suggestions.
 * See docs/modules/chess/training-goals.md and DecisionReviewTest.
 * @param report comparison from the original player's perspective
 * @param refutation legal mating reply to the played move
 * @param answers all immediate mates or all moves surviving one reply, otherwise a search suggestion
 * @param goal scope of the answer set
 */
public record DecisionReview(MoveAnalysis.Report report, Optional<Move> refutation, List<Move> answers, Goal goal) {
    /** Reply budget per root move. */
    public static final SearchLimits LIMITS = new SearchLimits(2, 4000, Duration.ofSeconds(2), Duration.ZERO);

    /** Keeps verified alternatives immutable. */
    public DecisionReview {
        answers = List.copyOf(answers);
    }

    /** Source and scope of an answer. */
    public enum Goal {
        /** Deliver mate immediately. */
        MATE,
        /** Avoid allowing mate on the next move. */
        DEFEND,
        /** Reproduce a suggestion at a common completed depth. */
        COMPARE,
        /** No reliable comparison, retain the learner's idea for discussion. */
        UNCLEAR
    }

    /**
     * Uses the full main-line prefix. A legal candidate is mandatory before search.
     * @param path positions through the decision
     * @param played actual move
     * @param candidate learner's alternative
     * @param stop cancellation request
     * @return bounded analysis and verified tactical answers
     * @throws IllegalArgumentException for illegal input or a terminal root
     * @throws CancellationException on cancellation
     */
    public static DecisionReview analyze(List<Position> path, Move played, Move candidate, BooleanSupplier stop) {
        var root = path.getLast();
        if (GameRules.automaticResult(path).isPresent()) {
            throw new IllegalArgumentException("Finished position");
        }
        ChessRules.play(root, candidate);
        var engine = new MoveAnalysis(new IterativeSearch(new Negamax(
                p -> PositionEvaluator.evaluate(p).activeScore(), Negamax.Horizon.QUIESCENCE, 4096)),
                PositionEvaluator::evaluate);
        var report = engine.analyze(path, LIMITS, Integer.MAX_VALUE, Optional.of(played), stop);
        var mates = TrainingGoals.mates(root);
        var safe = new ArrayList<Move>();
        Optional<Move> reply = Optional.empty();
        for (var move : ChessRules.legalMoves(root)) {
            if (stop.getAsBoolean() || !report.visitedAll()) {
                throw new CancellationException();
            }
            var next = new ArrayList<>(path);
            next.add(ChessRules.play(root, move));
            var loss = GameRules.automaticResult(next).isPresent() ? Optional.<Move>empty()
                    : TrainingGoals.mates(next.getLast()).stream().findFirst();
            if (loss.isEmpty()) {
                safe.add(move);
            } else if (move.equals(played)) {
                reply = loss;
            }
        }
        if (!mates.isEmpty()) {
            return new DecisionReview(report, reply, mates, Goal.MATE);
        }
        if (reply.isPresent() && !safe.isEmpty()) {
            return new DecisionReview(report, reply, safe, Goal.DEFEND);
        }
        if (reply.isEmpty() && report.ranked().stream().allMatch(c ->
                c.stopReason() == SearchReport.Reason.DEPTH_LIMIT && c.line().filter(l ->
                        l.bound() == SearchResult.Bound.EXACT && l.depth() == LIMITS.maxDepth() + 1
                        && l.replyClaim().isEmpty()).isPresent())) {
            return new DecisionReview(report, reply, List.of(report.ranked().getFirst().move()), Goal.COMPARE);
        }
        return new DecisionReview(report, reply, List.of(candidate), Goal.UNCLEAR);
    }
}
