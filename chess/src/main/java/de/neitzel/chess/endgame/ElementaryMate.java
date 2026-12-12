package de.neitzel.chess.endgame;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import de.neitzel.chess.ChessRules;
import de.neitzel.chess.Move;
import de.neitzel.chess.Piece;
import de.neitzel.chess.PieceType;
import de.neitzel.chess.Position;
import de.neitzel.chess.Side;
import de.neitzel.chess.Square;

import static de.neitzel.chess.PieceType.KING;
import static de.neitzel.chess.PieceType.QUEEN;
import static de.neitzel.chess.PieceType.ROOK;

/** Demonstrates guaranteed mate with a queen or rook and king against a lone king. */
public final class ElementaryMate {

    /** Utility class. */
    private ElementaryMate() {
    }

    /**
     * Finds an optimal mating plan within the fresh path's fifty-move allowance.
     *
     * @param position elementary endgame board and clock
     * @return mating plan, empty for an unsupported, drawn or out-of-budget position
     */
    public static Optional<Plan> plan(Position position) {
        Optional<Formation> initial = Formation.from(position);
        if (initial.isEmpty()) {
            return Optional.empty();
        }
        MateDistances table = initial.get().type() == QUEEN ? QueenTable.VALUE : RookTable.VALUE;
        int distance = distance(table, position);
        if (distance < 0 || distance > 100L - position.halfmoveClock()) {
            return Optional.empty();
        }
        int remaining = distance;
        var steps = new ArrayList<Step>();
        Position current = position;
        while (remaining > 0) {
            Formation before = Formation.from(current).orElseThrow();
            int target = remaining - 1;
            boolean found = false;
            for (Move candidate : ChessRules.legalMoves(current)) {
                Position next = ChessRules.play(current, candidate);
                if (distance(table, next) == target) {
                    Formation after = Formation.from(next).orElseThrow();
                    steps.add(new Step(candidate, target, reason(table, before, after, current.sideToMove(), target)));
                    current = next;
                    remaining = target;
                    found = true;
                    break;
                }
            }
            if (!found) {
                throw new IllegalStateException("Retrograde mate distance did not agree with move generation");
            }
        }
        return Optional.of(new Plan(initial.get().side(), distance, steps));
    }

    /**
     * Provides the distance stored for the current three-piece arrangement.
     *
     * @param table solved material table
     * @param position board snapshot
     * @return mate distance, or minus one if the attacker was captured or the position draws
     */
    private static int distance(MateDistances table, Position position) {
        return Formation.from(position).map(formation -> table.distance(formation.attackingKing(),
                formation.officer(), formation.defendingKing(), position.sideToMove() != formation.side())).orElse(-1);
    }

    /**
     * Labels what a distance-improving step demonstrates.
     *
     * @param table solved geometry
     * @param before material configuration before the move
     * @param after material configuration after the move
     * @param active moving side
     * @param remaining distance after the move
     * @return teaching reason for the step
     */
    private static Reason reason(MateDistances table, Formation before, Formation after, Side active, int remaining) {
        if (remaining == 0) {
            return Reason.MATE;
        }
        if (active != before.side()) {
            return Reason.LONGEST_DEFENSE;
        }
        int previousReplies = table.defenderReplies(before.attackingKing(), before.officer(), before.defendingKing());
        int newReplies = table.defenderReplies(after.attackingKing(), after.officer(), after.defendingKing());
        if (newReplies < previousReplies) {
            return Reason.REDUCE_REPLIES;
        }
        if (MateDistances.kingDistance(after.attackingKing(), after.defendingKing())
                < MateDistances.kingDistance(before.attackingKing(), before.defendingKing())) {
            return Reason.APPROACH_WITH_KING;
        }
        return Reason.MAINTAIN_MATING_PROGRESS;
    }

    /** Teaching reasons extracted from the solved continuation. */
    public enum Reason {
        /** The move checkmates the defending king. */
        MATE,
        /** The defending king maximizes remaining distance before mate. */
        LONGEST_DEFENSE,
        /** The move decreases legal options for the defending king. */
        REDUCE_REPLIES,
        /** The attacking king moves closer. */
        APPROACH_WITH_KING,
        /** The move keeps the correct forced-mate distance. */
        MAINTAIN_MATING_PROGRESS
    }

    /**
     * One legal move in a demonstrative mating sequence.
     *
     * @param move move chosen by either side
     * @param remaining half-moves until mate after this step
     * @param reason pattern demonstrated by the move
     */
    public record Step(Move move, int remaining, Reason reason) {
    }

    /**
     * A checked mate sequence against a defender that delays mate.
     *
     * @param winner side with the extra piece
     * @param distance number of half-moves to mate
     * @param steps deterministic principal variation
     */
    public record Plan(Side winner, int distance, List<Step> steps) {

        /** Captures the steps in an immutable list.
         * @param winner side with the extra piece
         * @param distance number of half-moves to mate
         * @param steps deterministic principal variation
         */
        public Plan {
            steps = List.copyOf(steps);
        }
    }

    /**
     * Roles normalized relative to the side with extra material.
     *
     * @param side side with the rook or queen
     * @param type type of extra piece
     * @param attackingKing strong king square index
     * @param officer extra piece square index
     * @param defendingKing bare king square index
     */
    private record Formation(Side side, PieceType type, int attackingKing, int officer, int defendingKing) {

        /**
         * Extracts the roles for a supported material class.
         *
         * @param position board snapshot
         * @return normalized arrangement when supported
         */
        private static Optional<Formation> from(Position position) {
            if (position.pieces().size() != 3 || !position.castlingRights().isEmpty()
                    || position.enPassantTarget().isPresent()) {
                return Optional.empty();
            }
            var extra = position.pieces().entrySet().stream().filter(entry -> entry.getValue().type() != KING).toList();
            if (extra.size() != 1) {
                return Optional.empty();
            }
            var piece = extra.getFirst();
            if (piece.getValue().type() != QUEEN && piece.getValue().type() != ROOK) {
                return Optional.empty();
            }
            Side side = piece.getValue().side();
            int strongKing = indexOf(position, new Piece(side, KING));
            int weakKing = indexOf(position, new Piece(side.opposite(), KING));
            if (strongKing < 0 || weakKing < 0) {
                return Optional.empty();
            }
            return Optional.of(new Formation(side, piece.getValue().type(), strongKing, index(piece.getKey()), weakKing));
        }

        /**
         * Finds a particular king.
         *
         * @param position board snapshot
         * @param king piece to locate
         * @return square index or minus one
         */
        private static int indexOf(Position position, Piece king) {
            return position.pieces().entrySet().stream().filter(entry -> entry.getValue().equals(king))
                    .mapToInt(entry -> index(entry.getKey())).findFirst().orElse(-1);
        }

        /**
         * Converts a square to the solver's coordinate index.
         *
         * @param square square to encode
         * @return rank-major index
         */
        private static int index(Square square) {
            return square.rank() * 8 + square.file();
        }
    }

    /** Lazy solver for the rook endgame. */
    private static final class RookTable {

        /** Exact rook distances after class initialization. */
        private static final MateDistances VALUE = new MateDistances(false);

        /** Static holder. */
        private RookTable() {
        }
    }

    /** Lazy solver for the queen endgame. */
    private static final class QueenTable {

        /** Exact queen distances after class initialization. */
        private static final MateDistances VALUE = new MateDistances(true);

        /** Static holder. */
        private QueenTable() {
        }
    }
}
