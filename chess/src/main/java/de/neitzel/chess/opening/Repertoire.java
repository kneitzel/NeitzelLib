package de.neitzel.chess.opening;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Position;

/**
 * Immutable opening decisions for one learning objective, indexed by legal position.
 * See docs/modules/chess/repertoire.md and RepertoireTest for worked examples.
 */
public final class Repertoire {
    /** One plan per position, including the side to move. */
    private final Map<String, Plan> positions;

    /**
     * Registers decisions. Give different objectives their own repertoire.
     * @param plans authored decisions
     * @throws IllegalArgumentException for competing plans at a single position
     */
    public Repertoire(List<Plan> plans) {
        var index = new LinkedHashMap<String, Plan>();
        for (var plan : plans) {
            if (index.putIfAbsent(key(plan.position()), plan) != null) {
                throw new IllegalArgumentException("Competing decisions for one objective");
            }
        }
        positions = Map.copyOf(index);
    }

    /**
     * Identifies an opening position independently of timing and move counters.
     * @param position current board
     * @return canonical placement, turn, castling rights and usable en passant target
     */
    public static String key(Position position) {
        return OpeningBook.key(position);
    }

    /**
     * Looks up a plan by position and retains the actual path's annotation.
     * @param route played line, with no supplied annotation required
     * @return matching plan and path details, empty outside this repertoire
     */
    public Optional<Encounter> find(Route route) {
        var plan = positions.get(key(route.end()));
        if (plan == null) {
            return Optional.empty();
        }
        var actual = plan.routes().stream().filter(r -> r.start().equals(route.start())
                && r.moves().equals(route.moves())).findFirst();
        return Optional.of(new Encounter(plan, !actual.equals(Optional.of(plan.routes().getFirst())),
                actual.map(Route::comment).orElse("")));
    }

    /**
     * A particular path into a decision.
     * @param start starting position
     * @param moves chronological moves
     * @param comment note only for this path
     */
    public record Route(Position start, List<Move> moves, String comment) {
        /**
         * Freezes a line and its note.
         * @param start starting position
         * @param moves moves from start
         * @param comment path note
         */
        public Route {
            java.util.Objects.requireNonNull(start);
            moves = List.copyOf(moves);
            java.util.Objects.requireNonNull(comment);
        }

        /**
         * Replays every move, including promotions.
         * @return destination position
         * @throws IllegalArgumentException for an illegal move
         */
        public Position end() {
            var position = start;
            for (var move : moves) {
                position = ChessRules.play(position, move);
            }
            return position;
        }
    }

    /**
     * A teaching choice and possible opponent replies.
     * @param move legal choice
     * @param explanation reason for the move
     * @param replies typical responses, possibly empty
     */
    public record Choice(Move move, String explanation, List<Move> replies) {
        /**
         * Freezes the opponent choices.
         * @param move candidate
         * @param explanation reason
         * @param replies responses
         * @throws IllegalArgumentException for an empty explanation
         */
        public Choice {
            java.util.Objects.requireNonNull(move);
            if (explanation.isBlank()) {
                throw new IllegalArgumentException("Missing explanation");
            }
            replies = List.copyOf(replies);
        }
    }

    /**
     * One decision with a preferred line followed by accepted alternatives.
     * @param routes main path and transpositions
     * @param goal learning objective
     * @param choices ordered choices, first is the main line
     */
    public record Plan(List<Route> routes, String goal, List<Choice> choices) {
        /**
         * Validates every route, learner move and response before use.
         * @param routes paths to the decision
         * @param goal objective
         * @param choices approved moves
         * @throws IllegalArgumentException for missing, inconsistent, repeated or illegal choices or paths
         */
        public Plan {
            routes = List.copyOf(routes);
            choices = List.copyOf(choices);
            if (routes.isEmpty() || choices.isEmpty() || goal.isBlank()) {
                throw new IllegalArgumentException("Incomplete plan");
            }
            var root = routes.getFirst().end();
            var paths = new java.util.HashSet<Route>();
            for (var route : routes) {
                if (!key(root).equals(key(route.end()))
                        || !paths.add(new Route(route.start(), route.moves(), ""))) {
                    throw new IllegalArgumentException("Incompatible or duplicate path");
                }
            }
            var seen = new java.util.HashSet<Move>();
            for (var choice : choices) {
                var child = ChessRules.play(root, choice.move());
                if (!seen.add(choice.move())) {
                    throw new IllegalArgumentException("Duplicate choice");
                }
                for (var reply : choice.replies()) {
                    ChessRules.play(child, reply);
                }
            }
        }

        /**
         * Returns the representative position.
         * @return end of the main path
         */
        public Position position() {
            return routes.getFirst().end();
        }

        /**
         * Checks a learner move, reserving negative feedback for a verified immediate mate
         * with an available safe alternative.
         * @param move attempt
         * @return classification and supporting evidence
         * @throws IllegalArgumentException for an illegal move
         */
        public Feedback assess(Move move) {
            var root = position();
            var child = ChessRules.play(root, move);
            for (var choice : choices) {
                if (choice.move().equals(move)) {
                    return new Feedback(choice == choices.getFirst() ? Kind.MAIN : Kind.ALTERNATIVE,
                            Optional.of(choice), Optional.empty());
                }
            }
            var mate = matingMove(child);
            if (mate.isPresent() && choices.stream().anyMatch(c ->
                    matingMove(ChessRules.play(root, c.move())).isEmpty())) {
                return new Feedback(Kind.ERROR, Optional.empty(), mate);
            }
            return new Feedback(Kind.UNREVIEWED, Optional.empty(), Optional.empty());
        }
    }

    /**
     * Finds an actual checkmate, excluding stalemate.
     * @param position side to move can deliver mate
     * @return first mating move if present
     */
    public static Optional<Move> matingMove(Position position) {
        for (var move : ChessRules.legalMoves(position)) {
            var next = ChessRules.play(position, move);
            if (ChessRules.isInCheck(next, next.sideToMove()) && ChessRules.legalMoves(next).isEmpty()) {
                return Optional.of(move);
            }
        }
        return Optional.empty();
    }

    /**
     * Matched learning objective.
     * @param plan shared decision
     * @param transposed whether the route differs from the primary one
     * @param comment matching path note or empty text for a previously unseen path
     */
    public record Encounter(Plan plan, boolean transposed, String comment) {}

    /** Evidence levels for a legal move. */
    public enum Kind {
        /** First authored choice. */
        MAIN,
        /** Another accepted plan. */
        ALTERNATIVE,
        /** No conclusion. */
        UNREVIEWED,
        /** Verified avoidable mate on the next move. */
        ERROR
    }

    /**
     * Result of an attempt.
     * @param kind assessment
     * @param choice corresponding teaching material for accepted attempts
     * @param refutation first mating reply for a proven mistake
     */
    public record Feedback(Kind kind, Optional<Choice> choice, Optional<Move> refutation) {}
}
